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
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.MenuOptionClicked;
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
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.HotkeyListener;

/**
 * Follows a route of the OSRS quest planner. It only shows information: it clicks nothing, types nothing, adds no menu entries and changes
 * nothing in the game's own windows. In fights it marks nothing.
 */
@Slf4j
@PluginDescriptor(name = Connection.US, description = "Efficient pathing tool for multi questing", tags = {"quest", "multi-quest", "route", "guide", "planner", "path", "ironman", "main"})
public class PlannerRoutePlugin extends Plugin
{
	static final String ROUTE = "route";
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

	private final HotkeyListener nextKey = new HotkeyListener(() -> config.nextKey())
	{
		@Override
		public void hotkeyPressed()
		{
			next();
		}
	};

	private volatile Guide guide;
	private volatile boolean running;
	private volatile Shown shown;
	private volatile Ahead ahead = Ahead.NOTHING;
	private volatile Goal goal = Goal.STEP;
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
	/** Whether the saved bank of this account was looked up. */
	private boolean bankLooked;
	/** Game ticks since the login. */
	private int ticksIn;
	private final Bag bag = new Bag();
	private final Conductor conductor = new Conductor();
	private final StepWatch watch = new StepWatch();
	private StepWatch.Sign sign = StepWatch.Sign.NONE;
	private final Doing doing = new Doing();
	/** The line that is watched, and what Quest Helper showed when it came up. */
	private Line watched;
	private String wordsBefore;
	private int putAway;
	private Map<Integer, Integer> namedItems;
	private Map<String, Integer> itemsByName = Collections.emptyMap();
	private final Map<Integer, String> itemNames = new HashMap<>();
	private Shown.Lead lead = Shown.Lead.OURS;
	private Line pointedAt;
	private boolean pointedQuiet;
	/** Where the mark on the map and the path were last sent. */
	private Spot pointedTo;
	/** For the log only: what was said last, so that nothing is said twice. */
	private String saidMarks = "";
	private String saidStep;
	private final Map<String, String> questStates = new HashMap<>();
	private int nextQuest;

	private NavigationButton button;
	private PlannerRoutePanel panel;

	/** Kept to this plugin: without this RuneLite's own injector would hold on to them after the plugin is gone. */
	@Override
	public void configure(Binder binder)
	{
		binder.bind(QuestHelperConnection.class);
		binder.bind(ShortestPathConnection.class);
		binder.bind(Scene.class);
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
		panel = new PlannerRoutePanel(new Actions());
		button = NavigationButton.builder().tooltip("Multi questing").icon(icon()).priority(9).panel(panel).build();
		toolbar.addNavigation(button);
		overlays.add(stepOverlay);
		overlays.add(sceneOverlay);
		overlays.add(minimapOverlay);
		overlays.add(worldMapSteps);
		overlays.add(answersOverlay);
		overlays.add(itemsOverlay);
		bankMarks.start(bag);
		bankList.add(coinsToTake);
		overlays.add(shopOverlay);
		overlays.add(shopOverlay.note);
		keys.registerKeyListener(nextKey);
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
		});
		log.info("Multi questing is on");
	}

	@Override
	protected void shutDown()
	{
		running = false;
		overlays.remove(stepOverlay);
		overlays.remove(sceneOverlay);
		overlays.remove(minimapOverlay);
		overlays.remove(worldMapSteps);
		overlays.remove(answersOverlay);
		overlays.remove(itemsOverlay);
		bankMarks.stop();
		bankList.remove(coinsToTake);
		overlays.remove(shopOverlay);
		overlays.remove(shopOverlay.note);
		toolbar.removeNavigation(button);
		keys.unregisterKeyListener(nextKey);
		mouse.unregisterMouseListener(stepOverlay.mouse);
		mouse.unregisterMouseListener(worldMapSteps.mouse);
		clientThread.invoke(() ->
		{
			saveBank();
			forget();
			scene.forgetGround();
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
			log.debug("Quest steps read: {} quests, version {}", guide.quests().size(), guide.stamp);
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

	/** The arrows in the box: look at the next or previous step. Nothing is ticked. */
	void page(boolean forward)
	{
		change(t -> t.page(forward), forward ? "one page on" : "one page back");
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

	/** The place that is marked in the world and on the minimap now, or null. */
	Spot marked()
	{
		Goal g = goal;
		Shown s = shown;
		return g.holds ? g.place : s == null ? null : s.line.spot;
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

		void goOn()
		{
			change(t -> conductor.resume(), "Go on");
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
			if (conductor.paused())
			{
				conductor.resume();
			}
			if (lead.helper && !looking(t.current()))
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
		routeText = text;
		questStates.clear();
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
			routeText = text;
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

	/** Tell Quest Helper which quest is next, if the player lets us. */
	private Shown.Lead conduct(GameFacts facts)
	{
		Shown.Lead before = lead;
		conductor.setup(config.guiding().rule, questHelper.there());
		for (Optional<String> said = questHelper.next(); said != null; said = questHelper.next())
		{
			log.debug("Quest Helper shows {}", said.map(q -> "the quest " + q).orElse("no quest"));
			conductor.answered(said.orElse(null), isFinished(conductor.selected(), facts));
		}
		String ask = conductor.tick(tracker.helpers(), part());
		if (ask != null)
		{
			log.debug("Asked Quest Helper to show {}", ask);
			questHelper.show(ask);
		}
		Shown.Lead now = lead(facts);
		tell(before, now);
		return now;
	}

	/** Stands for the part of a quest on screen: the line where it begins. Null when the goal is something else, such as a journey. */
	private Line part()
	{
		Line line = tracker.goal();
		return line == null || line.kind != Line.Kind.STEP ? null : tracker.route.lines.get(tracker.route.startOfRun(tracker.position()));
	}

	/** Who guides, as the conductor stands now. facts: null where the game cannot be asked, such as before signing in. */
	private Shown.Lead lead(GameFacts facts)
	{
		return lead(conductor, tracker.goal(), facts != null && (sign == StepWatch.Sign.PROBABLY || tracker.runProbablyOver(facts)));
	}

	/** line: the goal of the plan right now. probablyOver: a sign that this part of the quest is behind the player. */
	static Shown.Lead lead(Conductor conductor, Line line, boolean probablyOver)
	{
		// A line with our own text only, such as a task of a diary: Quest Helper has the diary, but picks the order of its tasks by itself
		// and may show another one. So the task that the route wants here stays ours, with our own words, mark and path.
		boolean own = line != null && line.kind == Line.Kind.STEP && line.step == null;
		// Our own steps as the fallback: only worth a word at a step of a quest.
		return new Shown.Lead(conductor.guides() && !own, conductor.quest(), conductor.shows(), own ? null : conductor.toOpen(), conductor.paused(), conductor.chosen(),
			probablyOver, line != null && line.step != null ? conductor.fallback() : null);
	}

	/** For the log: who leads now, and whether this part seems to be over. */
	private void tell(Shown.Lead before, Shown.Lead now)
	{
		if (now.paused && !before.paused)
		{
			log.debug("The route waits: the player chose {} in Quest Helper", now.chosen);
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
		String words = lead.helper ? questHelper.step() : null;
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
		}
		else if (id == InventoryID.WORN)
		{
			bag.worn(count(c, false));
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
		tellBank();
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
		AccountExport.Copy c = export.make(guide, bag.bank(), bankAt, i -> count(i, true), Instant.now().truncatedTo(ChronoUnit.SECONDS));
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
		String why = "the game shows that it is done";
		GameFacts facts = new GameFacts(client, bag);
		String theirWords = lead.helper ? questHelper.step() : null;
		StepWatch.Place theirs = watch.place(tracker.route, tracker.position(), theirWords);
		String saw = lead.paused ? null : watch(facts, theirWords);
		tracker.guided(questHelper.there() && config.guiding() != PlannerRouteConfig.Guiding.OWN);
		boolean handed = tracker.leftToQuestHelper();
		boolean moved = config.advance() && tracker.advance(facts, theirs.line, saw != null);
		if (moved && handed)
		{
			why = "Quest Helper gets this in the quest";
		}
		else if (moved && !tracker.proven(tracker.route.lines.get(before), facts))
		{
			why = theirs.line > before ? "Quest Helper is at a later step" : saw != null ? saw : why;
		}
		if (!moved && config.advance() && theirs.exact && tracker.putBack(theirs.line, facts))
		{
			moved = true;
			why = "Quest Helper is still at this step";
		}
		if (!moved)
		{
			sign = watch.tick(tracker.route, tracker.position(), lead.helper ? questHelper.step() : null);
			moved = config.advance() && sign == StepWatch.Sign.SURE && tracker.passRun();
			why = "Quest Helper went on to a later step";
		}
		if (moved || sign == StepWatch.Sign.SURE)
		{
			// Sure, but the player does not want it to move on by itself, or looks back at something.
			sign = moved ? StepWatch.Sign.NONE : StepWatch.Sign.PROBABLY;
		}
		tracker.look(facts);
		boolean news = questNews(facts);
		if (moved)
		{
			moved(before, why);
			savePlace();
		}
		lead = conduct(facts);
		tellStep();
		refresh(facts.here(), moved || news);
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
		conductor.look(tracker.helpers(), part());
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
		// Something to buy or pick up comes before the step it is for. Not while the route waits: then nothing of ours shows.
		Goal g = line == null || lead.paused || !in ? Goal.STEP : Goal.of(tracker, new GameFacts(client, bag), goal, onScreen(InterfaceID.Shopmain.ITEMS), bankOnScreen(), bankNear(here), seller(tracker.toGetFirst()));
		Shown s = Shown.of(tracker, bag, here, lead, theirStep(line), looking(line));
		if (s != null)
		{
			s.goal = g;
			Coins.Say coins = config.coins() && in && !lead.paused ? Coins.of(tracker, bag, BankStretch.of(tracker.route, tracker.position(), banks)).say(bag, atBank(line, here)) : null;
			s.coins = coins == null ? null : coins.text;
			s.coinsQuiet = coins != null && coins.quiet;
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
				scene.look(hands ? null : line, hands || line == null ? Collections.emptyList() : tracker.toGet());
			}
			// At the shop or the item there is no more way to show.
			quiet = hands || (g.holds && g.spot == null) || (line != null && line.fight() && (line.spot == null || here == null || line.spot.distance(here) <= AT_FIGHT));
			Line aimed = g.holds ? g.get : line;
			Spot target = line == null ? null : g.holds ? g.spot : line.spot != null ? line.spot : tracker.route.stop(line).spot();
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

	/** Standing at a bank, or on the way to a stop where the route banks: the moment to say that the coins are ready. */
	private boolean atBank(Line line, Spot here)
	{
		return bankOnScreen() || (here != null && banks.near(here, BankStretch.NEAR)) || tracker.route.stop(line).bank;
	}

	/** The menu option that opens the shop of this purchase, or null. */
	private static String seller(Line get)
	{
		return get == null || get.seller == null ? null : get.seller.option;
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
		String words = lead.helper ? questHelper.step() : null;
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
		boolean known = step != null && step.spot() != null;
		Spot to = known ? step.spot() : line.spot != null ? line.spot : tracker.route.stop(line).spot();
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
