package com.osrsquestplanner;

import com.google.gson.Gson;
import com.google.inject.Binder;
import com.google.inject.Provides;
import com.osrsquestplanner.connect.Connection;
import com.osrsquestplanner.connect.QuestHelperConnection;
import com.osrsquestplanner.connect.ShortestPathConnection;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.NPC;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.banktags.BankTagsPlugin;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.HotkeyListener;
import net.runelite.client.util.Text;

/**
 * Follows a route of the OSRS quest planner. It only shows information: it clicks nothing, types nothing, adds no menu entries and changes
 * nothing in the game's own windows, but for the open bank, where it can ask RuneLite's Bank Tags to show only what is to take (TakeTab).
 * In fights it marks nothing. The dependency only lets us talk to Bank Tags: with that plugin switched off ours starts and works all the same.
 */
@Slf4j
@PluginDescriptor(name = Connection.US, description = "Efficient pathing tool for multi questing", tags = {"quest", "multi-quest", "route", "guide", "planner", "path", "ironman", "main"})
@PluginDependency(BankTagsPlugin.class)
public class PlannerRoutePlugin extends Plugin
{
	static final String ROUTE = "route";
	private static final int LEAVING = 3;
	static final String PLACE = "place";
	static final String BANK = "bank";
	/** A route loaded before signing in waits under these names for the account that signs in next. */
	static final String WAITING_ROUTE = "waitingRoute";
	static final String WAITING_PLACE = "waitingPlace";
	/** In a fight the way stops being shown when you are this close. */
	private static final int AT_FIGHT = 15;
	/** This close to where a part of a quest goes on, Quest Helper's own marks are in sight. */
	private static final int AT_QUEST = 15;
	private static final int NEWS_TOGETHER = 20;
	/** So many steps are looked at before a free teleport is used. */
	private static final int LOOK_AHEAD = 10;
	/** Ways that are worked out ahead of the ones on the map. */
	private static final int SPARE = 3;

	@Inject private Client client;
	@Inject private ClientThread clientThread;
	@Inject private ConfigManager configManager;
	@Inject private Gson gson;
	@Inject private ClientToolbar toolbar;
	@Inject private OverlayManager overlays;
	@Inject private ItemManager itemManager;
	@Inject private ScheduledExecutorService executor;
	@Inject private PlannerRouteConfig config;
	@Inject private StepOverlay stepOverlay;
	@Inject private Trip trip;
	@Inject private SceneOverlay sceneOverlay;
	@Inject private MinimapOverlay minimapOverlay;
	@Inject private WorldMapSteps worldMapSteps;
	@Inject private AnswersOverlay answersOverlay;
	@Inject private ItemsOverlay itemsOverlay;
	@Inject private ShopOverlay shopOverlay;
	@Inject private Scene scene;
	@Inject private Starts starts;
	@Inject private StartOverlay startOverlay;
	@Inject private Marks marks;
	@Inject private Rides rides;
	@Inject private WayFinder wayFinder;
	@Inject private Walks walks;
	@Inject private ShortestPathConnection shortestPath;
	@Inject private AccountExport export;
	@Inject private QuestHelperConnection questHelper;
	@Inject private KeyManager keys;
	@Inject private MouseManager mouse;
	@Inject private BankMarks bankMarks;
	@Inject private BankList bankList;
	@Inject private Banks banks;
	@Inject private Holdings holdings;

	private final HotkeyListener nextKey = new HotkeyListener(() -> config.nextKey())
	{
		@Override
		public void hotkeyPressed()
		{
			next();
		}
	};

	private final HotkeyListener foldKey = new HotkeyListener(() -> config.foldKey())
	{
		@Override
		public void hotkeyPressed()
		{
			fold();
		}
	};

	private volatile Guide guide;
	private volatile boolean running;
	private volatile Shown shown;
	private volatile Ahead ahead = Ahead.NOTHING;
	private volatile Goal goal = Goal.STEP;
	/** For a thing that a monster drops: who to kill for it, as of this game tick. Null for everything else. */
	private volatile Hunt hunt;
	private volatile Spot here;
	/** Where our path leads while Quest Helper guides and draws none itself, or null. */
	private Spot ledTo;
	/** The step whose place the player came to while Quest Helper guides without telling us its step: from there on it shows the way itself. */
	private Line reached;
	/** The part of a quest that the way led to last, and where the plan stood in it then. */
	private Line entered;
	private int enteredAt;
	/** When the bank was last seen in this session; null when it was not. */
	private volatile Instant bankAt;

	/** From here on: used on the client thread only. */
	private Tracker tracker;
	private String routeText;
	/** The route was loaded before signing in, so it still has to be saved for the account that signs in next. */
	private boolean unsaved;
	private boolean questNews;
	private int newsAge;
	private String savedPlace;
	/** Whose bank it is, only to notice another character. */
	private String bankOwner;
	/** The bank window opened and its content may still be on its way. */
	private boolean bankOpened;
	/** Seen, but not saved yet. */
	private boolean bankChanged;
	/** The line of the route at which the bank is open or was closed just now, or -1. */
	private int bankLine = -1;
	/** For so many more ticks after closing the bank: what was taken out last can come into the pack a tick later. */
	private int bankLeft;
	/** Whether the saved bank of this account was looked up. */
	private boolean bankLooked;
	/** Said once after signing in that the bank of this character was never seen: until it is, nobody knows what lies in it. */
	private boolean bankAsked;
	/** Game ticks since the login. */
	private int ticksIn;
	private final Bag bag = new Bag();
	/** Read when a bank list names a teleport tablet for the first time. */
	private Teleports teleports;
	private final Conductor conductor = new Conductor();
	private final StepWatch watch = new StepWatch();
	/** Quest Helper's step worked out from the game. Without the file inside the plugin it knows nothing, and the rest goes on as before. */
	private volatile HelperWatch helperWatch = new HelperWatch(null);
	private StepWatch.Sign sign = StepWatch.Sign.NONE;
	/** The line that Quest Helper is at by what the game shows, or -1. */
	private int workedExact = -1;
	private final Doing doing = new Doing();
	/** The line that is watched, and what Quest Helper showed when it came up. */
	private Line watched;
	private String wordsBefore;
	private int putAway;
	private Map<Integer, Integer> namedItems;
	private Map<String, Integer> itemsByName = Collections.emptyMap();
	private final Map<Integer, String> itemNames = new HashMap<>();
	private Shown.Lead lead = Shown.Lead.OURS;
	/** What we asked Quest Helper for and what came back, in words: for the Switch button and for finding faults. */
	private final Asks asks = new Asks();
	/** A word in the box after Switch was pressed, and the ticks it still stays. */
	private String switchSaid;
	private int switchSaidFor;
	/** Ticks that such a word stays: some seconds. */
	static final int SAID_TICKS = 12;
	static final String COPIED_ASKS = "Copied the last requests to Quest Helper. Nothing of your account is in them.";
	private static final String CLIPBOARD_BUSY = "Another program is using the clipboard. Try again.";
	/** The player fights, as far as we can tell: then the Switch button does not draw the eye and Quest Helper's page does not come up. */
	private boolean fighting;
	/** The time in milliseconds, for the pulse of the Switch button and for "3 seconds ago". Tests set their own. */
	java.util.function.LongSupplier clock = System::currentTimeMillis;
	/** Puts words on the clipboard and says whether that worked. Tests have no clipboard and set their own. */
	java.util.function.Predicate<String> clipboard = PlannerRoutePlugin::toClipboard;
	private Line pointedAt;
	private boolean pointedQuiet;
	/** Where the mark on the map and the path were last sent. */
	private Spot pointedTo;
	private Line seenFor;
	private Spot seenAt;
	/** For the log only: what was said last, so that nothing is said twice. */
	private String saidMarks = "";
	private String saidStep;
	private final Map<String, String> questStates = new HashMap<>();
	private int nextQuest;
	/** The standing check, see inStep. How many full looks at the quest list are still due. */
	private int looks = 2;
	/** Whether one of the game's numbers changed since the last look. */
	private boolean numbersChanged = true;
	private int sinceLook;
	/** What the looks after signing in or loading a route ticked, to say it once. */
	private int found;
	/** A route was just loaded: say what the game knows about it, and start at the first thing that is still to do. */
	private boolean introduce;
	private boolean placeMe;
	private final Behind behind = new Behind();
	/** A few words about how sure the place in the current quest is, or null. */
	private String progressNote;

	private NavigationButton button;
	private PlannerRoutePanel panel;

	/** Kept to this plugin: without this RuneLite's own injector would hold on to them after the plugin is gone. */
	@Override
	public void configure(Binder binder)
	{
		binder.bind(QuestHelperConnection.class);
		binder.bind(ShortestPathConnection.class);
		binder.bind(Scene.class);
		binder.bind(Starts.class);
		binder.bind(Marks.class);
		binder.bind(Rides.class);
		binder.bind(AccountExport.class);
		binder.bind(Banks.class);
	}

	@Provides
	PlannerRouteConfig config(ConfigManager manager)
	{
		return manager.getConfig(PlannerRouteConfig.class);
	}

	@Override
	protected void startUp()
	{
		running = true;
		bag.spells = new Spells(() -> teleports = teleports == null ? new Teleports(gson) : teleports, () -> Kit.of(client, new GameFacts(client, bag), bag));
		panel = new PlannerRoutePanel(new Actions());
		button = NavigationButton.builder().tooltip("Multi questing").icon(icon()).priority(9).panel(panel).build();
		toolbar.addNavigation(button);
		overlays.add(stepOverlay);
		overlays.add(sceneOverlay);
		overlays.add(startOverlay);
		overlays.add(minimapOverlay);
		overlays.add(worldMapSteps);
		overlays.add(answersOverlay);
		overlays.add(itemsOverlay);
		bankMarks.start(bag);
		holdings.start();
		panel.icons(itemManager::getImage);
		bankList.add(coinsToTake);
		bankList.add(itemsToTake);
		overlays.add(shopOverlay);
		overlays.add(shopOverlay.note);
		keys.registerKeyListener(nextKey);
		keys.registerKeyListener(foldKey);
		mouse.registerMouseListener(stepOverlay.mouse);
		mouse.registerMouseListener(worldMapSteps.mouse);
		questHelper.forget();
		executor.execute(this::readGuide);
		clientThread.invoke(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				scene.readGround();
			}
			marks.start();
		});
		log.info("Multi questing is on");
	}

	@Override
	protected void shutDown()
	{
		running = false;
		overlays.remove(stepOverlay);
		overlays.remove(sceneOverlay);
		overlays.remove(startOverlay);
		overlays.remove(minimapOverlay);
		overlays.remove(worldMapSteps);
		overlays.remove(answersOverlay);
		overlays.remove(itemsOverlay);
		bankMarks.stop();
		holdings.stop();
		bankList.remove(coinsToTake);
		bankList.remove(itemsToTake);
		overlays.remove(shopOverlay);
		overlays.remove(shopOverlay.note);
		toolbar.removeNavigation(button);
		keys.unregisterKeyListener(nextKey);
		keys.unregisterKeyListener(foldKey);
		mouse.unregisterMouseListener(stepOverlay.mouse);
		mouse.unregisterMouseListener(worldMapSteps.mouse);
		clientThread.invoke(() ->
		{
			saveBank();
			forget();
			scene.forgetGround();
			marks.stop();
			unsaved = false;
			log.info("Multi questing is off");
		});
	}

	/** Not on the client thread: it takes a moment. */
	private void readGuide()
	{
		try (InputStream in = PlannerRoutePlugin.class.getResourceAsStream(Guide.FILE))
		{
			if (in == null)
			{
				throw new IllegalStateException("The quest steps are missing from the plugin. Build the plugin again.");
			}
			guide = Guide.read(gson, new InputStreamReader(in, StandardCharsets.UTF_8));
			readHelperSteps();
			log.debug("Quest steps read: {} quests, version {}", guide.quests().size(), guide.stamp);
			try (InputStream more = PlannerRoutePlugin.class.getResourceAsStream(Guide.MONSTERS))
			{
				// Who drops what. Without the file monsters are found by name only.
				log.debug("Monsters read: {}", more == null ? 0 : guide.readMonsters(gson, new InputStreamReader(more, StandardCharsets.UTF_8)));
			}
			clientThread.invoke(() ->
			{
				if (running)
				{
					readBags();
					openSaved();
				}
			});
		}
		catch (IOException | IllegalStateException e)
		{
			log.warn("could not read the quest steps", e);
			say(e.getMessage());
		}
	}

	Shown shown()
	{
		return shown;
	}

	StepOverlay box()
	{
		return stepOverlay;
	}

	/** The steps after this one, for the minimap and the world map. */
	Ahead ahead()
	{
		return ahead;
	}

	/** The boats and teleports to the current step. */
	Trip trip()
	{
		return trip;
	}

	/** Where the player stood at the last tick, or null. */
	Spot here()
	{
		return here;
	}

	/** The squares of a walk between two of the next steps. On the client thread. */
	List<WorldPoint> walk(Ahead.Leg leg)
	{
		return config.path() ? walks.of(leg) : Collections.emptyList();
	}

	/** Skip what is shown: this step, or, while Quest Helper leads, this whole part of the quest. */
	void skip()
	{
		change(t ->
		{
			if (lead.helper && !looking(t.current()))
			{
				t.skipRun();
			}
			else
			{
				t.skip();
			}
		}, "Skip");
	}

	long now()
	{
		return clock.getAsLong();
	}

	private static boolean toClipboard(String text)
	{
		try
		{
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
			return true;
		}
		catch (IllegalStateException | java.awt.HeadlessException e)
		{
			return false;
		}
	}

	/**
	 * The Switch button, in the box and in the side panel: Quest Helper goes to the quest of the plan and shows its page. Also when the
	 * player had chosen another quest there: then this is the way back to the route. A Quest Helper that cannot be told gets the same
	 * request, in case it listens by now; the name of the quest goes to the clipboard for its search box, and the press counts as "the
	 * player has it open".
	 */
	void switchQuest()
	{
		clientThread.invoke(() ->
		{
			if (tracker == null)
			{
				return;
			}
			boolean in = client.getGameState() == GameState.LOGGED_IN;
			GameFacts facts = in ? new GameFacts(client, bag, export) : null;
			conductor.setup(config.guiding().rule, questHelper.there());
			conductor.look(wanted(facts), tracker.part());
			String name = in ? conductor.press() : null;
			if (name == null)
			{
				said(in ? nothingToSwitch() : "Sign in first: Quest Helper opens a quest only in the game.");
				log.debug("Switch pressed: nothing to switch to");
			}
			else
			{
				log.debug("Switch pressed");
				ask(name, Asks.Way.BUTTON);
				if (conductor.heard())
				{
					switchSaid = null;
				}
				else
				{
					// Nobody answers there. The name is Quest Helper's own, which its search box finds.
					said(clipboard.test(name) ? Shown.COPIED : CLIPBOARD_BUSY);
				}
			}
			if (switchSaid != null)
			{
				say(switchSaid);
			}
			Shown.Lead before = lead;
			lead = lead(facts);
			tell(before, lead);
			refresh(facts == null ? null : facts.here(), true);
		});
	}

	private void said(String words)
	{
		switchSaid = words;
		switchSaidFor = SAID_TICKS;
	}

	/** So many ticks everything is read anew after Stuck was pressed: Behind wants to see a thing more than once before it is certain. */
	static final int LOOKING = 5;
	/** Ticks that the places to choose from stay, and the button that takes a move back. */
	static final int ASKING = 100;
	static final int UNDOING = 50;
	static final String LOOKS = "Looking where you are...";
	/** Another quest than that of the plan has moved on, and the plan did not follow: after so many ticks the button draws the eye. */
	private static final int ODD = 10;
	/** The arrow forward so often within so much time says that the plan is behind the player. */
	private static final int PAGES = 4;
	private static final long PAGED = 10_000;
	private int looking;
	private Shown.Where where = Shown.Where.NONE;
	private int whereFor;
	/** The lines of the places in where. */
	private final List<Integer> placesAt = new java.util.ArrayList<>();
	/** When the plan last stood at each quest, in ticks, to tell its progress from that of a quest the plan is not at. */
	private final Map<String, Integer> stood = new HashMap<>();
	private int time;
	private int rises;
	private int oddSince = -1;
	private String oddQuest;
	private final java.util.ArrayDeque<Long> pages = new java.util.ArrayDeque<>();
	private boolean paged;

	/** The player is not where the plan is, or wants to know: look at everything for some ticks, and then see Stuck. Nothing is moved before that. */
	void stuck()
	{
		clientThread.invoke(() ->
		{
			if (tracker == null)
			{
				return;
			}
			where(Shown.Where.NONE, 0);
			if (client.getGameState() != GameState.LOGGED_IN)
			{
				said("Sign in first: the game shows how far you are.");
			}
			else if (lead.paused)
			{
				said("The route is paused. Press Go on in the side panel first.");
			}
			else
			{
				looking = LOOKING;
				tracker.trust(new GameFacts(client, bag, export));
				behind.again();
				said(LOOKS);
				log.debug("Stuck pressed at {}", where());
			}
			say(switchSaid);
			changed();
		});
	}

	/** Once a tick while it looks. The last one gives the answer. */
	private void look(GameFacts facts)
	{
		behind.again();
		looks = Math.max(looks, 1);
		if (--looking > 0)
		{
			switchSaidFor = SAID_TICKS;
			return;
		}
		Guide.Quest picked = conductor.aside() ? guide.questOfHelper(conductor.chosen()) : null;
		Stuck.Answer a = Stuck.find(tracker, helperWatch, facts, behind.sure(), tracker.moved(), picked == null ? null : picked.name, lead.helper ? theirPlace() : -1);
		log.debug("Stuck at {}. Quest that moved last: {}. Answer: {}", where(), tracker.moved(), a);
		oddQuest = null;
		paged = false;
		pages.clear();
		if (a.sure != null)
		{
			Line l = tracker.route.lines.get(a.sure.line);
			go(a.sure.line, l.step == null ? 0 : l.step.n, false);
		}
		else if (a.right || (a.choices.isEmpty() && a.now != null))
		{
			said("The plan is where you are. " + waits(tracker.current()));
			say(switchSaid);
		}
		else if (a.choices.isEmpty())
		{
			said("The game does not show where you are. In the list, right-click your step and choose I am here.");
			say(switchSaid);
		}
		else
		{
			placesAt.clear();
			List<String> places = new java.util.ArrayList<>();
			List<String> tips = new java.util.ArrayList<>();
			for (Stuck.Option o : a.choices)
			{
				placesAt.add(o.line);
				places.add(place(o.line));
				tips.add(tracker.route.lines.get(o.line).text);
			}
			switchSaid = null;
			where(new Shown.Where("Or are you here?", places, false, tips), ASKING);
			say("The game fits more than one place: " + String.join("; ", places) + ". Press Here in the box, or right-click your step in the list and choose I am here.");
		}
		if (conductor.heard() && where.places.isEmpty())
		{
			// The plan is right by now: Quest Helper goes there as well, with its page, as after Switch.
			conductor.look(wanted(facts), tracker.part());
			String name = conductor.press();
			if (name != null)
			{
				ask(name, Asks.Way.BUTTON);
			}
		}
	}

	/** Another route or none: nothing of the last look counts. */
	private void unstuck()
	{
		looking = 0;
		where(Shown.Where.NONE, 0);
		stood.clear();
		oddQuest = null;
		paged = false;
		pages.clear();
		rises = 0;
	}

	private void where(Shown.Where w, int ticks)
	{
		where = w;
		whereFor = ticks;
	}

	private String place(int line)
	{
		Line l = tracker.route.lines.get(line);
		return l.title + (l.step == null ? "" : ", step " + l.step.n);
	}

	/** What ends this line by itself. */
	private static String waits(Line l)
	{
		if (l == null)
		{
			return "The route is done.";
		}
		switch (l.kind)
		{
			case TRAVEL:
				return "It goes on when you arrive.";
			case PICKUP:
				return "It goes on when you have " + l.item + ".";
			case TRAIN:
				return "It goes on at " + l.skill + " " + l.level + ".";
			case BANK:
				return "It goes on when you have taken out what is listed.";
			default:
				return "It goes on when the game shows that this step is done, or with >.";
		}
	}

	/** certain: the steps of that quest before this one are done. chosen: by the player's word. */
	private void go(int line, int certain, boolean chosen)
	{
		int before = tracker.position();
		if (tracker.move(line, certain, chosen))
		{
			conductor.follow();
			switchSaid = null;
			where(new Shown.Where("Now at step " + number(line), Collections.emptyList(), true, Collections.emptyList()), UNDOING);
			say("The plan went to " + place(line) + ". Undo takes it back.");
			moved(before, chosen ? "chosen after Stuck" : "Stuck was pressed and only this place fits");
			savePlace();
		}
	}

	private String number(int line)
	{
		Line l = tracker.route.lines.get(line);
		return l.step == null ? String.valueOf(line + 1) : String.valueOf(l.step.n);
	}

	/** The player chose one of the places that Stuck offers; -1: the plan stays where it is. */
	void choose(int place)
	{
		clientThread.invoke(() ->
		{
			if (tracker == null || where.places.isEmpty() || place >= placesAt.size())
			{
				return;
			}
			where(Shown.Where.NONE, 0);
			if (place < 0)
			{
				log.debug("Stuck: the player stays at {}", where());
				said("The plan stays here.");
			}
			else
			{
				go(placesAt.get(place), 0, true);
			}
			changed();
		});
	}

	/** Takes back where Stuck went. */
	void unstick()
	{
		if (where.undo)
		{
			where(Shown.Where.NONE, 0);
			change(Tracker::undo, "Undo after Stuck");
		}
	}

	/** The words beside the mouse while it is on the Stuck button. */
	String stuckTip()
	{
		return (odd() == null ? "Is the plan not where you are?" : odd()) + "</br>Press to look where you are in your quests</br>" + lastAsk() + "</br>Right click: copy the last requests";
	}

	/** Why the plan is probably not where the player is, or null. */
	private String odd()
	{
		return oddQuest != null && time - oddSince > ODD ? oddQuest + " has moved on, and the plan is at another quest." : paged ? "You turned several steps on." : null;
	}

	/** Once a tick: has a quest moved on that the plan is not at? */
	private void watchOdd()
	{
		time++;
		String at = tracker.target() == null || tracker.target().kind != Line.Kind.STEP ? null : tracker.target().title;
		if (tracker.rises() != rises)
		{
			rises = tracker.rises();
			String m = tracker.moved();
			// The last step of a part moves the quest and the plan at about the same time: that is no surprise.
			oddQuest = m == null || time - stood.getOrDefault(m, -1000) <= ODD ? null : m;
			oddSince = time;
		}
		if (at != null)
		{
			stood.put(at, time);
			oddQuest = at.equals(oddQuest) ? null : oddQuest;
		}
		paged &= !pages.isEmpty() && now() - pages.peekLast() < 6 * PAGED;
	}

	private String nothingToSwitch()
	{
		return !questHelper.there() ? "Quest Helper is not installed or is switched off." : config.guiding() == PlannerRouteConfig.Guiding.OWN ? "Quest Helper is not asked: our own steps are chosen in the settings."
			: conductor.paused() ? "The route is paused. Press Go on in the side panel first." : "Nothing to switch to: this step is no quest in Quest Helper.";
	}

	/**
	 * A right click on Switch: the last requests to Quest Helper and what came back go to the clipboard, for finding faults. Names of
	 * quests and times only: not the character's name and nothing else of the account.
	 */
	void copyAsks()
	{
		clientThread.invoke(() ->
		{
			String words = clipboard.test(asks.copy(now(), state())) ? COPIED_ASKS : CLIPBOARD_BUSY;
			log.debug("The last requests to Quest Helper were asked for");
			say(words);
			if (tracker != null)
			{
				said(words);
				refresh(here, true);
			}
		});
	}

	/** How things stand now, in one line for the copy above. */
	private String state()
	{
		String wants = conductor.toSwitch();
		String theirs = !conductor.heard() ? "Quest Helper has not said what it shows" : conductor.selected() == null ? "Quest Helper shows no quest" : "Quest Helper shows " + conductor.selected();
		return "Now: " + (!questHelper.there() ? "Quest Helper is not installed or is switched off"
			: config.guiding() == PlannerRouteConfig.Guiding.OWN ? "our own steps are chosen in the settings; " + theirs
			: (tracker == null ? "no route is loaded" : conductor.paused() ? "the route is paused by the player" : wants == null ? "the plan is at no quest of Quest Helper" : "the plan wants " + wants) + "; " + theirs + (conductor.aside() ? ", picked by the player" : "")) + ".";
	}

	/** One line about the last request to Quest Helper, for the Switch button in the side panel. Any thread. */
	String lastAsk()
	{
		return asks.last(now());
	}

	/** The words beside the mouse while it is on the Switch button of the box. */
	String switchTip()
	{
		String to = conductor.toSwitch();
		return (to == null ? nothingToSwitch() : "Quest Helper goes to " + to) + "</br>" + lastAsk() + "</br>Right click: copy the last requests";
	}

	/** The arrows in the box: look at the next or previous step. Nothing is ticked. */
	void page(boolean forward)
	{
		if (forward)
		{
			long now = now();
			clientThread.invoke(() ->
			{
				pages.addLast(now);
				while (now - pages.peekFirst() > PAGED)
				{
					pages.removeFirst();
				}
				paged |= pages.size() >= PAGES;
			});
		}
		change(t -> t.page(forward), forward ? "one page on" : "one page back");
	}

	/** The box on screen becomes one line, or opens again. Remembered by RuneLite like any other setting. */
	void fold()
	{
		configManager.setConfiguration(PlannerRouteConfig.GROUP, "folded", !config.folded());
	}

	/** Whether the route is what the player follows now: not paused, and no other quest opened by hand. What to put away is said only then. */
	boolean follows()
	{
		return !lead.paused && !conductor.aside();
	}

	/** The arrow forward in the box. Where this part is probably over it is Next: the player says that it is. Else the next step that is not done. */
	void forward()
	{
		if (lead.probablyOver)
		{
			next();
		}
		else
		{
			page(true);
		}
	}

	boolean bankSeen()
	{
		return bankAt != null;
	}

	Tracker tracker()
	{
		return tracker;
	}

	/**
	 * What to head for right now. While something to buy or pick up comes first (holds), it is the only thing with a path, a list of
	 * transport and marks: everything that shows a way asks here. Never null.
	 */
	Goal goal()
	{
		return goal;
	}

	Hunt hunt()
	{
		return hunt;
	}

	/** The place that is marked in the world and on the minimap now, or null. */
	Spot marked()
	{
		Goal g = goal;
		Shown s = shown;
		// Not the shop or the place of what lies in the bank.
		return g.holds ? g.place : s == null || g.waits(s.line) ? null : s.line.spot;
	}

	/** What the player has, for the shop window. On the client thread. */
	Bag bag()
	{
		return bag;
	}

	/** What the buttons in the side panel do. They are pressed on Swing's thread. */
	class Actions
	{
		void load()
		{
			String text;
			try
			{
				text = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
			}
			catch (UnsupportedFlavorException e)
			{
				panel.say("The clipboard holds no text. Copy the route first, then press the button again.");
				return;
			}
			catch (IOException | IllegalStateException e)
			{
				panel.say("Another program is using the clipboard. Try again.");
				return;
			}
			loadText(text);
		}

		/** Only after this button: the account goes to the clipboard and nowhere else. */
		void copyAccount()
		{
			clientThread.invoke(() ->
			{
				AccountExport.Copy c;
				try
				{
					c = account();
				}
				catch (IllegalStateException e)
				{
					log.warn("the account could not be read", e);
					say(e.getMessage());
					return;
				}
				if (c != null)
				{
					SwingUtilities.invokeLater(() -> put(c));
				}
			});
		}

		private void put(AccountExport.Copy c)
		{
			try
			{
				Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(c.text), null);
			}
			catch (IllegalStateException e)
			{
				panel.say("Another program is using the clipboard. Try again.");
				return;
			}
			log.debug("Account copied to the clipboard");
			panel.say("Your account is on the clipboard: " + c.quests + " quests, " + c.skills + " skills, " + (c.bank < 0 ? "without your bank" : "a bank with " + c.bank + " different items") + ". Paste it on the My account page of the quest planner. Your character's name is in it.");
		}

		void done()
		{
			next();
		}

		/** "Pause the route" and "Go on with the route": the one button for doing something else for a while. */
		void pause()
		{
			change(t ->
			{
				if (conductor.paused())
				{
					conductor.resume();
				}
				else
				{
					conductor.pause();
				}
			}, "Pause the route, or go on with it");
		}

		void switchQuest()
		{
			PlannerRoutePlugin.this.switchQuest();
		}

		/** The one button, whatever it says at this moment. */
		void switchOrStuck()
		{
			Shown s = PlannerRoutePlugin.this.shown();
			if (s == null || s.toSwitch.stuck)
			{
				stuck();
			}
			else
			{
				PlannerRoutePlugin.this.switchQuest();
			}
		}

		void copyAsks()
		{
			PlannerRoutePlugin.this.copyAsks();
		}

		/** Asked for when the mouse rests on the button. */
		String lastAsk()
		{
			return PlannerRoutePlugin.this.lastAsk();
		}

		/** The time in milliseconds, for the pulse of the button. */
		long now()
		{
			return PlannerRoutePlugin.this.now();
		}

		void skip()
		{
			PlannerRoutePlugin.this.skip();
		}

		void back()
		{
			change(Tracker::back, "Back");
		}

		void undo()
		{
			change(Tracker::undo, "Undo");
		}

		void jump(int line)
		{
			change(t -> t.jump(line), "chosen in the list");
		}

		void toggle(int line)
		{
			change(t -> t.toggle(line), "tick changed in the list");
		}

		/** For a quest in which the game does not tell where the player is. */
		void here(int line)
		{
			change(t -> t.here(line), "the player said: I am here");
		}

		void remove()
		{
			clientThread.invoke(PlannerRoutePlugin.this::removeRoute);
		}
	}

	/** Done with this step, or, while Quest Helper leads, with this whole part of the quest. */
	private void next()
	{
		change(t ->
		{
			// The player goes on with the route: a quest that they looked at in Quest Helper in between does not hold it up.
			conductor.follow();
			// While the route is paused the box is about the whole part of the quest as well, see Shown.of: so is the button.
			Line l = t.current();
			boolean whole = lead.helper || (lead.paused && l != null && !l.helpers.isEmpty() && (l.kind != Line.Kind.STEP || l.step != null));
			if (whole && !looking(l))
			{
				t.finishRun();
			}
			else
			{
				t.done();
			}
		}, "Done or Next");
	}

	private interface Change
	{
		void on(Tracker t);
	}

	/** why: for the log. */
	private void change(Change c, String why)
	{
		clientThread.invoke(() ->
		{
			if (tracker != null)
			{
				int before = tracker.position();
				c.on(tracker);
				moved(before, why);
				changed();
			}
		});
	}

	/** Swing's thread. */
	void loadText(String text)
	{
		Guide g = guide;
		if (g == null)
		{
			panel.say("The plugin is still reading the quest steps. Try again in a moment.");
			return;
		}
		try
		{
			Route route = Route.of(RouteFile.parse(gson, text), g);
			clientThread.invoke(() -> adopt(route, text.trim()));
		}
		catch (IllegalArgumentException e)
		{
			// Without the quoted part: that comes from the clipboard.
			log.debug("Text from the clipboard refused: {}", e.getMessage().replaceAll("\"[^\"]*\"", "\"...\""));
			panel.say(e.getMessage());
		}
	}

	/** One line in the log for each change of place. */
	/** Quest Helper's steps and conditions, lined up with the quest steps that were just read. Not on the client thread. */
	private void readHelperSteps() throws IOException
	{
		try (InputStream more = PlannerRoutePlugin.class.getResourceAsStream(HelperSteps.FILE))
		{
			HelperSteps helperSteps = more == null ? null : HelperSteps.read(gson, new InputStreamReader(more, StandardCharsets.UTF_8));
			// Made for other quest steps than these: its step numbers would point at the wrong steps.
			helperWatch = new HelperWatch(helperSteps != null && Objects.equals(helperSteps.stamp, guide.stamp) ? helperSteps : null);
			log.debug("Quest Helper's conditions read: {}", helperSteps == null ? "none" : helperSteps.quests.size() + " quests, Quest Helper " + helperSteps.helperVersion);
		}
	}

	/** For tests. */
	HelperSteps helperSteps()
	{
		return helperWatch.steps;
	}

	/** The step that the developer client's bridge names for the quest of our line, or -1. */
	private int theirPlace()
	{
		Line l = tracker.current();
		HelperSteps.Quest q = l == null || l.quest == null || helperWatch.steps == null ? null : helperWatch.steps.quest(l.quest.name);
		return q == null ? -1 : questHelper.place(l.quest.helpers, q.walk);
	}

	private void moved(int before, String why)
	{
		if (tracker.position() != before)
		{
			log.debug("Now {}. Why: {}", where(), why);
		}
	}

	private String where()
	{
		Line l = tracker.current();
		if (l == null)
		{
			return "at the end of the route";
		}
		String what = l.kind == Line.Kind.PICKUP ? "get " + l.item : l.kind == Line.Kind.TRAIN ? "train " + l.skill + " to " + l.level : l.kind == Line.Kind.TRAVEL ? "travel"
			: l.title + (l.step == null ? ", own text" : " step " + l.step.n) + (l.fight() ? ", a fight" : "");
		RouteFile.Stop s = tracker.route.stop(l);
		return "stop " + s.n + " (" + s.place + "), line " + (tracker.position() + 1) + " of " + tracker.route.lines.size() + ": " + what;
	}

	private void adopt(Route route, String text)
	{
		Tracker t = new Tracker(route);
		int kept = 0;
		boolean before = unsaved;
		unsaved = configManager.getRSProfileKey() == null || client.getGameState().getState() < GameState.LOADING.getState();
		// Before signing in, the route that is still there is that of the last player. The next one may be somebody else, see signedIn.
		if (tracker != null && before == unsaved)
		{
			t.takeOver(tracker);
			kept = route.lines.size() - t.count(Tracker.Tick.OPEN);
		}
		tracker = t;
		unstuck();
		routeText = text;
		if (conductor.paused())
		{
			// A route that was just brought in is one to follow.
			conductor.resume();
		}
		questStates.clear();
		lookAgain(true);
		placeMe = true;
		saveRoute();
		log.debug("Route loaded from the clipboard: {} stops, {} lines, {} ticked before{}. Now {}", route.stops(), route.lines.size(), kept, unsaved ? ", not signed in yet" : "", where());
		changed();
		say("Route loaded: " + route.stops() + " stops, " + route.lines.size() + " things to do." + (kept > 0 ? " " + kept + " of them were ticked before." : "")
			+ (unsaved ? " It will be saved for the account you sign in with next." : "") + (route.notice == null ? "" : "\n" + route.notice));
	}

	/** For the account, or, before signing in, for the one that signs in next. */
	private void saveRoute()
	{
		savedPlace = null;
		if (unsaved)
		{
			configManager.setConfiguration(PlannerRouteConfig.GROUP, WAITING_ROUTE, Packed.pack(routeText));
			return;
		}
		configManager.setRSProfileConfiguration(PlannerRouteConfig.GROUP, ROUTE, Packed.pack(routeText));
		forgetWaiting();
	}

	private void forgetWaiting()
	{
		configManager.unsetConfiguration(PlannerRouteConfig.GROUP, WAITING_ROUTE);
		configManager.unsetConfiguration(PlannerRouteConfig.GROUP, WAITING_PLACE);
	}

	/** An account is there now: the route that waited belongs to it. */
	private void signedIn()
	{
		unsaved = false;
		Tracker own = ownRoute();
		if (own != null)
		{
			tracker.takeOver(own);
		}
		lookAgain(true);
		saveRoute();
		log.debug("The route that was loaded before signing in is saved for this account{}", own == null ? "" : ", with the ticks of its last route");
	}

	/** The route that this account had until now, or null. */
	private Tracker ownRoute()
	{
		String text = Packed.unpack(saved(ROUTE, WAITING_ROUTE));
		if (text == null || guide == null)
		{
			return null;
		}
		try
		{
			Tracker t = new Tracker(Route.of(RouteFile.parse(gson, text), guide));
			String place = saved(PLACE, WAITING_PLACE);
			return place != null && t.restore(place) ? t : null;
		}
		catch (IllegalArgumentException e)
		{
			log.warn("The last route of this account cannot be used: {}", e.getMessage());
			return null;
		}
	}

	private String saved(String key, String waiting)
	{
		return unsaved ? configManager.getConfiguration(PlannerRouteConfig.GROUP, waiting) : configManager.getRSProfileConfiguration(PlannerRouteConfig.GROUP, key);
	}

	/** Bring back the route of the account that is signed in, or one that still waits for an account. */
	private void openSaved()
	{
		if (guide == null)
		{
			return;
		}
		unsaved = configManager.getConfiguration(PlannerRouteConfig.GROUP, WAITING_ROUTE) != null;
		if (!unsaved && configManager.getRSProfileKey() == null)
		{
			return;
		}
		String text = Packed.unpack(saved(ROUTE, WAITING_ROUTE));
		if (text == null)
		{
			if (unsaved)
			{
				forgetWaiting();
				openSaved();
			}
			else if (saved(ROUTE, WAITING_ROUTE) != null)
			{
				log.warn("The saved route is damaged");
				say("The saved route is damaged. Load it from the clipboard again.");
			}
			return;
		}
		try
		{
			Route route = Route.of(RouteFile.parse(gson, text), guide);
			Tracker t = new Tracker(route);
			String place = saved(PLACE, WAITING_PLACE);
			boolean found = place == null || t.restore(place);
			tracker = t;
			unstuck();
			routeText = text;
			lookAgain(true);
			log.debug("Saved route opened: {} stops, {} lines{}. Now {}", route.stops(), route.lines.size(), found ? "" : ", but the place in it could not be read", where());
			changed();
			say(found ? route.notice : "The route is back, but your place in it could not be read. Search for your stop and choose it.");
		}
		catch (IllegalArgumentException e)
		{
			log.warn("The saved route cannot be used: {}", e.getMessage());
			unsaved = false;
			say("The saved route cannot be used any more. Load it from the clipboard again.");
		}
	}

	private void removeRoute()
	{
		forget();
		unsaved = false;
		log.debug("Route removed");
		forgetWaiting();
		if (configManager.getRSProfileKey() != null)
		{
			configManager.unsetRSProfileConfiguration(PlannerRouteConfig.GROUP, ROUTE);
			configManager.unsetRSProfileConfiguration(PlannerRouteConfig.GROUP, PLACE);
		}
		say("The route is removed.");
	}

	private void forget()
	{
		tracker = null;
		unstuck();
		routeText = null;
		savedPlace = null;
		shown = null;
		ahead = Ahead.NOTHING;
		here = null;
		ledTo = null;
		reached = null;
		walks.clear();
		trip.forget();
		doing.clear();
		watched = null;
		lead = Shown.Lead.OURS;
		sign = StepWatch.Sign.NONE;
		saidMarks = "";
		saidStep = null;
		pointedAt = null;
		questStates.clear();
		scene.clear();
		starts.clear();
		marks.clear();
		wayFinder.clear();
		shortestPath.stop();
		show();
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged e)
	{
		clientThread.invoke(() ->
		{
			if (!running || e.getNewProfile() == null)
			{
				return;
			}
			conductor.restart();
			forgetBank();
			if (unsaved && tracker != null)
			{
				signedIn();
				changed();
				return;
			}
			forget();
			openSaved();
		});
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (e.getGameState() == GameState.LOADING || e.getGameState() == GameState.LOGIN_SCREEN || e.getGameState() == GameState.HOPPING)
		{
			scene.clear();
			starts.clear();
			scene.forgetGround();
		}
		if (e.getGameState() == GameState.LOGIN_SCREEN || e.getGameState() == GameState.HOPPING)
		{
			// The game forgets its arrow; point again when the player is back.
			wayFinder.clear();
			pointedAt = null;
		}
		if (e.getGameState() == GameState.LOGIN_SCREEN || e.getGameState() == GameState.HOPPING || e.getGameState() == GameState.LOGGING_IN)
		{
			ticksIn = 0;
			bankOpened = false;
			lookAgain(false);
		}
		if (e.getGameState() == GameState.LOADING)
		{
			// A new area: a plain look at the numbers, which catches what an event may have missed. The quest list is asked in turn, not all at once.
			numbersChanged = true;
		}
		if (e.getGameState() == GameState.LOGIN_SCREEN)
		{
			saveBank();
			questHelper.forget();
			conductor.restart();
		}
	}

	@Subscribe
	public void onItemSpawned(ItemSpawned e)
	{
		scene.appeared(e.getTile(), e.getItem());
	}

	@Subscribe
	public void onItemDespawned(ItemDespawned e)
	{
		scene.vanished(e.getTile(), e.getItem());
	}

	@Subscribe
	public void onPluginMessage(PluginMessage e)
	{
		questHelper.hear(e);
		if (shortestPath.hear(e))
		{
			walks.heard();
			trip.heard();
			drawPath();
			shortestPath.go();
		}
	}

	/** The quest that the player looks at in Quest Helper by their own hand, and the game's number for it when they picked it. */
	private String lookedAt;
	private int lookedNumber;

	/** The game's own number for the progress of one of Quest Helper's quests; 0 where it has none that we know. */
	private int number(String helper, GameFacts facts)
	{
		return QuestProgress.number(guide.questOfHelper(helper), facts);
	}

	/**
	 * The words of the step that Quest Helper shows while it leads. Not while the player looks at another quest there: those words are
	 * about that quest, and the plan must not take them for its own.
	 */
	private String theirWords()
	{
		return lead.helper && lead.chosen == null ? questHelper.step() : null;
	}

	/** Tell Quest Helper which quest is next, if the player lets us. */
	private Shown.Lead conduct(GameFacts facts)
	{
		Shown.Lead before = lead;
		conductor.setup(config.guiding().rule, questHelper.there());
		// A quest that the player picked in Quest Helper by their own hand stays while the plan stands at the same part, see
		// Conductor.stands. Past that only when they are doing that quest: its number has changed since they picked it.
		Line part = tracker.part();
		conductor.stands(part != null ? part : tracker.current(), fighting, lookedAt != null && number(lookedAt, facts) != lookedNumber);
		for (Optional<String> said = questHelper.next(); said != null; said = questHelper.next())
		{
			log.debug("Quest Helper shows {}", said.map(q -> "the quest " + q).orElse("no quest"));
			asks.heard(said.orElse(null), now());
			conductor.answered(said.orElse(null), isFinished(conductor.selected(), facts));
		}
		String looks = conductor.aside() ? conductor.chosen() : null;
		if (looks == null ? lookedAt != null : !looks.equals(lookedAt))
		{
			lookedAt = looks;
			lookedNumber = looks == null ? 0 : number(looks, facts);
		}
		String ask = conductor.tick(wanted(facts), tracker.part(), config.helperPage() && !fighting);
		if (ask != null)
		{
			ask(ask, Asks.Way.ITSELF);
		}
		String shut = conductor.close();
		if (shut != null)
		{
			// The plan does something that is not for Quest Helper, and it still has a quest open: it would point somewhere else.
			log.debug("Asked Quest Helper to close {}: the plan does something else now", shut);
			asks.closing(shut, now());
			questHelper.stop(shut);
		}
		if (conductor.shows() && Shown.COPIED.equals(switchSaid))
		{
			// It listens after all, and is on the quest: nothing to paste.
			switchSaid = null;
		}
		Shown.Lead now = lead(facts);
		tell(before, now);
		return now;
	}

	/**
	 * The one way to Quest Helper, whether the plan asks by itself at a tick or the player pressed Switch. What was asked and what came
	 * back is kept in a few words, see Asks: the button tells the last of them, and a right click on it copies them.
	 */
	private void ask(String quest, Asks.Way way)
	{
		boolean page = conductor.page();
		log.debug("Asked Quest Helper to show {}{}, {}", quest, page ? " and its page" : "", way.words);
		asks.asked(quest, way, page, now());
		questHelper.show(quest, page, conductor.path());
	}

	/**
	 * In a fight nothing of ours may draw the eye. The game shows a fight, see GameFacts; or the step of the plan is a fight and the
	 * player stands at it.
	 */
	private boolean fighting(GameFacts facts)
	{
		Line line = tracker.current();
		Spot at = facts.here();
		return facts.fighting() || (line != null && line.fight() && line.spot != null && at != null && line.spot.distance(at) <= AT_FIGHT);
	}

	private NoPets noPets;

	/** A cat or another pet that is with the player and that the quest refuses: what to do about it, or null. Somebody of a quest who walks along is no pet. */
	private String pet()
	{
		noPets = noPets == null ? NoPets.read(gson) : noPets;
		NPC f = client.getFollower();
		return noPets.say(tracker, f != null && f.getComposition() != null && f.getComposition().isFollower(), noPets.any(byName().keySet()));
	}

	/** The Switch button as it stands now. */
	private Shown.Switch toSwitch()
	{
		boolean wrong = conductor.flash();
		boolean odd = tracker != null && !lead.paused && odd() != null;
		boolean due = wrong && !fighting;
		return new Shown.Switch(conductor.toSwitch(), due, (due || (odd && !fighting)) && config.flashSwitch(), switchSaid, !wrong || odd);
	}

	/** Which task of a diary Quest Helper shows: see DiaryOrder. Read when it is first needed. */
	private DiaryOrder diaryOrder;
	/**
	 * What the plan knows of the diaries: which task a line of the route is, and whether the game marks a task as done. With these two
	 * answers Quest Helper leads to a task where it shows that very one.
	 */
	private final DiaryOrder.Marks diaryMarks = DiaryOrder.GAME;

	/**
	 * Quest Helper's names for what the plan is at or travels to: the one answer for the conductor. Empty where Quest Helper should not
	 * lead, see Tracker.helpers. facts: null where the game cannot be asked.
	 */
	private List<String> wanted(GameFacts facts)
	{
		if (diaryOrder == null)
		{
			diaryOrder = DiaryOrder.load(gson);
		}
		tracker.diary(diaryOrder, diaryMarks, facts);
		return tracker.helpers();
	}

	/** Who guides, as the conductor stands now. facts: null where the game cannot be asked, such as before signing in. */
	private Shown.Lead lead(GameFacts facts)
	{
		return lead(conductor, tracker.goal(), tracker.led(), facts != null && (sign == StepWatch.Sign.PROBABLY || tracker.runProbablyOver(facts)));
	}

	/** As below, for a line that Quest Helper does not lead to as a task of a diary. */
	static Shown.Lead lead(Conductor conductor, Line line, boolean probablyOver)
	{
		return lead(conductor, line, null, probablyOver);
	}

	/**
	 * line: the goal of the plan right now. led: the task of a diary that Quest Helper shows and leads to, see Tracker.diary; else null.
	 * probablyOver: a sign that this part of the quest is behind the player.
	 */
	static Shown.Lead lead(Conductor conductor, Line line, Line led, boolean probablyOver)
	{
		// A line with our own text only, such as a task of a diary: Quest Helper has the diary, but picks the order of its tasks by itself
		// and may show another one. So the task that the route wants here stays ours, with our own words, mark and path, and Quest Helper
		// is not asked for the diary at all: its arrow would point at that other task. Only where it shows this very task does it lead.
		boolean own = line != null && line.kind == Line.Kind.STEP && line.step == null && led == null;
		// The diary is in Quest Helper all the same, which is worth a word in the box.
		String also = own && line.diary && !line.helpers.isEmpty() && conductor.ready() ? line.helpers.get(0) : null;
		// Our own steps as the fallback: only worth a word at a step of a quest.
		return new Shown.Lead(conductor.guides() && !own, own ? also : conductor.quest(), conductor.shows(), own ? null : conductor.toOpen(), conductor.paused(), conductor.aside() ? conductor.chosen() : null,
			probablyOver, line != null && line.step != null ? conductor.fallback() : null);
	}

	/** For the log: who leads now, and whether this part seems to be over. */
	private void tell(Shown.Lead before, Shown.Lead now)
	{
		if (now.paused != before.paused)
		{
			log.debug(now.paused ? "The route is paused by the player: Quest Helper is left alone" : "The route goes on");
		}
		else if (now.chosen != null && !now.chosen.equals(before.chosen))
		{
			log.debug("The player looks at {} in Quest Helper. It stays; the route goes on", now.chosen);
		}
		else if (now.open != null && !now.open.equals(before.open))
		{
			log.debug("Quest Helper does not say what it shows: the player opens {} there", now.open);
		}
		else if (now.helper != before.helper)
		{
			log.debug(now.helper ? "Quest Helper leads, our marks are off" : "Our own marks are on");
		}
		if (now.fallback != null && !now.fallback.equals(before.fallback))
		{
			log.debug("Our own steps inside this quest: {}", now.fallback);
		}
		if (now.probablyOver && !before.probablyOver)
		{
			log.debug("Probably done here, waiting for Next. Sign: {}", sign == StepWatch.Sign.PROBABLY ? "Quest Helper went on to a later step" : "the quest's number");
		}
	}

	/** For the log: the step that Quest Helper shows, and what our quest steps make of it. */
	private void tellStep()
	{
		String words = theirWords();
		if (words == null || words.equals(saidStep))
		{
			return;
		}
		saidStep = words;
		Guide.Quest q = guide.questOfHelper(conductor.selected());
		int[] ours = q == null ? null : q.seen.get(StepWatch.key(words));
		log.debug("Quest Helper's step: \"{}\", {}", Shown.cut(words, 80), ours == null || ours.length < 3 ? "not known to us" : (ours[2] == 1 ? "is our step " : "by its place our step ") + ours[0] + (ours[1] == ours[0] ? "" : " to " + ours[1]));
	}

	/** What Quest Helper tells us, for whoever keeps the plan in step with it: the quest that it shows, null for none or when it does not say. */
	String helperQuest()
	{
		return conductor.selected();
	}

	/** The words of the step that Quest Helper shows, or null when it does not say. Only an extra sign: the plan does not depend on it. */
	String helperStep()
	{
		return questHelper.step();
	}

	private boolean isFinished(String helper, GameFacts facts)
	{
		Guide.Quest q = helper == null ? null : guide.questOfHelper(helper);
		return q != null && q.id != null && facts.finished(q.id);
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged e)
	{
		read(e.getContainerId(), e.getItemContainer());
	}

	private void readBags()
	{
		if (client.getGameState() == GameState.LOGGED_IN)
		{
			read(InventoryID.INV, client.getItemContainer(InventoryID.INV));
			read(InventoryID.WORN, client.getItemContainer(InventoryID.WORN));
		}
	}

	/** A step that only gathers something is over when the things are carried: look at once, not at the next round. See Gather. */
	private void carriedChanged()
	{
		if (tracker != null && tracker.gathers())
		{
			numbersChanged = true;
		}
	}

	private void read(int id, ItemContainer c)
	{
		if (c == null)
		{
			return;
		}
		if (id == InventoryID.INV)
		{
			Map<Integer, Integer> as = count(c, false);
			Map<Integer, Integer> notes = new HashMap<>();
			as.forEach((item, n) ->
			{
				int plain = itemManager.canonicalize(item);
				if (plain != item)
				{
					notes.merge(plain, n, Bag::plus);
				}
			});
			bag.carried(as);
			bag.noted(notes);
			carriedChanged();
		}
		else if (id == InventoryID.WORN)
		{
			bag.worn(count(c, false));
			carriedChanged();
		}
		else if (id == InventoryID.BANK)
		{
			// Closing the bank empties the container as well; that is not an empty bank.
			if (bankOnScreen())
			{
				boolean first = bankAt == null;
				bag.bank(count(c, true));
				bankOwner = export.owner();
				bankAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
				bankOpened = false;
				bankChanged = true;
				if (first)
				{
					log.debug("Bank seen: {} different items", bag.bank().size());
				}
				tellBank();
				if (first)
				{
					show();
				}
			}
		}
	}

	private void forgetBank()
	{
		bag.bank(null);
		bankAt = null;
		bankOwner = null;
		bankChanged = false;
		bankLooked = false;
		bankAsked = false;
		tellBank();
	}

	static final String OPEN_BANK = ": open your bank once. Until then the plugin cannot tell what is in it, and may send you for things that you have there.";

	/**
	 * Once after signing in, when a route is loaded and nothing is known of this character's bank, not from an earlier time either: said
	 * in the game's chat, where it is read. What the plugin never saw it never counts as owned.
	 */
	private void askForBank()
	{
		if (bankAsked || !bankLooked || tracker == null)
		{
			return;
		}
		bankAsked = true;
		if (bankAt == null)
		{
			client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", Connection.US + OPEN_BANK, null);
		}
	}

	/** Once the bank is closed: not after every item that moves. */
	private void saveBank()
	{
		if (bankChanged && bag.bank() != null && configManager.getRSProfileKey() != null)
		{
			configManager.setRSProfileConfiguration(PlannerRouteConfig.GROUP, BANK, BankMemory.save(bag.bank(), bankAt, bankOwner));
			bankChanged = false;
		}
	}

	/** The bank as this account left it, from an earlier time. */
	private void openBank()
	{
		if (bankAt != null || bankLooked || configManager.getRSProfileKey() == null)
		{
			return;
		}
		bankLooked = true;
		BankMemory m = BankMemory.read(configManager.getRSProfileConfiguration(PlannerRouteConfig.GROUP, BANK), export.owner());
		if (m != null)
		{
			bag.bank(m.items);
			bankAt = m.at;
			bankOwner = export.owner();
			log.debug("Bank of an earlier time opened: {} different items", m.items.size());
			tellBank();
			show();
		}
	}

	private boolean bankOnScreen()
	{
		Widget open = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		return open != null && !open.isHidden();
	}

	/** Whether the player has just closed the bank, at the line of the route where they are now. */
	private boolean leavingBank()
	{
		if (bankOnScreen())
		{
			bankLine = tracker.position();
			bankLeft = LEAVING;
			return false;
		}
		if (bankLine >= 0 && (bankLeft-- <= 0 || bankLine != tracker.position()))
		{
			bankLine = -1;
		}
		return bankLine >= 0;
	}

	private void tellBank()
	{
		PlannerRoutePanel p = panel;
		Instant at = bankAt;
		SwingUtilities.invokeLater(() -> p.bank(at == null ? null : at.atZone(ZoneId.systemDefault()).toLocalDateTime()));
	}

	/** The bank's content can come before its window or after it. */
	@Subscribe
	public void onWidgetLoaded(WidgetLoaded e)
	{
		if (e.getGroupId() == InterfaceID.BANKMAIN)
		{
			bankOpened = true;
		}
	}

	/** The account as text for the clipboard, or null after telling the player what to do first. On the client thread. */
	AccountExport.Copy account()
	{
		String wait = guide == null ? "The plugin is still starting. Press Copy my account again in a few seconds." : export.wait(ticksIn);
		if (wait != null)
		{
			say(wait);
			return null;
		}
		forgetOther();
		GameFacts facts = new GameFacts(client, bag);
		facts.settings(configManager);
		AccountExport.Copy c = export.make(guide, bag.bank(), bankAt, i -> count(i, true), Behind.places(helperWatch, guide.quests(), facts), Instant.now().truncatedTo(ChronoUnit.SECONDS));
		log.debug("Account read: {} quests, {} skills, {} diary tasks, {}", c.quests, c.skills, c.diaryTasks, c.bank < 0 ? "no bank" : "bank " + c.bank + " items");
		return c;
	}

	/** Another character, or the same one on Hardcore Worlds: that is another bank. */
	private void forgetOther()
	{
		if (bankAt != null && !export.owner().equals(bankOwner))
		{
			forgetBank();
		}
	}

	/** A noted item in the bank is the item itself, but one you carry is of no use for a quest. */
	private Map<Integer, Integer> count(ItemContainer c, boolean plain)
	{
		Map<Integer, Integer> out = new HashMap<>();
		for (Item i : c.getItems())
		{
			// The amount of a placeholder is 0.
			if (i.getId() > 0 && i.getQuantity() > 0 && i.getId() != ItemID.BANK_FILLER)
			{
				out.merge(plain ? itemManager.canonicalize(i.getId()) : i.getId(), i.getQuantity(), Bag::plus);
			}
		}
		return out;
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		if (client.getGameState() == GameState.LOGGED_IN)
		{
			ticksIn++;
			forgetOther();
			if (bankOpened)
			{
				read(InventoryID.BANK, client.getItemContainer(InventoryID.BANK));
			}
			openBank();
			askForBank();
			if (bankChanged && !bankOnScreen())
			{
				saveBank();
			}
		}
		if (tracker == null || client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		if (unsaved && configManager.getRSProfileKey() != null)
		{
			signedIn();
			savePlace();
		}
		walks.tick();
		trip.tick();
		shortestPath.tick();
		int before = tracker.position();
		boolean leaving = leavingBank();
		String why = "the game shows that it is done";
		GameFacts facts = new GameFacts(client, bag, export);
		facts.settings(configManager);
		if (ticksIn >= QuestProgress.SETTLED)
		{
			if (numbersChanged)
			{
				behind.again();
			}
			numbersChanged |= behind.tick(helperWatch, tracker.quests(), facts);
			tracker.behind(behind.sure());
		}
		Tracker.Look look = inStep(facts);
		// While it looks where the player is, nothing else moves the plan.
		boolean free = config.advance() && looking == 0;
		if (looking > 0 && ticksIn >= QuestProgress.SETTLED)
		{
			look(facts);
		}
		watchOdd();
		before = tracker.position();
		String theirWords = theirWords();
		StepWatch.Place theirs = watch.place(tracker.route, tracker.position(), theirWords);
		String saw = lead.paused ? null : watch(facts, theirWords);
		tracker.guided(questHelper.there() && config.guiding() != PlannerRouteConfig.Guiding.OWN);
		tracker.banks(banks);
		boolean handed = tracker.leftToQuestHelper();
		// The same question asked of the game itself: which step must Quest Helper be at, by its own conditions?
		HelperWatch.Look worked = lead.helper && !lead.paused ? helperWatch.look(tracker.route, tracker.position(), facts, theirPlace()) : HelperWatch.Look.UNKNOWN;
		workedExact = worked.exact;
		int theirLine = Math.max(theirs.line, Math.max(worked.line, worked.left));
		boolean moved = free && tracker.advance(facts, theirLine, saw != null);
		if (moved && handed)
		{
			why = "Quest Helper gets this in the quest";
		}
		else if (moved && !tracker.proven(tracker.route.lines.get(before), facts))
		{
			why = theirLine > before ? (worked.left > Math.max(theirs.line, worked.line) ? "Quest Helper has left this step" : worked.line > theirs.line ? "Quest Helper is past this, by what the game shows" : "Quest Helper is at a later step") : saw != null ? saw : why;
		}
		if (!moved && free && ((theirs.exact && tracker.putBack(theirs.line, facts)) || (worked.exact >= 0 && tracker.putBack(worked.exact, facts))))
		{
			moved = true;
			why = "Quest Helper is still at this step";
		}
		if (!moved && leaving && free && !lead.paused && tracker.leaveBank(facts))
		{
			bankLine = -1;
			moved = true;
			why = "the bank was closed with everything taken";
		}
		if (!moved)
		{
			sign = watch.tick(tracker.route, tracker.position(), theirWords());
			moved = free && sign == StepWatch.Sign.SURE && tracker.passRun();
			why = "Quest Helper went on to a later step";
		}
		if (moved || sign == StepWatch.Sign.SURE)
		{
			// Sure, but the player does not want it to move on by itself, or looks back at something.
			sign = moved ? StepWatch.Sign.NONE : StepWatch.Sign.PROBABLY;
		}
		if (!moved && sign == StepWatch.Sign.NONE && worked.probably)
		{
			sign = StepWatch.Sign.PROBABLY;
		}
		tracker.look(facts);
		// While Quest Helper guides a quest, the player follows it and needs no word from us about the place in it.
		progressNote = lead.helper ? null : QuestProgress.note(tracker.current(), facts);
		boolean news = questNews(facts) || (look != null && look.changed());
		if (moved)
		{
			moved(before, why);
			savePlace();
		}
		fighting = fighting(facts);
		if (switchSaidFor > 0 && --switchSaidFor == 0)
		{
			switchSaid = null;
		}
		if (whereFor > 0 && (--whereFor == 0 || (!where.places.isEmpty() && moved)))
		{
			where(Shown.Where.NONE, 0);
		}
		lead = conduct(facts);
		tellStep();
		refresh(facts.here(), moved || news);
	}

	/** One of the game's numbers that this route reads has changed: look at the whole route again at the next tick. Other numbers, such as those of a fight, are let pass. */
	@Subscribe
	public void onVarbitChanged(VarbitChanged e)
	{
		Tracker t = tracker;
		if (t == null || numbersChanged)
		{
			return;
		}
		if (numbersOf != t)
		{
			routeNumbers = t.numbers(export::diaryNumber);
			numbersOf = t;
		}
		numbersChanged = routeNumbers.contains(e.getVarpId()) || (e.getVarbitId() > 0 && routeNumbers.contains(-e.getVarbitId()));
	}

	/** The numbers that the route in numbersOf reads, see Tracker.numbers. */
	private java.util.Set<Integer> routeNumbers = Collections.emptySet();
	private Tracker numbersOf;
	/** For this many ticks after signing in a number that rises is the game still filling in, not the player going on with another quest. */
	private static final int QUIET = 16;

	/** A full look is due: after signing in, hopping, or a route that is new or back. fresh: say afterwards what the game knows about the route. */
	private void lookAgain(boolean fresh)
	{
		looks = 2;
		found = fresh ? 0 : found;
		introduce |= fresh;
		behind.afresh();
		if (tracker != null)
		{
			tracker.lookAfresh();
		}
	}

	private static final int LOOK_EVERY = 8;

	/**
	 * The standing check that keeps the plan in step with the game, see Tracker.catchUp: a look at the numbers of every quest of the route
	 * when one of the numbers the route reads has changed, in a new area, and every few seconds in case a change was missed; a look at
	 * the whole quest list as well after signing in, hopping and for a new route. The switch "Move on by itself" is about the place only: what the
	 * game shows to be done is ticked either way.
	 * @return what changed, or null when there was nothing to look at
	 */
	private Tracker.Look inStep(GameFacts facts)
	{
		if (ticksIn < QuestProgress.SETTLED || (looks == 0 && !numbersChanged && !tracker.waiting() && ++sinceLook < LOOK_EVERY))
		{
			return null;
		}
		boolean all = looks > 0;
		numbersChanged = false;
		sinceLook = 0;
		tracker.settling(ticksIn < QUIET);
		Tracker.Look look = tracker.catchUp(facts, all, (config.advance() || placeMe) && looking == 0);
		found += look.ticked;
		if (look.changed())
		{
			log.debug("In step with the game again: {} ticked, {} opened again, line {} to line {}{}. Now {}", look.ticked, look.reopened, look.from + 1, look.to + 1,
				look.words == null ? "" : ". Why: " + look.words, where());
			savePlace();
		}
		if (all && --looks == 0)
		{
			introduce(facts);
		}
		return look;
	}

	/** Once after the looks that follow signing in or a new route: what the game showed to be done, and where it does not tell. */
	private void introduce(GameFacts facts)
	{
		List<String> dark = new java.util.ArrayList<>();
		for (String name : introduce ? tracker.route.quests : Collections.<String>emptyList())
		{
			Guide.Quest q = guide.quest(name);
			int line = q == null ? -1 : tracker.firstOpen(name);
			if (line >= 0 && QuestProgress.underWay(q, facts) && !QuestProgress.tells(tracker.route.lines.get(line).step))
			{
				dark.add(name);
			}
		}
		String done = found == 0 ? "" : "The game shows that " + found + " of the lines in this route are done already: they are ticked. ";
		String unknown = dark.isEmpty() ? "" : "Started, but the game does not say how far: " + String.join(", ", dark.subList(0, Math.min(3, dark.size())))
			+ (dark.size() > 3 ? " and " + (dark.size() - 3) + " more" : "") + ". In the list, right-click the step you are at and choose I am here.";
		if (!done.isEmpty() || !unknown.isEmpty())
		{
			say((done + unknown).trim() + (introduce && tracker.route.notice != null ? "\n" + tracker.route.notice : ""));
		}
		found = 0;
		introduce = false;
		placeMe = false;
	}

	/** Look at what the player does at the current step. @return why it is done, or null */
	private String watch(GameFacts facts, String theirWords)
	{
		int at = tracker.position();
		Line line = tracker.current();
		if (line != watched)
		{
			watched = line;
			wordsBefore = theirWords;
		}
		int end = line == null ? at : tracker.route.endOfRun(at);
		Doing.Sight s = new Doing.Sight();
		s.here = facts.here();
		s.number = line == null || line.quest == null ? 0 : Tracker.number(line, facts);
		s.carried = byName();
		s.puttingAway = putAway > 0 || bankOnScreen();
		putAway = Math.max(0, putAway - 1);
		String name = words(InterfaceID.ChatLeft.NAME);
		s.speaker = name;
		s.options = options();
		s.talking = name != null || !s.options.isEmpty() || seen(InterfaceID.ChatRight.UNIVERSE) || seen(InterfaceID.Messagebox.UNIVERSE) || seen(InterfaceID.Objectbox.UNIVERSE) || seen(InterfaceID.ObjectboxDouble.UNIVERSE);
		String why = doing.tick(line, at + 1 < end ? tracker.route.lines.get(at + 1) : null, s);
		// Leaving the quest takes more: Quest Helper would be sent to another one. It has to show something else than before.
		// Not when it does not tell us its step: then what we see is all there is, as with our own steps.
		return why != null && lead.helper && lead.told && at + 1 >= end && Objects.equals(theirWords, wordsBefore) ? null : why;
	}

	private boolean seen(int widget)
	{
		Widget w = client.getWidget(widget);
		return w != null && !w.isHidden();
	}

	private String words(int widget)
	{
		return seen(widget) ? client.getWidget(widget).getText() : null;
	}

	private List<String> options()
	{
		Widget menu = seen(InterfaceID.Chatmenu.OPTIONS) ? client.getWidget(InterfaceID.Chatmenu.OPTIONS) : null;
		Widget[] rows = menu == null ? null : menu.getChildren();
		return rows == null ? Collections.emptyList() : Arrays.stream(rows).map(w -> w == null || w.getText() == null ? "" : w.getText()).collect(Collectors.toList());
	}

	/** What is carried, by name; made again only when it changed. */
	private Map<String, Integer> byName()
	{
		if (namedItems != bag.carried())
		{
			namedItems = bag.carried();
			Map<String, Integer> out = new HashMap<>();
			namedItems.forEach((id, n) ->
			{
				String name = itemNames.computeIfAbsent(id, k ->
				{
					ItemComposition c = client.getItemDefinition(k);
					return c == null || c.getName() == null || c.getNote() != -1 ? "" : c.getName();
				});
				if (!name.isEmpty())
				{
					out.merge(name, n, Bag::plus);
				}
			});
			itemsByName = out;
		}
		return itemsByName;
	}

	/** Only read: an item that is dropped was not used for the quest. */
	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked e)
	{
		String option = e.getMenuOption();
		if (option != null && (option.equals("Drop") || option.equals("Destroy") || option.equals("Release") || option.equals("Empty") || option.startsWith("Deposit")))
		{
			putAway = 5;
		}
		// Quest Helper adds "Start Quest Helper" to the game's quest list, and "Start Helper" to its list of diaries. Where it never
		// says what it shows, a click on that is how we learn that the player has opened the quest there. Only read.
		if (tracker != null && e.getMenuAction() == MenuAction.RUNELITE && e.getMenuTarget() != null && ("Start Quest Helper".equals(option) || "Start Helper".equals(option)))
		{
			String quest = Text.removeTags(e.getMenuTarget());
			log.debug("The player started {} in Quest Helper from the game's list", quest);
			conductor.opened(quest);
		}
		// And "Stop Quest Helper" or "Stop Helper" on the quest that is open there.
		if (tracker != null && e.getMenuAction() == MenuAction.RUNELITE && ("Stop Quest Helper".equals(option) || "Stop Helper".equals(option)))
		{
			log.debug("The player closed the quest in Quest Helper from the game's list");
			conductor.shut();
		}
	}

	/**
	 * Only read: the game says that a quest began. Quest Helper may open that quest by itself then, with its "Auto start helper". That
	 * is no choice of the player, so the route does not wait for it.
	 */
	@Subscribe
	public void onChatMessage(ChatMessage e)
	{
		if (e.getType() == ChatMessageType.GAMEMESSAGE && e.getMessage() != null && Text.removeTags(e.getMessage()).startsWith("You've started a new quest"))
		{
			conductor.began();
		}
	}

	/** News about quests comes one at a time, right after signing in in every tick. The side panel is drawn again for some of them together. */
	private boolean questNews(GameFacts facts)
	{
		questNews |= readQuest(facts);
		if (!questNews || (nextQuest != 0 && ++newsAge < NEWS_TOGETHER))
		{
			return false;
		}
		questNews = false;
		newsAge = 0;
		return true;
	}

	/** One quest a tick is enough to keep the list in the side panel right, and costs next to nothing. */
	private boolean readQuest(GameFacts facts)
	{
		if (tracker.route.quests.isEmpty())
		{
			return false;
		}
		nextQuest = (nextQuest + 1) % tracker.route.quests.size();
		String name = tracker.route.quests.get(nextQuest);
		Guide.Quest q = guide.quest(name);
		if (q == null || q.id == null || facts.state(q.id) == null)
		{
			return false;
		}
		String state;
		switch (facts.state(q.id))
		{
			case FINISHED:
				state = "finished";
				break;
			case IN_PROGRESS:
				state = "started";
				break;
			default:
				state = "not started";
		}
		return !state.equals(questStates.put(name, state));
	}

	/** After a button: save, and show the new line at once. */
	private void changed()
	{
		savePlace();
		sign = StepWatch.Sign.NONE;
		// The plan stands somewhere else now, and the box shows that at once. Quest Helper is asked at the next tick of the game: only
		// those count the waiting. Before signing in the same, so that our own steps do not flash up when the game begins.
		GameFacts facts = client.getGameState() == GameState.LOGGED_IN ? new GameFacts(client, bag) : null;
		conductor.setup(config.guiding().rule, questHelper.there());
		conductor.look(wanted(facts), tracker.part());
		Shown.Lead before = lead;
		lead = lead(facts);
		tell(before, lead);
		refresh(facts == null ? null : facts.here(), true);
	}

	private void savePlace()
	{
		String place = tracker.save();
		if (place.equals(savedPlace) || (!unsaved && configManager.getRSProfileKey() == null))
		{
			return;
		}
		if (unsaved)
		{
			configManager.setConfiguration(PlannerRouteConfig.GROUP, WAITING_PLACE, place);
		}
		else
		{
			configManager.setRSProfileConfiguration(PlannerRouteConfig.GROUP, PLACE, place);
		}
		savedPlace = place;
	}

	private void refresh(Spot here, boolean news)
	{
		Line line = tracker.current();
		boolean in = client.getGameState() == GameState.LOGGED_IN;
		// Something to buy or pick up comes before the step it is for. Not while the route is paused: then nothing of ours shows.
		Goal g = line == null || lead.paused || !in ? Goal.STEP : Goal.of(tracker, new GameFacts(client, bag), goal, onScreen(InterfaceID.Shopmain.ITEMS), bankOnScreen(), bankNear(here), seller(tracker.toGetFirst()), seen(tracker.toGetFirst(), here));
		Shown s = Shown.of(tracker, bag, here, lead, theirStep(line), looking(line));
		if (s != null)
		{
			s.now = s.until != null && !lead.paused ? now(line) : null;
			s.nowDanger = s.until != null && dangerNow(line);
			s.goal = g;
			s.toSwitch = toSwitch();
			s.where = where;
			s.pet = in && follows() ? pet() : null;
			s.close = conductor.toClose();
			Coins.Say coins = config.coins() && in && !lead.paused ? Coins.of(tracker, bag, BankStretch.of(tracker.route, tracker.position(), banks)).say(bag, atBank(line, here)) : null;
			s.coins = coins == null ? null : coins.text;
			s.coinsQuiet = coins != null && coins.quiet;
			s.staff = in && !lead.paused ? Staff.remind(tracker.route, line, () -> new GameFacts(client, bag)) : null;
			// "Goblin mail: 2 of 3", for a step that only gathers; also while Quest Helper leads.
			s.gathered = in && line.kind == Line.Kind.STEP ? Gather.counts(tracker.route, s.until != null ? tracker.route.startOfRun(tracker.position()) : tracker.position(), s.until != null ? tracker.route.endOfRun(tracker.position()) : tracker.position() + 1, new GameFacts(client, bag)) : Collections.<Gather.Count>emptyList();
			// What the coming lines need that is not with the player. A bank visit brings its own list.
			s.atBank = bankOnScreen() || Needs.near(banks, here);
			if (config.bankItems() && in && !lead.paused && line.kind != Line.Kind.BANK)
			{
				s.ahead = Needs.of(tracker, Needs.have(bag), tracker.position(), banks);
			}
			s.stock = in && !lead.paused ? holdings.stock() : null;
			if (s.staff != null && !s.staff.missing && BankLines.listsStaff(s))
			{
				// The list of this bank visit says to take the staff out: once is enough.
				s.staff = null;
			}
		}
		// For a thing that a monster drops: who to kill, and whether one lies on the floor already. Not while Quest Helper marks its own.
		hunt = s == null || !in || lead.helper || lead.paused || g.kind != Goal.Kind.GET ? null : scene.hunt(g.get, new GameFacts(client, bag), hunt);
		if (s != null)
		{
			// The box speaks of it once the thing to get is the line; the marks are there from the moment the monsters are in sight.
			s.hunt = hunt != null && hunt.get == line ? hunt : null;
		}
		boolean different = news || (s == null ? shown != null : !s.same(shown));
		shown = s;
		goal = g;
		this.here = here;
		// None while the player does something else, like all our marks.
		int most = (config.minimap() || config.worldMap()) && !lead.paused ? Math.max(0, Math.min(PlannerRouteConfig.MOST_AHEAD, config.ahead())) : 0;
		int doing = line == null ? 0 : theirLine(line);
		// No signs for what comes after something that is still to get.
		boolean plan = in && line != null && most > 0 && !g.holds;
		// While Quest Helper guides, the steps inside this part of the quest are its own: the signs are for what comes after it.
		boolean after = lead.helper && line != null && !looking(line);
		Line from = !plan ? null : tracker.route.lines.get(after ? tracker.route.endOfRun(tracker.position()) - 1 : doing);
		boolean begins = in && line != null && !lead.paused && (config.minimap() || config.worldMap());
		Ahead steps = plan ? Ahead.of(from, coming(after, doing, most), here, AT_FIGHT) : Ahead.NOTHING;
		ahead = begins ? steps.from(tracker) : steps;
		boolean quiet = false;
		if (in)
		{
			// Never two plugins that mark the same step, and nothing at all while the player does something else.
			boolean hands = lead.helper || lead.paused;
			// What lies in the bank is not marked at its shop or on the ground, and no way leads there: the box says where to take it out.
			boolean waits = g.waits(line);
			if (g.holds && !hands)
			{
				// The thing to get and who sells it, and what else lies here to pick up at this stop. Nothing while it waits in the bank.
				boolean fetch = g.kind == Goal.Kind.GET;
				scene.look(fetch ? g.get : null, fetch ? tracker.toGet() : Collections.emptyList());
				if (fetch && g.get.seller != null)
				{
					scene.sellers(g.get.seller, g.place);
				}
			}
			else
			{
				scene.look(hands || waits ? null : line, hands || line == null ? Collections.emptyList() : tracker.toGet());
			}
			scene.mark(hunt);
			// Where a quest of the plan starts, while the game lists it as not begun: in blue, from the journey to it on. Also beside Quest Helper's own mark.
			Line start = line == null || lead.paused ? null : QuestStart.of(tracker, new GameFacts(client, bag));
			starts.look(start, start != null && lead.helper ? questHelper.outline() : -1, start == line && !hands && !g.holds);
			// Our path is a line in our own colour, and so is Quest Helper's own while the plan is on its quest. Only said to Shortest Path, never saved there.
			shortestPath.look(config.pathLook() ? config.pathColour() : null, lead.helper && !lead.paused && line != null && questHelper.drawsPaths());
			// At the shop or the item there is no more way to show.
			quiet = hands || waits || (g.holds && g.spot == null) || (line != null && line.fight() && (line.spot == null || here == null || line.spot.distance(here) <= AT_FIGHT));
			Line aimed = g.holds ? g.get : line;
			Spot target = line == null ? null : g.holds ? g.spot : tracker.route.spot(line);
			// Quest Helper marks the step, but by itself draws no way to it unless the player switched that on.
			Spot led = lead.helper && line != null && !questHelper.drawsPaths() ? goal(line, here) : null;
			boolean same = quiet && pointedQuiet && led != null && led.same(ledTo);
			if (same)
			{
				// Another of our lines, but the way is still the same: asking again would only start the search over.
				pointedAt = aimed;
			}
			trip.aim(!config.path() || line == null || lead.paused ? null : lead.helper ? goal(line, here) : quiet ? null : target);
			boolean other = trip.turned() | shortestPath.spoiled();
			boolean moved = !quiet && (target == null ? pointedTo != null : !target.same(pointedTo));
			if (other || aimed != pointedAt || quiet != pointedQuiet || moved || (led == null ? ledTo != null : !led.same(ledTo)))
			{
				ledTo = led;
				pointedAt = aimed;
				pointedQuiet = quiet;
				pointedTo = quiet ? null : target;
				saidMarks = "";
				if (line == null || quiet)
				{
					if (wayFinder.clear(other ? null : led) && lead.helper && questHelper.drawsPaths())
					{
						// Our path took the place of Quest Helper's. Asking again brings it back.
						conductor.again();
					}
					if (led != null)
					{
						wayFinder.path(led);
					}
				}
				else
				{
					wayFinder.show(target, aimed.title);
				}
			}
		}
		if (in)
		{
			// After a path on screen was asked for: that would cancel a question that waits.
			// No teleports are saved or spent for what comes after something that is still to get.
			trip.want(here, line == null || g.holds ? Collections.emptyList() : tracker.ahead(doing, LOOK_AHEAD), tracker.route::number);
			drawPath();
			walks.keep(trip.kept());
			walks.stand(trip.end());
			// Some more than are on the map, so that the next page has them already.
			walks.want(!config.path() ? Collections.emptyList() : plan ? Ahead.of(from, coming(after, doing, most + SPARE), here, AT_FIGHT).from(tracker).legs : ahead.legs, here, config.worldMap());
			tellMarks();
			lookAhead(line, g, here);
		}
		if (different)
		{
			show();
		}
	}

	private boolean onScreen(int widget)
	{
		Widget w = client.getWidget(widget);
		return w != null && !w.isHidden();
	}

	/** Where the nearest bank is, for something to take out of it; null when none is near. Then the box says it, without a path. */
	private Spot bankNear(Spot from)
	{
		Banks.Bank b = banks.nearest(from);
		return b == null ? null : b.at;
	}

	/** The coins for the marks in the bank: the same count as the sentence in the box. */
	private final BankList.Source coinsToTake = (t, stretch) -> config.coins() ? Coins.of(t, bag, stretch).takes() : Collections.emptyList();

	/** The items for the marks in the bank: the same list as the sentences in the box and as a bank visit shows. */
	private final BankList.Source itemsToTake = (t, stretch) -> config.bankItems() ? Needs.of(t, Needs.have(bag), t.position(), banks).takes() : Collections.emptyList();

	/** Standing at a bank, or on the way to a stop where the route banks: the moment to say that the coins are ready. */
	private boolean atBank(Line line, Spot here)
	{
		return bankOnScreen() || (here != null && banks.near(here, BankStretch.NEAR)) || tracker.route.stop(line).bank;
	}

	/**
	 * For something to make or gather that the route gives no place: where the nearest furnace, wheel, person or tree of its kind is in what
	 * the game shows, or null. Kept while the player stays near it, so that the way does not jump between two of them.
	 */
	private Spot seen(Line get, Spot here)
	{
		if (get == null || get.spot != null || get.seller == null || here == null)
		{
			seenFor = null;
			seenAt = null;
			return null;
		}
		if (get != seenFor || seenAt == null || seenAt.plane != here.plane || seenAt.distance(here) > Scene.IN_SIGHT)
		{
			seenFor = get;
			seenAt = scene.nearest(get.seller, here);
		}
		return seenAt;
	}

	/** The menu option that opens the shop of this purchase, or null. */
	private static String seller(Line get)
	{
		return get == null || get.seller == null ? null : get.seller.option;
	}

	/**
	 * The marks in the world for what comes after the present target: thin and light grey, and in the present colour the door, ladder
	 * or the one to travel with that is next on the way (Coming, Marks). They stay while something is still to buy or pick up: an outline
	 * is not a way, and no path, arrow or sign is drawn to any of it. Who to travel with comes from the way that Shortest Path tells;
	 * until it has told, without it, or with its path switched off, from the route's own words for the journey (Rides).
	 */
	private void lookAhead(Line line, Goal g, Spot here)
	{
		if (line == null || lead.paused)
		{
			marks.clear();
			return;
		}
		Coming.Ask ask = new Coming.Ask();
		ask.guided = questHelper.there() && config.guiding() != PlannerRouteConfig.Guiding.OWN;
		ask.helper = lead.helper;
		String theirs = theirWords();
		ask.theirs = theirs == null ? null : StepWatch.key(theirs);
		ask.steps = config.coming() ? Math.max(0, Math.min(Coming.MOST_STEPS, config.comingSteps())) : 0;
		ask.get = g.holds ? g.get : null;
		ask.rides = rides;
		ask.own = !trip.told();
		boolean ways = config.path();
		Coming.Plan plan = Coming.of(tracker, new GameFacts(client, bag), ask, trip.passages(), l -> ways ? walks.passages(l) : null);
		if (ways)
		{
			walks.also(plan.legs, here);
		}
		marks.look(plan, here, config.comingReach());
	}

	/** The lines for the signs on the maps. after: only the plan, from the end of this part of the quest on. */
	private List<Line> coming(boolean after, int doing, int n)
	{
		return after ? tracker.aheadParts(n) : tracker.ahead(doing, n);
	}

	/** Once it is known which teleports to leave out, so that the path is drawn once and does not jump. */
	private void drawPath()
	{
		if (trip.ready())
		{
			wayFinder.draw(trip.saved().keySet());
			shortestPath.go();
		}
	}

	/**
	 * The step of ours that Quest Helper shows while it leads. Null when we do not know, and when it is not in the part of the route on screen:
	 * a player who looks ahead has not done the steps before it, and Quest Helper is still at one of those.
	 */
	private Guide.Step theirStep(Line line)
	{
		int i = theirPlace(line);
		return i < 0 ? null : tracker.route.lines.get(i).step;
	}

	/** The step inside this part of the quest that the player is at now: Quest Helper's own words when it says them, else ours when we know which it is. */
	private String now(Line line)
	{
		String words = theirWords();
		if (words != null && !words.trim().isEmpty())
		{
			return words.replaceAll("<[^>]*>", "").replaceAll("\\s+", " ").trim();
		}
		return workedExact == tracker.position() && line != null && line.step != null ? line.step.text : null;
	}

	/**
	 * Whether the step to do now is dangerous while Quest Helper leads: the one the plan stands at, which leaves a fight only when that is
	 * certain, or the one that Quest Helper shows already. Where that is no single step of ours, Quest Helper's own mark for a fight counts.
	 */
	private boolean dangerNow(Line line)
	{
		int i = theirPlace(line);
		String words = theirWords();
		return Next.dangerous(line) || (i >= 0 ? Next.dangerous(tracker.route.lines.get(i)) : words != null && line.quest != null && line.quest.fight(StepWatch.key(words)));
	}

	/** Where the next steps are counted from: the line that Quest Helper is at, or else the one in the box. */
	private int theirLine(Line line)
	{
		int i = theirPlace(line);
		return i < 0 ? tracker.position() : i;
	}

	private int theirPlace(Line line)
	{
		return looking(line) ? -1 : theirRealPlace(line);
	}

	/** Whether the player turned to another step of this part of the quest than the one Quest Helper is at. */
	private boolean looking(Line line)
	{
		return lead.helper && line != null && tracker.inside() && theirRealPlace(line) != tracker.position();
	}

	private int theirRealPlace(Line line)
	{
		String words = theirWords();
		int[] ours = words == null || line == null || line.quest == null ? null : line.quest.seen.get(StepWatch.key(words));
		Guide.Step step = ours == null || ours.length < 3 || ours[0] != ours[1] ? null : line.quest.step(ours[0]);
		for (int i = tracker.position(); step != null && i < tracker.route.endOfRun(tracker.position()); i++)
		{
			if (tracker.route.lines.get(i).step == step)
			{
				return i;
			}
		}
		return -1;
	}

	/**
	 * The place of the step that Quest Helper shows, if we know for certain which of ours that is. Else the place where this part of the
	 * quest goes on, and null once the player is there: we lead to the quest, and Quest Helper leads inside it. Null close to a fight.
	 */
	private Spot goal(Line line, Spot here)
	{
		Guide.Step step = theirStep(line);
		if (step == null ? line.home : step.home)
		{
			// In the player's own house: nobody but the player knows where that is.
			return null;
		}
		boolean known = step != null && step.spot() != null;
		// On the journey to a quest that Quest Helper shows already: to where the quest goes on, also past a further journey.
		Line end = line.kind == Line.Kind.TRAVEL ? tracker.target() : null;
		Spot to = known ? step.spot() : end != null && end.spot != null ? end.spot : tracker.route.spot(line);
		boolean fight = known ? step.fight : line.fight();
		if (!known && line.kind == Line.Kind.STEP && !looking(line))
		{
			// Our own count of the steps inside a quest is not what leads there. We lead to where this part goes on, and no further once the
			// player is there or the quest has moved on: from then on the way is Quest Helper's, for the rest of this part.
			Line part = tracker.route.lines.get(tracker.route.startOfRun(tracker.position()));
			if (part != entered)
			{
				entered = part;
				enteredAt = tracker.position();
			}
			if ((to != null && here != null && to.distance(here) <= AT_QUEST) || tracker.position() != enteredAt)
			{
				reached = part;
			}
			if (reached == part)
			{
				return null;
			}
		}
		return to == null || (fight && (here == null || to.distance(here) <= AT_FIGHT)) ? null : to;
	}

	/** For the log: what is marked, once for each kind of thing on a line. People and objects come and go as you walk. */
	private void tellMarks()
	{
		String marks = scene.marks();
		if (!marks.isEmpty() && !saidMarks.contains(marks))
		{
			saidMarks += marks + ";";
			log.debug("Marked in the game: {}", marks);
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (PlannerRouteConfig.GROUP.equals(e.getGroup()) && !ROUTE.equals(e.getKey()) && !PLACE.equals(e.getKey()) && !BANK.equals(e.getKey()) && !WAITING_ROUTE.equals(e.getKey()) && !WAITING_PLACE.equals(e.getKey()))
		{
			pointAgain();
		}
	}

	/** Shortest Path may just have been switched on or off. */
	@Subscribe
	public void onPluginChanged(PluginChanged e)
	{
		if (e.getPlugin() != this)
		{
			pointAgain();
		}
	}

	private void pointAgain()
	{
		clientThread.invoke(() ->
		{
			if (running && tracker != null)
			{
				pointedAt = null;
				wayFinder.clear();
			}
		});
	}

	private void say(String message)
	{
		PlannerRoutePanel p = panel;
		SwingUtilities.invokeLater(() -> p.say(message));
	}

	private void show()
	{
		PlannerRoutePanel p = panel;
		View v = tracker == null ? null : new View(tracker, shown, questStates, bankAt != null);
		if (v != null)
		{
			v.sync = progressNote != null ? progressNote : tracker.sync();
		}
		SwingUtilities.invokeLater(() -> p.show(v));
	}

	/** The route mark for the side bar: icon.png beside this class, drawn for 16 pixels. Without the file, nearly the same mark drawn here. */
	private static BufferedImage icon()
	{
		try (java.io.InputStream in = PlannerRoutePlugin.class.getResourceAsStream("icon.png"))
		{
			if (in != null)
			{
				BufferedImage file;
				synchronized (javax.imageio.ImageIO.class)
				{
					file = javax.imageio.ImageIO.read(in);
				}
				if (file != null)
				{
					return file;
				}
			}
		}
		catch (java.io.IOException | RuntimeException e)
		{
			// the drawn one below
		}
		BufferedImage i = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = i.createGraphics();
		g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(0x22d3ee));
		g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawPolyline(new int[]{3, 6, 11, 13}, new int[]{13, 8, 9, 3}, 4);
		g.fillOval(0, 10, 6, 6);
		g.setColor(new Color(0x0f172a));
		g.fillOval(2, 12, 2, 2);
		g.setColor(new Color(0xff4fa3));
		g.fillOval(10, 0, 6, 6);
		g.setColor(Color.WHITE);
		g.fillOval(12, 2, 2, 2);
		g.dispose();
		return i;
	}
}
