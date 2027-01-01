package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.text;
import static com.osrsquestplanner.TestData.visit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.AdditionalMatchers.not;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Guice;
import com.google.inject.Injector;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.EnumID;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.Quest;
import net.runelite.api.WorldType;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.slf4j.LoggerFactory;

/** The whole plugin with a stand-in for the game: RuneLite is not started. */
public class PluginTest
{
	private static final int RUNE_MYSTERIES = 63;

	private final Client client = mock(Client.class);
	private final EventBus bus = new EventBus();
	private final PluginManager plugins = mock(PluginManager.class);
	private final ConfigManager settings = mock(ConfigManager.class);
	private final PlannerRouteConfig config = mock(PlannerRouteConfig.class, CALLS_REAL_METHODS);
	private final ItemManager items = mock(ItemManager.class);
	private final ClientToolbar toolbar = mock(ClientToolbar.class);
	private final MouseManager mouse = mock(MouseManager.class);
	private final Map<String, String> saved = new HashMap<>();
	private final Map<String, String> general = new HashMap<>();
	private final ListAppender<ILoggingEvent> log = new ListAppender<>();
	private final Map<Integer, Integer> numbers = new HashMap<>();
	private final List<PluginMessage> sent = new ArrayList<>();
	private final int[] questState = {1};
	private String account = "one";
	private Injector injector;
	private PlannerRoutePlugin plugin;

	@Subscribe
	public void onPluginMessage(PluginMessage m)
	{
		sent.add(m);
	}

	@Before
	public void start() throws Exception
	{
		ClientThread clientThread = mock(ClientThread.class);
		doAnswer(i ->
		{
			((Runnable) i.getArgument(0)).run();
			return null;
		}).when(clientThread).invoke(any(Runnable.class));
		ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
		doAnswer(i ->
		{
			((Runnable) i.getArgument(0)).run();
			return null;
		}).when(executor).execute(any());
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getVarpValue(anyInt())).thenAnswer(i -> numbers.getOrDefault((int) i.getArgument(0), 0));
		when(client.getIntStack()).thenReturn(questState);
		when(client.getRealSkillLevel(any())).thenReturn(1);
		when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS));
		when(settings.getConfig(PlannerRouteConfig.class)).thenReturn(config);
		when(settings.getRSProfileKey()).thenAnswer(i -> account);
		when(settings.getRSProfileConfiguration(anyString(), anyString())).thenAnswer(i -> saved.get(account + "." + i.getArgument(1)));
		doAnswer(i -> saved.put(account + "." + i.getArgument(1), i.getArgument(2))).when(settings).setRSProfileConfiguration(anyString(), anyString(), any());
		doAnswer(i -> saved.remove(account + "." + i.getArgument(1))).when(settings).unsetRSProfileConfiguration(anyString(), anyString());
		when(settings.getConfiguration(anyString(), anyString())).thenAnswer(i -> general.get((String) i.getArgument(1)));
		doAnswer(i -> general.put(i.getArgument(1), i.getArgument(2))).when(settings).setConfiguration(anyString(), anyString(), anyString());
		doAnswer(i -> general.remove((String) i.getArgument(1))).when(settings).unsetConfiguration(anyString(), anyString());
		log.start();
		((Logger) LoggerFactory.getLogger("com.osrsquestplanner")).setLevel(Level.DEBUG);
		((Logger) LoggerFactory.getLogger("com.osrsquestplanner")).addAppender(log);
		bus.register(this);

		plugin = new PlannerRoutePlugin();
		injector = Guice.createInjector(b ->
		{
			b.bind(PlannerRoutePlugin.class).toInstance(plugin);
			b.install(plugin);
			b.bind(Client.class).toInstance(client);
			b.bind(ClientThread.class).toInstance(clientThread);
			b.bind(ConfigManager.class).toInstance(settings);
			b.bind(Gson.class).toInstance(new Gson());
			b.bind(ClientToolbar.class).toInstance(toolbar);
			b.bind(OverlayManager.class).toInstance(mock(OverlayManager.class));
			b.bind(ItemManager.class).toInstance(items);
			b.bind(ScheduledExecutorService.class).toInstance(executor);
			b.bind(EventBus.class).toInstance(bus);
			b.bind(PluginManager.class).toInstance(plugins);
			b.bind(KeyManager.class).toInstance(mock(KeyManager.class));
			b.bind(MouseManager.class).toInstance(mouse);
			b.bind(WorldMapPointManager.class).toInstance(mock(WorldMapPointManager.class));
		});
		SwingUtilities.invokeAndWait(net.runelite.client.ui.laf.RuneLiteLAF::setup);
		SwingUtilities.invokeAndWait(plugin::startUp);
		bus.register(plugin);
	}

	@After
	public void onlyOurOwnSettings()
	{
		((Logger) LoggerFactory.getLogger("com.osrsquestplanner")).detachAppender(log);
		verify(settings, never()).setConfiguration(not(eq(PlannerRouteConfig.GROUP)), anyString(), anyString());
		verify(settings, never()).unsetConfiguration(not(eq(PlannerRouteConfig.GROUP)), anyString());
		verify(settings, never()).setRSProfileConfiguration(not(eq(PlannerRouteConfig.GROUP)), anyString(), any());
	}

	private List<String> logged()
	{
		return log.list.stream().map(ILoggingEvent::getFormattedMessage).collect(Collectors.toList());
	}

	private void assertLogged(String part)
	{
		assertTrue("not in the log: " + part + "\n" + String.join("\n", logged()), logged().stream().anyMatch(m -> m.contains(part)));
	}

	private void install(String... names)
	{
		List<Plugin> list = Arrays.stream(names).map(n ->
		{
			Plugin p = mock(Plugin.class);
			when(p.getName()).thenReturn(n);
			return p;
		}).collect(Collectors.toList());
		when(plugins.getPlugins()).thenReturn(list);
		when(plugins.isPluginActive(any())).thenReturn(true);
	}

	private void load(String[]... visits) throws Exception
	{
		SwingUtilities.invokeAndWait(() -> plugin.loadText(text(visits)));
	}

	private void ticks(int n)
	{
		for (int i = 0; i < n; i++)
		{
			bus.post(new GameTick());
		}
	}

	private List<String> sent(String namespace, String name)
	{
		return sent.stream().filter(m -> m.getNamespace().equals(namespace) && m.getName().equals(name) && !settingsOnly(m)).map(m -> String.valueOf(m.getData().get("quest"))).collect(Collectors.toList());
	}

	/** Such a message changes no path. */
	private static boolean settingsOnly(PluginMessage m)
	{
		return m.getName().equals("path") && m.getData().containsKey("config") && !m.getData().containsKey("target");
	}

	private void questHelperSays(String quest)
	{
		Map<String, Object> data = new HashMap<>();
		if (quest != null)
		{
			data.put("quest", quest);
		}
		bus.post(new PluginMessage("questhelper", "selected", data));
	}

	private PlannerRoutePanel panel()
	{
		org.mockito.ArgumentCaptor<NavigationButton> b = org.mockito.ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(b.capture());
		return (PlannerRoutePanel) b.getValue().getPanel();
	}

	@Test
	public void worksWithoutAnyOtherPlugin() throws Exception
	{
		load(visit("Rune Mysteries", "1-4"));
		ticks(20);
		assertTrue("sent something: " + sent, sent.isEmpty());
		assertFalse(plugin.shown().lead.helper);
		assertNull(plugin.shown().lead.open);
		assertEquals("our own steps, and why", Conductor.NOT_THERE, plugin.shown().lead.fallback);
		numbers.put(RUNE_MYSTERIES, 1);
		ticks(2);
		assertEquals(2, plugin.tracker().current().step.n);
	}

	@Test
	public void leadsQuestHelper() throws Exception
	{
		install("Quest Helper");
		load(visit("Rune Mysteries", "1"), visit("Cook's Assistant", "1"));
		ticks(Conductor.SETTLE + 1);
		assertEquals(Arrays.asList("Rune Mysteries"), sent("questhelper", "start"));
		assertEquals("Multi questing", sent.get(0).getData().get("source"));
		questHelperSays("Rune Mysteries");
		ticks(1);
		assertTrue(plugin.shown().lead.helper);
		assertFalse(plugin.shown().ours());
		numbers.put(RUNE_MYSTERIES, 1);
		ticks(3);
		assertEquals(Arrays.asList("Rune Mysteries", "Cook's Assistant"), sent("questhelper", "start"));
		// The player picks another quest there: it stays, nothing is asked, and the route does not wait for it.
		questHelperSays("Dragon Slayer I");
		ticks(3);
		assertEquals("Dragon Slayer I", plugin.shown().lead.chosen);
		assertFalse(plugin.shown().lead.paused);
		assertEquals(2, sent("questhelper", "start").size());
	}

	/**
	 * The Quest Helper of the Plugin Hub does not listen to other plugins. It guides the quest all the same: we mark nothing in it, say which
	 * quest to open there and how far to go, and move on by the quest's own number.
	 */
	@Test
	public void questHelperGuidesAlsoWhenItDoesNotListen() throws Exception
	{
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1"));
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		Shown s = plugin.shown();
		assertTrue(s.lead.helper);
		assertFalse("no marks of ours inside the quest", s.ours());
		assertEquals("in the first moments: open it there by hand", "Rune Mysteries", s.lead.open);
		assertEquals("Rune Mysteries", s.lead.quest);
		assertEquals("how far to go in this quest", plugin.tracker().route.lines.get(3).text, s.until);
		assertNull(s.lead.fallback);
		assertEquals("asked, and twice more in case a request was lost", 3, sent("questhelper", "start").size());
		assertTrue("the signs are for what comes after it", plugin.ahead().signs.stream().noneMatch(x -> x.steps.values().stream().anyMatch(l -> l.title.equals("Rune Mysteries"))));
		numbers.put(RUNE_MYSTERIES, 1);
		ticks(2);
		assertEquals("the quest's number still moves the route on", 2, plugin.tracker().current().step.n);
		plugin.new Actions().done();
		assertEquals("Next finishes this part of the quest", "Cook's Assistant", plugin.tracker().current().title);
		ticks(1);
		assertEquals("asked for the next quest, in case it listens by now", 1, sent("questhelper", "start").stream().filter(q -> q.equals("Cook's Assistant")).count());
		assertEquals("Cook's Assistant", plugin.shown().lead.open);
		// We cannot look into Quest Helper: the line stays until the player says with the Switch button that the quest is open there.
		ticks(50);
		assertEquals("Cook's Assistant", plugin.shown().lead.open);
		plugin.clipboard = x -> true;
		plugin.switchQuest();
		assertNull(plugin.shown().lead.open);
		assertEquals("Cook's Assistant", plugin.shown().lead.quest);
		assertTrue(plugin.shown().lead.helper);
		assertNotNull("still the plan, never our own step", plugin.shown().until);
		ticks(4 * Conductor.SLOW);
		assertTrue(plugin.shown().lead.helper);
		assertNotNull(plugin.shown().until);
	}

	/**
	 * Between two steps of a quest Quest Helper closes, says that it shows nothing, opens again, and the game loads a new area so that a
	 * request is lost. The box stays as it is through all of it: no step of ours, no waiting, no other words.
	 */
	@Test
	public void nothingComesUpBetweenTwoStepsOfAQuest() throws Exception
	{
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1"));
		ticks(Conductor.SETTLE + 1);
		questHelperSays("Rune Mysteries");
		ticks(2);
		Shown first = plugin.shown();
		assertTrue(first.lead.helper && first.lead.told);
		assertNotNull(first.until);
		List<String> boxes = new ArrayList<>();
		boxes.add(words());
		for (int round = 0; round < 3; round++)
		{
			questHelperSays(null);
			for (int i = 0; i < 3 * Conductor.SLOW; i++)
			{
				ticks(1);
				if (i == 2 && round == 1)
				{
					numbers.put(RUNE_MYSTERIES, 1); // the quest goes on meanwhile: our own count of its steps moves
				}
				if (i == 40 && round != 2)
				{
					questHelperSays("Rune Mysteries");
				}
				Shown s = plugin.shown();
				assertTrue(s.lead.helper);
				assertFalse(s.lead.paused);
				assertFalse("no marks of ours", s.ours());
				assertNull(s.lead.fallback);
				assertNull(s.lead.open);
				assertEquals(first.until, s.until);
				assertEquals(first.number, s.number);
				boxes.add(words());
			}
		}
		assertEquals("the box never changed, but for the word on the one button", 1, boxes.stream().map(b -> b.replace(StepOverlay.SWITCH, StepOverlay.STUCK)).distinct().count());
		assertTrue("asked again, quietly", sent("questhelper", "start").stream().filter(q -> q.equals("Rune Mysteries")).count() > 3);
		assertEquals(2, plugin.tracker().current().step.n);
	}

	/**
	 * PartsTest plays whole routes without the plugin's windows and reads the box as text (TestData.box). Here the real box is drawn for
	 * the same states, and has to say the same.
	 */
	@Test
	public void theBoxSaysWhatTheSimulationReads() throws Exception
	{
		load(visit("Dragon Slayer I", "6-28"), visit("Rune Mysteries", "1-2"), visit("Cook's Assistant", "1-5"));
		ticks(2);
		sameWords("our own steps");
		plugin.page(true);
		ticks(1);
		sameWords("our own steps, another step");
		plugin.page(false);
		install("Quest Helper");
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		assertEquals("Dragon Slayer I", plugin.shown().lead.open);
		sameWords("asked to open the quest by hand");
		plugin.clipboard = x -> true;
		plugin.switchQuest();
		assertEquals(Shown.COPIED, plugin.shown().toSwitch.said);
		sameWords("Switch pressed, the name is copied");
		ticks(PlannerRoutePlugin.SAID_TICKS + 1);
		assertNull(plugin.shown().toSwitch.said);
		sameWords("the calm line");
		questHelperSays("Dragon Slayer I");
		ticks(1);
		sameWords("Quest Helper told us");
		questHelperSays("Cook's Assistant");
		ticks(1);
		assertEquals("Cook's Assistant", plugin.shown().lead.chosen);
		sameWords("the player looks at another quest");
		plugin.new Actions().pause();
		assertTrue(plugin.shown().lead.paused);
		sameWords("the route is paused");
		plugin.new Actions().pause();
		assertFalse(plugin.shown().lead.paused);
		sameWords("and goes on");
	}

	private void sameWords(String when) throws Exception
	{
		String drawn = words().replaceAll("\\s+", "");
		String[] lines = TestData.box(plugin.shown(), false).split("\n");
		assertTrue(when + ": " + lines.length + " lines", lines.length > 4);
		int at = 0;
		for (int i = 0; i < lines.length; i++)
		{
			// The top line is cut to fit, so only its start counts.
			String line = (i == 0 ? lines[i].substring(0, Math.min(6, lines[i].length())) : lines[i]).replaceAll("\\s+", "");
			int found = drawn.indexOf(line, at);
			assertTrue(when + ": the box does not say \"" + lines[i] + "\" after the lines before it. It says: " + words(), found >= 0);
			at = found + line.length();
		}
		assertTrue(when + ": the box says more than the simulation reads: " + words() + "\n" + String.join(" | ", lines), drawn.length() - String.join("", lines).replaceAll("\\s+", "").length() < 40);
	}

	/** Everything that the box says, in one line. */
	private String words() throws Exception
	{
		BufferedImage image = new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB);
		Graphics2D real = image.createGraphics();
		real.setFont(net.runelite.client.ui.FontManager.getRunescapeFont());
		List<String> drawn = new ArrayList<>();
		Graphics2D g = mock(Graphics2D.class, org.mockito.Mockito.withSettings().stubOnly().defaultAnswer(i ->
		{
			if (i.getMethod().getName().equals("drawString") && i.getArgument(0) instanceof String && (drawn.isEmpty() || !drawn.get(drawn.size() - 1).equals(i.getArgument(0))))
			{
				drawn.add(i.getArgument(0));
			}
			return i.getMethod().invoke(real, i.getArguments());
		}));
		plugin.box().render(g);
		return String.join(" ", drawn);
	}

	/** Our own steps are the fallback, and what a player without Quest Helper chooses. Then nothing is asked of it. */
	@Test
	public void ourOwnStepsWhenThePlayerWantsThem() throws Exception
	{
		when(config.guiding()).thenReturn(PlannerRouteConfig.Guiding.OWN);
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-4"));
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		assertTrue(plugin.shown().ours());
		assertNull(plugin.shown().until);
		assertNull("their own choice needs no word", plugin.shown().lead.fallback);
		assertTrue(sent("questhelper", "start").isEmpty());
	}

	@Test
	public void asksShortestPathAndClearsIt() throws Exception
	{
		install("Shortest Path");
		load(visit("Rune Mysteries", "1-4"));
		ticks(3);
		assertEquals(1, sent("shortestpath", "path").size());
		assertEquals(0, sent("shortestpath", "clear").size());
		numbers.put(RUNE_MYSTERIES, 1);
		// Two to see it, and some to wait for the ways with and without a teleport, that nobody answers here.
		ticks(5);
		assertEquals(2, sent("shortestpath", "path").size());
		assertEquals(1, sent("shortestpath", "clear").size());
	}

	/** The red part is about the step on screen, not about the quest as a whole. */
	@Test
	public void showsMonstersOnlyWhereTheyAre() throws Exception
	{
		load(visit("Dragon Slayer I", "10-16"), visit("Dragon Slayer I", "27-28"));
		ticks(1);
		boolean quiet = false;
		boolean elvarg = false;
		while (true)
		{
			Shown s = plugin.shown();
			Guide.Step step = s.line.step;
			assertEquals(step == null ? 0 : step.foes.size(), s.foes.size());
			quiet |= s.foes.isEmpty() && !s.fight;
			elvarg |= step != null && step.n == 28 && s.foes.get(0).name.equals("Elvarg") && s.foes.get(0).must && s.foes.get(0).level == 83;
			int at = plugin.tracker().position();
			plugin.page(true);
			if (plugin.tracker().position() == at)
			{
				break;
			}
		}
		assertTrue("a step without monsters shows none", quiet);
		assertTrue(elvarg);
	}

	/** Quest Helper takes over a moment after our own path is drawn, for the same place. */
	@Test
	public void thePathDoesNotBlinkWhenQuestHelperTakesOver() throws Exception
	{
		install("Quest Helper", "Shortest Path");
		load(visit("Rune Mysteries", "1-4"));
		ticks(Conductor.SETTLE + 4);
		assertEquals(1, sent("shortestpath", "path").size());
		questHelperSays("Rune Mysteries");
		ticks(6);
		assertTrue(plugin.shown().lead.helper);
		assertEquals("the same path", 1, sent("shortestpath", "path").size());
		assertEquals(0, sent("shortestpath", "clear").size());
		plugin.page(true);
		ticks(6);
		assertEquals("another place, another path", 2, sent("shortestpath", "path").size());
	}

	/** The box can say "save for 3.3", so 3.3 has to have a page, also while Quest Helper leads. */
	@Test
	public void turnsOneStepAtATimeWhileQuestHelperLeads() throws Exception
	{
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-2"), visit("Rune Mysteries", "3-4"), visit("Dwarf Cannon", "1-3"));
		ticks(Conductor.SETTLE + 1);
		questHelperSays("Rune Mysteries");
		ticks(1);
		assertTrue(plugin.shown().lead.helper);
		Line first = plugin.tracker().current();
		questHelperStep(first, 1);
		ticks(1);
		assertNotNull("the step Quest Helper is at: it says the rest", plugin.shown().until);
		List<String> numbers = new ArrayList<>();
		for (int i = 0; i < 4; i++)
		{
			numbers.add(plugin.shown().number);
			plugin.page(true);
			if (plugin.tracker().current().quest == first.quest)
			{
				assertNull("another step: our own words", plugin.shown().until);
				ticks(3);
				assertNull("and it stays so", plugin.shown().until);
			}
		}
		assertEquals(Arrays.asList("1.1", "1.2", "2.1", "2.2"), numbers);
		assertEquals("3.1", plugin.shown().number);
		plugin.page(false);
		assertEquals("back one step too", "2.2", plugin.shown().number);
		plugin.page(false);
		plugin.page(false);
		plugin.page(false);
		assertEquals("1.1", plugin.shown().number);
		assertEquals("nothing was ticked", 0, plugin.tracker().count(Tracker.Tick.DONE));
		assertEquals(Arrays.asList("Rune Mysteries"), sent("questhelper", "start").stream().distinct().filter(q -> q.startsWith("Rune")).collect(Collectors.toList()));
	}

	/** Looking ahead in the route: Quest Helper is then still at an earlier step, and says so a moment later. */
	@Test
	public void aWarningStaysWhenQuestHelperIsElsewhere() throws Exception
	{
		install("Quest Helper", "Shortest Path");
		load(visit("Priest in Peril", "10-12"));
		ticks(Conductor.SETTLE + 1);
		while (plugin.tracker().current().step == null)
		{
			plugin.page(true);
		}
		Line line = plugin.tracker().current();
		assertEquals(10, line.step.n);
		assertTrue(line.step.fight);
		questHelperSays("Priest in Peril");
		ticks(1);
		assertTrue(plugin.shown().lead.helper);
		assertTrue("the warning is there", plugin.shown().fight);
		int foes = plugin.shown().foes.size();
		questHelperStep(line, 1);
		ticks(3);
		assertTrue("the warning stays", plugin.shown().fight);
		assertEquals(foes, plugin.shown().foes.size());
		// A step of this part counts as well, and never takes the warning of the step in the box away.
		when(config.advance()).thenReturn(false);
		questHelperStep(line, 12);
		ticks(3);
		assertTrue("the warning stays", plugin.shown().fight);
		assertTrue(plugin.shown().foes.containsAll(line.step.foes));
		assertTrue(plugin.shown().foes.containsAll(line.quest.step(12).foes));
		// The route follows, but leaves a fight behind only when Quest Helper stays at the later step.
		when(config.advance()).thenReturn(true);
		questHelperStep(line, 11);
		ticks(StepWatch.STEADY + 1);
		assertEquals(10, plugin.tracker().current().step.n);
		ticks(StepWatch.CERTAIN);
		assertEquals(11, plugin.tracker().current().step.n);
	}

	/** The whole way, with the game's own windows: talk to someone, and the route goes on. */
	@Test
	public void movesOnAfterATalk() throws Exception
	{
		Guide.Quest quest = null;
		int n = 0;
		for (Guide.Quest q : TestData.GUIDE.quests())
		{
			for (int i = 1; i < q.steps() && n == 0; i++)
			{
				Guide.Step a = q.step(i);
				Guide.Step b = q.step(i + 1);
				if (a != null && b != null && a.npc != null && a.chat.isEmpty() && a.later && !a.fight && a.foes.isEmpty() && a.text.equals("Talk to " + a.npc + "."))
				{
					quest = q;
					n = i;
				}
			}
		}
		assertNotNull(quest);
		load(visit(quest.name, n + "-" + (n + 1)));
		ticks(3);
		assertEquals(n, plugin.tracker().current().step.n);
		Widget name = mock(Widget.class);
		when(name.getText()).thenReturn(quest.step(n).npc);
		when(client.getWidget(InterfaceID.ChatLeft.NAME)).thenReturn(name);
		ticks(2);
		assertEquals("still talking", n, plugin.tracker().current().step.n);
		when(client.getWidget(InterfaceID.ChatLeft.NAME)).thenReturn(null);
		ticks(5);
		assertEquals(n + 1, plugin.tracker().current().step.n);
		assertLogged("you talked to");
	}

	/** Quest Helper shows this step of ours. */
	private void questHelperStep(Line line, int n)
	{
		line.quest.seen.put(StepWatch.key("Made up " + n), new int[]{n, n, 1});
		Map<String, Object> data = new HashMap<>();
		data.put("text", "Made up " + n);
		bus.post(new PluginMessage("plannerroute", "questHelperStep", data));
	}

	/** The top of the box is always one line, so that the buttons under it stay in place. */
	@Test
	public void numbersTheStepsAndKeepsTheTopToOneLine() throws Exception
	{
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1-2"));
		ticks(1);
		String first = plugin.shown().number;
		plugin.page(true);
		assertEquals("1." + (Integer.parseInt(first.substring(2)) + 1), plugin.shown().number);
		while (plugin.tracker().current().stop == 0)
		{
			plugin.page(true);
		}
		assertEquals("2.1", plugin.shown().number);
		assertEquals(2, plugin.shown().stops);
		assertTrue(plugin.shown().stop, plugin.shown().stop.startsWith("Stop 2 of 2: Place 2"));
		Graphics2D g = new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB).createGraphics();
		HeaderRow small = new HeaderRow("1.1: Travel", java.awt.Color.WHITE, "of 865", java.awt.Color.WHITE);
		HeaderRow large = new HeaderRow("865.12: Recipe for Disaster/Freeing the Mountain Dwarf and much more than fits", java.awt.Color.WHITE, "of 865", java.awt.Color.WHITE);
		small.setPreferredSize(new Dimension(232, 0));
		large.setPreferredSize(new Dimension(232, 0));
		assertEquals(small.render(g), large.render(g));
		String cut = ButtonRow.fit("865.12: Recipe for Disaster/Freeing the Mountain Dwarf and much more than fits", g.getFontMetrics(), 232);
		assertTrue(cut, cut.startsWith("865.12: Recipe") && cut.endsWith("...") && g.getFontMetrics().stringWidth(cut) <= 232);
	}

	/** The Skip button in the side panel. While Quest Helper leads, the whole part goes. */
	@Test
	public void skipGoesToTheNextStep() throws Exception
	{
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1"));
		ticks(1);
		int before = plugin.tracker().position();
		plugin.new Actions().skip();
		assertEquals(before + 1, plugin.tracker().position());
		assertEquals(Tracker.Tick.SKIPPED, plugin.tracker().tick(before));
		install("Quest Helper");
		ticks(Conductor.SETTLE + 1);
		questHelperSays("Rune Mysteries");
		ticks(1);
		assertTrue(plugin.shown().lead.helper);
		plugin.new Actions().skip();
		assertEquals("Cook's Assistant", plugin.tracker().current().title);
	}

	/** Forwards and back, by what the box shows: a line, or a whole part of a quest while Quest Helper leads. Nothing gets ticked. */
	@Test
	public void theArrowsTurnThePages() throws Exception
	{
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1"));
		install("Shortest Path");
		ticks(1);
		int before = plugin.tracker().position();
		int lines = plugin.tracker().route.lines.size();
		StepOverlay overlay = plugin.box();
		Graphics2D g = new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB).createGraphics();
		overlay.render(g);
		java.awt.Rectangle forward = overlay.buttons().button(StepOverlay.FORWARD);
		java.awt.Rectangle back = overlay.buttons().button(StepOverlay.BACK);
		verify(mouse).registerMouseListener(overlay.mouse);
		assertTrue("in this order", back.getMaxX() < forward.x);
		assertEquals("on one line", back.y, forward.y);
		assertEquals("of one width", back.width, forward.width);
		assertTrue("inside the box", forward.getMaxX() <= 240);
		net.runelite.api.Menu menu = mock(net.runelite.api.Menu.class);
		when(menu.getMenuEntries()).thenReturn(new net.runelite.api.MenuEntry[0]);
		when(client.getMenu()).thenReturn(menu);
		when(client.getMouseCanvasPosition()).thenReturn(new net.runelite.api.Point((int) forward.getCenterX(), (int) forward.getCenterY()));
		overlay.render(g);
		assertFalse("a window of the game lies over it", press((int) forward.getCenterX(), (int) forward.getCenterY()));
		click(overlay, g, StepOverlay.FORWARD);
		assertEquals(before + 1, plugin.tracker().position());
		ticks(5);
		assertEquals("it stays there", before + 1, plugin.tracker().position());
		overlay.render(g);
		assertEquals("the buttons stay under the mouse", forward, overlay.buttons().button(StepOverlay.FORWARD));
		click(overlay, g, StepOverlay.BACK);
		click(overlay, g, StepOverlay.BACK);
		assertEquals("not before the first", before, plugin.tracker().position());
		install("Quest Helper");
		ticks(Conductor.SETTLE + 1);
		questHelperSays("Rune Mysteries");
		ticks(1);
		assertTrue(plugin.shown().lead.helper);
		click(overlay, g, StepOverlay.FORWARD);
		assertEquals("one step, also now", before + 1, plugin.tracker().position());
		while (plugin.tracker().current().title.equals("Rune Mysteries"))
		{
			click(overlay, g, StepOverlay.FORWARD);
		}
		questHelperSays("Cook's Assistant");
		ticks(1);
		for (int i = 0; i < 10; i++)
		{
			click(overlay, g, StepOverlay.FORWARD);
		}
		assertEquals("not past the last", lines - 1, plugin.tracker().position());
		click(overlay, g, StepOverlay.BACK);
		assertEquals(lines - 2, plugin.tracker().position());
		assertEquals("nothing is ticked", lines, plugin.tracker().count(Tracker.Tick.OPEN));
	}

	/** Move the mouse to a button of the box and press it. */
	private void click(StepOverlay overlay, Graphics2D g, String name)
	{
		net.runelite.api.MenuEntry walk = mock(net.runelite.api.MenuEntry.class);
		when(walk.getType()).thenReturn(net.runelite.api.MenuAction.WALK);
		net.runelite.api.Menu menu = mock(net.runelite.api.Menu.class);
		when(menu.getMenuEntries()).thenReturn(new net.runelite.api.MenuEntry[]{walk});
		when(client.getMenu()).thenReturn(menu);
		overlay.render(g);
		java.awt.Rectangle b = overlay.buttons().button(name);
		when(client.getMouseCanvasPosition()).thenReturn(new net.runelite.api.Point((int) b.getCenterX(), (int) b.getCenterY()));
		overlay.render(g);
		assertTrue(name, press((int) b.getCenterX(), (int) b.getCenterY()));
	}

	/** @return whether the click was kept from the game */
	private boolean press(int x, int y)
	{
		return plugin.box().mouse.mousePressed(new java.awt.event.MouseEvent(new JPanel(), java.awt.event.MouseEvent.MOUSE_PRESSED, 0, 0, x, y, 1, false, java.awt.event.MouseEvent.BUTTON1)).isConsumed();
	}

	/** While Quest Helper guides, the signs on the maps are for the plan: what comes after this part of the quest, not the steps inside it. */
	@Test
	public void theSignsShowThePlanWhileQuestHelperGuides() throws Exception
	{
		install("Shortest Path", "Quest Helper");
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1-5"));
		ticks(Conductor.SETTLE + 1);
		questHelperSays("Rune Mysteries");
		ticks(1);
		Line line = plugin.tracker().current();
		assertTrue("the next quest is the first sign", plugin.ahead().signs.stream().anyMatch(s -> s.steps.containsKey(1) && s.steps.get(1).title.equals("Cook's Assistant")));
		assertTrue("nothing inside this part", plugin.ahead().signs.stream().noneMatch(s -> s.steps.values().stream().anyMatch(t -> t.quest == line.quest)));
		assertEquals("and of the next quest only where it begins", 1, plugin.ahead().signs.stream().flatMap(s -> s.steps.values().stream()).filter(t -> t.title.equals("Cook's Assistant")).count());
		questHelperStep(line, 3);
		ticks(1);
		assertTrue("wherever Quest Helper is in this part", plugin.ahead().signs.stream().anyMatch(s -> s.steps.containsKey(1) && s.steps.get(1).title.equals("Cook's Assistant")));
		// With our own steps every step has its sign.
		when(config.guiding()).thenReturn(PlannerRouteConfig.Guiding.OWN);
		ticks(2);
		assertTrue(plugin.ahead().signs.stream().anyMatch(s -> s.steps.containsKey(1) && s.steps.get(1).step == line.quest.step(2)));
	}

	private List<WorldPoint> targets()
	{
		return sent.stream().filter(m -> m.getNamespace().equals("shortestpath") && m.getName().equals("path") && !settingsOnly(m)).map(m -> (WorldPoint) m.getData().get("target")).collect(Collectors.toList());
	}

	/** Quest Helper leads and draws no path itself: ours goes to the step it shows, or to the one in the box when that is somewhere else. */
	@Test
	public void thePathComesByItselfWhileQuestHelperLeads() throws Exception
	{
		install("Shortest Path", "Quest Helper");
		load(visit("Rune Mysteries", "1-4"));
		ticks(Conductor.SETTLE + 1);
		questHelperSays("Rune Mysteries");
		ticks(1);
		assertTrue(plugin.shown().lead.helper);
		Line line = plugin.tracker().current();
		List<WorldPoint> to = targets();
		assertEquals(new WorldPoint(line.spot.x, line.spot.y, line.spot.plane), to.get(to.size() - 1));
		ticks(5);
		assertEquals("asked once", to.size(), targets().size());
		Guide.Step other = null;
		for (int i = 2; i <= 4 && other == null; i++)
		{
			Guide.Step s = line.quest.step(i);
			other = s.spot() != null && s.spot().distance(line.spot) > 0 ? s : null;
		}
		assertNotNull(other);
		questHelperStep(line, other.n);
		ticks(5);
		assertEquals(to.size() + 1, targets().size());
		assertEquals(new WorldPoint(other.spot().x, other.spot().y, other.spot().plane), targets().get(to.size()));
		// It draws its own now: ours goes, and Quest Helper is asked again.
		general.put("useShortestPath", "true");
		ticks(3);
		assertEquals(to.size() + 1, targets().size());
		assertTrue(sent("shortestpath", "clear").size() > 0);
		general.clear();
	}

	private static Line stepAt(int x, int y, boolean exact, Line.Kind kind)
	{
		return new Line(kind, 0, 0, "Made up", "Made up", new Spot(x, y, 0, exact, null, null), "made up");
	}

	@Test
	public void signsForTheNextSteps()
	{
		Line now = stepAt(3200, 3200, true, Line.Kind.STEP);
		Line none = new Line(Line.Kind.TRAIN, 0, 0, "Train", "Train", null, "train");
		Ahead a = Ahead.of(now, Arrays.asList(stepAt(3210, 3200, true, Line.Kind.PICKUP), stepAt(3211, 3201, true, Line.Kind.STEP), none, stepAt(3230, 3200, false, Line.Kind.STEP), stepAt(3210, 3200, true, Line.Kind.STEP)), new Spot(3200, 3200, 0), 15);
		assertEquals(Arrays.asList("1-2,5", "4"), a.signs.stream().map(s -> Ahead.label(s.steps.keySet())).collect(Collectors.toList()));
		assertEquals(Line.Kind.PICKUP, a.signs.get(0).kind);
		assertEquals(3, a.legs.size());
		assertTrue(a.legs.get(0).first && a.legs.get(0).exact());
		assertFalse(a.legs.get(1).first || a.legs.get(1).exact());
	}

	@Test
	public void theNextStepsAreOnTheMinimapWithTheWayBetweenThem() throws Exception
	{
		install("Shortest Path");
		load(visit("Cook's Assistant", "1-5"), visit("Rune Mysteries", "1-4"));
		ticks(1);
		assertTrue("the overlays draw what the plugin found", field("scene").get(plugin) == injector.getInstance(Scene.class));
		int most = plugin.ahead().signs.stream().mapToInt(s -> s.steps.lastKey()).max().orElse(0);
		assertTrue("up to 5: " + most, most > 0 && most <= 5);
		when(config.ahead()).thenReturn(2);
		ticks(1);
		assertTrue(plugin.ahead().signs.stream().allMatch(s -> s.steps.lastKey() <= 2));
		when(config.ahead()).thenReturn(0);
		ticks(1);
		assertTrue(plugin.ahead().signs.isEmpty() && plugin.ahead().legs.isEmpty());
	}

	/** Draws the minimap for real and looks at the colours: north is up, 4 pixels to a square, the middle at 100, 100. */
	@Test
	public void drawsTheNextStepsOnTheMinimap() throws Exception
	{
		install("Shortest Path");
		load(visit("Cook's Assistant", "1-5"));
		ticks(1);
		net.runelite.api.WorldView view = mock(net.runelite.api.WorldView.class);
		when(view.getId()).thenReturn(net.runelite.api.WorldView.TOPLEVEL);
		when(view.getBaseX()).thenReturn(3150);
		when(view.getBaseY()).thenReturn(3150);
		when(client.getTopLevelWorldView()).thenReturn(view);
		when(client.getMinimapZoom()).thenReturn(4.0);
		net.runelite.api.CameraFocusableEntity focus = mock(net.runelite.api.CameraFocusableEntity.class);
		when(focus.getCameraFocus()).thenReturn(new net.runelite.api.coords.LocalPoint(50 * 128 + 64, 50 * 128 + 64, net.runelite.api.WorldView.TOPLEVEL));
		when(client.getCameraFocusEntity()).thenReturn(focus);
		Widget map = mock(Widget.class);
		when(map.getCanvasLocation()).thenReturn(new net.runelite.api.Point(0, 0));
		when(map.getWidth()).thenReturn(200);
		when(map.getHeight()).thenReturn(200);
		when(client.getWidget(any(net.runelite.api.widgets.WidgetInfo.class))).thenReturn(map);
		when(client.getWidget(anyInt())).thenReturn(map);
		Spot here = new Spot(3200, 3200, 0);
		Line now = stepAt(3200, 3200, true, Line.Kind.STEP);
		set("here", here);
		set("ahead", Ahead.of(now, Arrays.asList(stepAt(3210, 3200, true, Line.Kind.STEP), stepAt(3200, 3900, true, Line.Kind.PICKUP), stepAt(3190, 3200, false, Line.Kind.STEP)), here, 15));
		Walks walks = (Walks) field("walks").get(plugin);
		walks.want(plugin.ahead().legs, here, false);
		Map<String, Object> data = new HashMap<>();
		data.put("id", walkId(plugin.ahead().legs.get(0)));
		data.put("reached", true);
		data.put("reason", "TARGET_REACHED");
		List<WorldPoint> squares = new ArrayList<>();
		for (int x = 3200; x <= 3210; x++)
		{
			squares.add(new WorldPoint(x, 3200, 0));
		}
		squares.add(new WorldPoint(9000, 9000, 0));
		data.put("path", squares);
		bus.post(new PluginMessage("shortestpath", "result", data));
		walks.want(plugin.ahead().legs, here, false);
		assertFalse("the first walk is known", plugin.walk(plugin.ahead().legs.get(0)).isEmpty());
		BufferedImage picture = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = picture.createGraphics();
		injector.getInstance(MinimapOverlay.class).render(g);
		assertTrue("blue sign to the east", has(picture, 130, 90, 150, 110, 0x243b8a));
		assertTrue("yellow way to it", has(picture, 108, 96, 128, 104, 0xffd84a));
		assertTrue("pale sign to the west, because it is approximate", has(picture, 50, 90, 70, 110, 0xdfe4f4));
		assertTrue("a sign at the north edge for a place far away", painted(picture, 90, 28, 110, 48));
		assertTrue("no words when the mouse is elsewhere", tips().isEmpty());
		when(client.getMouseCanvasPosition()).thenReturn(new net.runelite.api.Point(140, 100));
		injector.getInstance(MinimapOverlay.class).render(new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB).createGraphics());
		assertEquals(1, tips().size());
		assertTrue(tips().get(0), tips().get(0).contains("Made up") && tips().get(0).contains("10 tiles east"));
		when(client.getMouseCanvasPosition()).thenReturn(null);
		assertFalse("nothing outside the round map", painted(picture, 0, 0, 200, 24) || painted(picture, 176, 0, 200, 200) || painted(picture, 0, 0, 24, 200));
		when(view.isInstance()).thenReturn(false);
		when(config.minimap()).thenReturn(false);
		BufferedImage empty = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
		injector.getInstance(MinimapOverlay.class).render(empty.createGraphics());
		assertFalse("switched off", painted(empty, 0, 0, 200, 200));
	}

	/** The big map: 600 by 400 at 50, 40, two pixels to a square, 3200, 3200 in the middle. */
	@Test
	public void drawsTheNextStepsOnTheWorldMap() throws Exception
	{
		install("Shortest Path");
		load(visit("Cook's Assistant", "1-5"));
		ticks(1);
		net.runelite.api.worldmap.WorldMapData data = mock(net.runelite.api.worldmap.WorldMapData.class);
		when(data.surfaceContainsPosition(anyInt(), anyInt())).thenAnswer(i -> (int) i.getArgument(1) < 5000);
		net.runelite.api.worldmap.WorldMap map = mock(net.runelite.api.worldmap.WorldMap.class);
		when(map.getWorldMapData()).thenReturn(data);
		when(map.getWorldMapZoom()).thenReturn(2f);
		when(map.getWorldMapPosition()).thenReturn(new net.runelite.api.Point(3200, 3200));
		when(client.getWorldMap()).thenReturn(map);
		when(client.getCanvasWidth()).thenReturn(700);
		when(client.getCanvasHeight()).thenReturn(500);
		Widget box = mock(Widget.class);
		when(box.getBounds()).thenReturn(new java.awt.Rectangle(50, 40, 600, 400));
		when(client.getWidget(anyInt())).thenReturn(null);
		when(client.getWidget(net.runelite.api.gameval.InterfaceID.Worldmap.MAP_CONTAINER)).thenReturn(box);
		when(client.getMouseCanvasPosition()).thenReturn(new net.runelite.api.Point(0, 0));
		Spot here = new Spot(3200, 3200, 0);
		// To the east, far to the north, approximate to the west, a cave that is not on this map, and a cave with its way in to the south.
		Line deep = new Line(Line.Kind.STEP, 0, 0, "Made up", "Made up", new Spot(3200, 9500, 0, true, null, new int[]{3200, 3140}), "deep");
		set("here", here);
		set("ahead", Ahead.of(stepAt(3200, 3200, true, Line.Kind.STEP), Arrays.asList(stepAt(3280, 3200, true, Line.Kind.STEP), stepAt(3200, 3900, true, Line.Kind.PICKUP),
			stepAt(3120, 3200, false, Line.Kind.STEP), stepAt(3300, 9500, true, Line.Kind.STEP), deep), here, 15));
		List<WorldPoint> squares = new ArrayList<>();
		for (int x = 3200; x <= 3280; x++)
		{
			squares.add(new WorldPoint(x, 3200, 0));
		}
		Walks walks = (Walks) field("walks").get(plugin);
		walks.want(plugin.ahead().legs, here, false);
		Map<String, Object> answer = new HashMap<>();
		answer.put("id", walkId(plugin.ahead().legs.get(0)));
		answer.put("reached", true);
		answer.put("reason", "TARGET_REACHED");
		answer.put("path", squares);
		bus.post(new PluginMessage("shortestpath", "result", answer));
		WorldMapSteps overlay = injector.getInstance(WorldMapSteps.class);
		assertEquals("only drawn with the map", net.runelite.client.ui.overlay.OverlayLayer.MANUAL, overlay.getLayer());
		BufferedImage picture = new BufferedImage(700, 500, BufferedImage.TYPE_INT_RGB);
		overlay.render(picture.createGraphics());
		// The same place as RuneLite's own marks.
		java.lang.reflect.Constructor<net.runelite.client.ui.overlay.worldmap.WorldMapOverlay> make = net.runelite.client.ui.overlay.worldmap.WorldMapOverlay.class.getDeclaredConstructor(net.runelite.api.Client.class, WorldMapPointManager.class);
		make.setAccessible(true);
		net.runelite.api.Point east = make.newInstance(client, new WorldMapPointManager()).mapWorldPointToGraphicsPoint(new WorldPoint(3280, 3200, 0));
		assertTrue("blue sign to the east", has(picture, east.getX() - 9, east.getY() - 9, east.getX() + 9, east.getY() + 9, 0x243b8a));
		assertFalse("and not beside it", has(picture, east.getX() + 14, east.getY() - 30, east.getX() + 60, east.getY() + 30, 0x243b8a));
		assertTrue("yellow way to it", has(picture, 360, 230, 490, 250, 0xffd84a));
		assertTrue("pale sign to the west", has(picture, 175, 225, 205, 255, 0xdfe4f4));
		assertTrue("at the north edge", painted(picture, 335, 40, 365, 75));
		assertTrue("the way into the cave", has(picture, 335, 345, 365, 375, 0x243b8a));
		assertFalse("nothing outside the map", painted(picture, 0, 0, 700, 40) || painted(picture, 0, 0, 50, 500) || painted(picture, 650, 0, 700, 500) || painted(picture, 0, 440, 700, 500));
		when(client.getMouseCanvasPosition()).thenReturn(east);
		assertFalse("the mouse is not on a sign", pressMap(overlay, east.getX(), east.getY()));
		Graphics2D again = new BufferedImage(700, 500, BufferedImage.TYPE_INT_RGB).createGraphics();
		overlay.render(again);
		assertEquals(1, tips().size());
		assertTrue(tips().get(0), tips().get(0).contains("80 tiles east"));
		assertTrue("the click is ours", pressMap(overlay, east.getX(), east.getY()));
		verify(map).setWorldMapPositionTarget(new WorldPoint(3280, 3200, 0));
		assertFalse("beside it the click is the game's", pressMap(overlay, east.getX() + 40, east.getY()));
		// The cave: the map moves to its way in.
		when(client.getMouseCanvasPosition()).thenReturn(new net.runelite.api.Point(351, 361));
		overlay.render(again);
		assertTrue(pressMap(overlay, 351, 361));
		verify(map).setWorldMapPositionTarget(new WorldPoint(3200, 3140, 0));
		assertTrue(tips().get(1), tips().get(1).contains("way in"));
		Thread.sleep(250);
		assertFalse("the map was closed", pressMap(overlay, 351, 361));
		when(config.worldMap()).thenReturn(false);
		BufferedImage empty = new BufferedImage(700, 500, BufferedImage.TYPE_INT_RGB);
		overlay.render(empty.createGraphics());
		assertFalse("switched off", painted(empty, 0, 0, 700, 500));
	}

	private List<String> tips()
	{
		return injector.getInstance(net.runelite.client.ui.overlay.tooltip.TooltipManager.class).getTooltips().stream().map(net.runelite.client.ui.overlay.tooltip.Tooltip::getText).collect(Collectors.toList());
	}

	private static boolean pressMap(WorldMapSteps overlay, int x, int y)
	{
		return overlay.mouse.mousePressed(new java.awt.event.MouseEvent(new JPanel(), java.awt.event.MouseEvent.MOUSE_PRESSED, 0, 0, x, y, 1, false, java.awt.event.MouseEvent.BUTTON1)).isConsumed();
	}

	private static java.lang.reflect.Field field(String name) throws Exception
	{
		java.lang.reflect.Field f = PlannerRoutePlugin.class.getDeclaredField(name);
		f.setAccessible(true);
		return f;
	}

	private void set(String name, Object value) throws Exception
	{
		field(name).set(plugin, value);
	}

	private static boolean has(BufferedImage i, int x1, int y1, int x2, int y2, int colour)
	{
		for (int x = x1; x < x2; x++)
		{
			for (int y = y1; y < y2; y++)
			{
				if ((i.getRGB(x, y) & 0xffffff) == colour)
				{
					return true;
				}
			}
		}
		return false;
	}

	private static boolean painted(BufferedImage i, int x1, int y1, int x2, int y2)
	{
		for (int x = x1; x < x2; x++)
		{
			for (int y = y1; y < y2; y++)
			{
				if ((i.getRGB(x, y) & 0xffffff) != 0)
				{
					return true;
				}
			}
		}
		return false;
	}

	@Test
	public void asksForEachWalkOnce() throws Exception
	{
		install("Shortest Path");
		Walks walks = injector.getInstance(Walks.class);
		com.osrsquestplanner.connect.ShortestPathConnection link = injector.getInstance(com.osrsquestplanner.connect.ShortestPathConnection.class);
		Spot here = new Spot(3200, 3200, 0);
		List<Ahead.Leg> legs = Ahead.of(stepAt(3200, 3200, true, Line.Kind.STEP), Arrays.asList(stepAt(3210, 3200, true, Line.Kind.STEP), stepAt(3220, 3200, true, Line.Kind.STEP)), here, 15).legs;
		walks.want(legs, here, false);
		walks.want(legs, here, false);
		assertEquals("all at once, and each once", 2, sent("shortestpath", "query").size());
		answer(link, 0, "CANCELLED", false);
		walks.heard();
		assertEquals("asked again right away", 3, sent("shortestpath", "query").size());
		answer(link, 2, "TARGET_REACHED", true);
		walks.heard();
		assertEquals(2, walks.of(legs.get(0)).size());
		answer(link, 1, "SEARCH_EXHAUSTED", false);
		walks.heard();
		for (int i = 0; i < 40; i++)
		{
			walks.tick();
			walks.want(legs, here, false);
		}
		assertEquals("no way is an answer too", 3, sent("shortestpath", "query").size());
		assertTrue(walks.of(legs.get(1)).isEmpty());
		for (int i = 0; i < 20; i++)
		{
			walks.tick();
		}
		assertEquals("but not for ever", 4, sent("shortestpath", "query").size());
		answer(link, 3, "ERROR", false);
		walks.heard();
		assertEquals("a failure is not repeated at once", 4, sent("shortestpath", "query").size());
	}

	/** Shortest Path as it really works: a new path on screen cancels every question that waits, and answers come later. */
	private class TheirPaths
	{
		private final com.osrsquestplanner.connect.ShortestPathConnection link = injector.getInstance(com.osrsquestplanner.connect.ShortestPathConnection.class);
		private final List<Map<String, Object>> waiting = new ArrayList<>();
		private int seen;

		/** Take in what was sent, in order. */
		private void read()
		{
			for (; seen < sent.size(); seen++)
			{
				PluginMessage m = sent.get(seen);
				if (m.getNamespace().equals("shortestpath") && m.getName().equals("path") && !settingsOnly(m))
				{
					List<Map<String, Object>> gone = new ArrayList<>(waiting);
					waiting.clear();
					gone.forEach(q -> say(q, "CANCELLED", false));
				}
				else if (m.getNamespace().equals("shortestpath") && m.getName().equals("query"))
				{
					waiting.add(m.getData());
				}
			}
		}

		private void answer()
		{
			// Questions that leave out other teleports come after the answers to these.
			for (read(); !waiting.isEmpty(); read())
			{
				List<Map<String, Object>> now = new ArrayList<>(waiting);
				waiting.clear();
				now.forEach(q -> say(q, "TARGET_REACHED", true));
			}
		}

		private void say(Map<String, Object> q, String reason, boolean reached)
		{
			Map<String, Object> data = new HashMap<>();
			data.put("id", q.get("id"));
			data.put("reached", reached);
			data.put("reason", reason);
			data.put("path", reached ? Arrays.asList(q.get("start"), q.get("target")) : new ArrayList<>());
			bus.post(new PluginMessage("shortestpath", "result", data));
		}
	}

	private long missing()
	{
		return plugin.ahead().legs.stream().filter(l -> plugin.walk(l).isEmpty()).count();
	}

	/** Turning pages quickly, over and over: when it stops, every way is there right after the answers. */
	@Test
	public void theWaysAreThereAfterTurningManyPages() throws Exception
	{
		install("Shortest Path");
		load(visit("Cook's Assistant", "1-5"), visit("Rune Mysteries", "1-4"), visit("Romeo & Juliet", "1-6"), visit("Dwarf Cannon", "1-10"));
		TheirPaths theirs = new TheirPaths();
		ticks(1);
		theirs.read();
		for (int i = 0; i < 60; i++)
		{
			plugin.page(i % 12 < 6);
			theirs.read();
			if (i % 3 == 0)
			{
				ticks(1);
				theirs.read();
			}
		}
		assertTrue("there are ways to draw", plugin.ahead().legs.size() > 1);
		theirs.answer();
		assertEquals("all of them, at once", 0, missing());
		plugin.page(true);
		assertTrue("the next page has nearly all of them already: " + missing(), missing() <= 1);
	}

	/** Walking away from the path makes Shortest Path start again, which cancels questions too. However often that is, it is never "no way". */
	@Test
	public void aWayInterruptedOftenStillComes() throws Exception
	{
		install("Shortest Path");
		load(visit("Cook's Assistant", "1-5"));
		TheirPaths theirs = new TheirPaths();
		ticks(1);
		theirs.read();
		for (int i = 0; i < 12; i++)
		{
			bus.post(new PluginMessage("shortestpath", "path", new HashMap<>()));
			List<Map<String, Object>> gone = new ArrayList<>(theirs.waiting);
			theirs.waiting.clear();
			gone.forEach(q -> theirs.say(q, "CANCELLED", false));
			ticks(1);
			theirs.read();
		}
		theirs.answer();
		ticks(1);
		theirs.answer();
		assertTrue(plugin.ahead().legs.size() > 0);
		assertEquals(0, missing());
	}

	@Test
	public void asksForWalksFarAwayOnlyForTheWorldMap() throws Exception
	{
		install("Shortest Path");
		Walks walks = injector.getInstance(Walks.class);
		Spot here = new Spot(3200, 3200, 0);
		List<Ahead.Leg> legs = Ahead.of(stepAt(2500, 3200, true, Line.Kind.STEP), Arrays.asList(stepAt(2600, 3200, true, Line.Kind.STEP)), here, 15).legs;
		walks.want(legs, here, false);
		assertEquals(0, sent("shortestpath", "query").size());
		walks.want(legs, here, true);
		assertEquals(1, sent("shortestpath", "query").size());
	}

	private void answer(com.osrsquestplanner.connect.ShortestPathConnection link, int question, String reason, boolean reached)
	{
		Map<String, Object> asked = sent.stream().filter(m -> m.getName().equals("query")).collect(Collectors.toList()).get(question).getData();
		Map<String, Object> data = new HashMap<>();
		data.put("id", asked.get("id"));
		data.put("reached", reached);
		data.put("reason", reason);
		data.put("path", Arrays.asList(asked.get("start"), asked.get("target")));
		link.hear(new PluginMessage("shortestpath", "result", data));
	}

	private static Map<String, Object> hop(WorldPoint from, WorldPoint to, String object, String display)
	{
		Map<String, Object> m = new HashMap<>();
		m.put("origin", from);
		m.put("destination", to);
		m.put("objectInfo", object);
		m.put("displayInfo", display);
		return m;
	}

	private static String ride(String object, String display)
	{
		List<Ride> r = Ride.of(Arrays.asList(hop(new WorldPoint(3000, 3200, 0), new WorldPoint(1800, 3700, 0), object, display)), new ArrayList<>());
		return r.isEmpty() ? null : r.get(0).what;
	}

	@Test
	public void saysInShortWhichTransportItIs()
	{
		assertEquals("Boat to Port Piscarilius (Veos)", ride("Port Piscarilius Veos 10727", "Port Piscarilius"));
		assertEquals("Boat to Waterbirth Island (Jarvald)", ride("Waterbirth Island Jarvald 5937", null));
		assertEquals("Boat (Holgart)", ride("Travel Holgart 7789", null));
		assertEquals("Fremennik Boat", ride("Travel Fremennik Boat 37432", ""));
		assertEquals("Log raft", ride("Board Log raft 1987", null));
		assertEquals("Charter ship to Brimhaven (Trader Crewmember)", ride("Charter Trader Crewmember 1330", "1: Brimhaven"));
		assertEquals("Fairy ring D L S", ride("Configure Fairy ring 29495", "D L S"));
		assertEquals("Spirit tree to Poison Waste", ride("Travel Spirit tree 26261", "D: Poison Waste"));
		assertEquals("Gnome glider to Lemantolly Undri (Captain Errdo)", ride("Glider Captain Errdo 10467", "Lemantolly Undri"));
		assertEquals("Magic Mushtree to Sticky Swamp", ride("Use Magic Mushtree 30920", "3. Sticky Swamp"));
		assertEquals("Camelot Teleport", ride(null, "Camelot Teleport"));
		assertEquals("Ardougne cloak: Kandarin Monastery", ride("", "Ardougne cloak: Kandarin Monastery"));
		assertEquals("Castle Wars portal", ride("Enter Castle Wars portal 30386", null));
		assertEquals("a door is no transport", null, ride("Open Door 9398", null));
		assertEquals(null, ride("Climb-down Ladder 2408", "2: Well that is a risk I will have to take."));
		List<Ride> house = Ride.of(Arrays.asList(hop(new WorldPoint(1858, 7051, 0), new WorldPoint(3087, 3496, 0), "Edgeville Amulet of Glory 13523", "Edgeville")), new ArrayList<>());
		assertEquals("In your house: Edgeville", house.get(0).what);
	}

	/** The boat to a step is in the box, goes away when you have taken it, and comes back as something else when you go another way. */
	@Test
	public void showsTheBoatToAStepUntilItIsTaken() throws Exception
	{
		install("Shortest Path");
		character("Made Up", 7);
		standAt(3000, 3200);
		load(visit("Rune Mysteries", "1-4"));
		ticks(1);
		List<Map<String, Object>> asked = trips();
		assertEquals(1, asked.size());
		assertFalse("nothing until it is known", plugin.trip().open());
		int bare = plugin.box().render(new BufferedImage(400, 700, BufferedImage.TYPE_INT_RGB).createGraphics()).height;
		WorldPoint quay = new WorldPoint(3040, 3200, 0);
		WorldPoint shore = new WorldPoint(1800, 3700, 0);
		List<WorldPoint> path = Arrays.asList(new WorldPoint(3000, 3200, 0), new WorldPoint(3020, 3200, 0), quay, shore, new WorldPoint(1810, 3700, 0));
		tripAnswer(asked.get(0), "TARGET_REACHED", true, path, hop(quay, shore, "Port Piscarilius Veos 10727", "Port Piscarilius"));
		assertEquals("for the same place as the path", sent.stream().filter(m -> m.getName().equals("path")).findFirst().get().getData().get("target"), asked.get(0).get("target"));
		assertTrue(plugin.trip().open());
		assertEquals("Boat to Port Piscarilius (Veos)", plugin.trip().rides().get(0).what);
		assertEquals("40 tiles east", plugin.trip().rides().get(0).from.brief(plugin.here()));
		plugin.box().render(new BufferedImage(400, 700, BufferedImage.TYPE_INT_RGB).createGraphics());
		assertTrue("a part of its own", plugin.box().render(new BufferedImage(400, 700, BufferedImage.TYPE_INT_RGB).createGraphics()).height > bare + 20);
		standAt(3038, 3200);
		ticks(1);
		assertEquals("still to come", 1, plugin.trip().rides().size());
		standAt(1801, 3700);
		ticks(1);
		assertTrue("taken", plugin.trip().rides().isEmpty());
		assertEquals("and nothing more was asked", 1, trips().size());
		standAt(2500, 3300);
		// Nobody answers the questions about later steps here, and those are given up after a while.
		ticks(27);
		assertEquals("another way", 2, trips().size());
		tripAnswer(asked.get(0), "TARGET_REACHED", true, path, hop(quay, shore, "Port Piscarilius Veos 10727", "Port Piscarilius"));
		assertTrue("an answer that is too late", plugin.trip().rides().isEmpty());
		tripAnswer(trips().get(1), "CANCELLED", false, new ArrayList<>());
		assertEquals("asked again", 3, trips().size());
		tripAnswer(trips().get(2), "SEARCH_EXHAUSTED", false, Arrays.asList(new WorldPoint(2500, 3300, 0), new WorldPoint(2510, 3300, 0)));
		assertTrue(plugin.trip().noWay());
		plugin.page(true);
		assertFalse("another step, another way", plugin.trip().noWay());
	}

	@Test
	public void countsTheWaitOfFreeTeleports()
	{
		assertEquals(Cooldown.HOME, Cooldown.of("Spellbook Swap (Standard): Lumbridge Home Teleport"));
		assertEquals(Cooldown.MINIGAME, Cooldown.of("Rat Pits Minigame Teleport: 2. Varrock"));
		assertEquals(null, Cooldown.of("Camelot Teleport"));
		assertEquals("never used", 0, Cooldown.HOME.left(0, 1000));
		assertEquals(30, Cooldown.HOME.left(1000, 1000));
		assertEquals("Shortest Path wants more than 30 whole minutes", 1, Cooldown.HOME.left(1000, 1030));
		assertEquals(0, Cooldown.HOME.left(1000, 1031));
		assertEquals(1, Cooldown.MINIGAME.left(1000, 1020));
		assertEquals(0, Cooldown.MINIGAME.left(1000, 1021));
	}

	/** Another way while a teleport has to wait, and the way with it again when it is ready. */
	@Test
	public void looksForAnotherWayWhenATeleportHasToWait() throws Exception
	{
		int minute = (int) (System.currentTimeMillis() / 60000);
		install("Shortest Path");
		character("Made Up", 7);
		standAt(2600, 3300);
		load(visit("Rune Mysteries", "1-4"));
		ticks(1);
		WorldPoint start = new WorldPoint(2600, 3300, 0);
		WorldPoint lumbridge = new WorldPoint(3221, 3218, 0);
		List<WorldPoint> quick = Arrays.asList(start, lumbridge, new WorldPoint(3215, 3218, 0));
		tripAnswer(trips().get(0), "TARGET_REACHED", true, quick, hop(start, lumbridge, null, "Lumbridge Home Teleport"));
		assertEquals(Cooldown.HOME, plugin.trip().rides().get(0).cooldown);
		assertEquals("can be used", 0, plugin.trip().wait(Cooldown.HOME));
		assertTrue(plugin.trip().missed().isEmpty());
		// Used, but the player ends up where they were.
		numbers.put(892, minute);
		ticks(5);
		assertTrue(plugin.trip().wait(Cooldown.HOME) >= 29);
		assertEquals("still on the way there, perhaps", 1, trips().size());
		int drawn = sent("shortestpath", "path").size();
		ticks(30);
		assertEquals("another way", 2, trips().size());
		assertEquals("on screen too", drawn + 1, sent("shortestpath", "path").size());
		List<WorldPoint> slow = new ArrayList<>();
		for (int x = 2600; x < 2800; x++)
		{
			slow.add(new WorldPoint(x, 3300, 0));
		}
		tripAnswer(trips().get(1), "TARGET_REACHED", true, slow);
		assertTrue(plugin.trip().rides().isEmpty());
		assertEquals("says why", Arrays.asList(Cooldown.HOME), plugin.trip().missed());
		plugin.box().render(new BufferedImage(400, 700, BufferedImage.TYPE_INT_RGB).createGraphics());
		ticks(60);
		assertEquals("no asking while it waits", 2, trips().size());
		numbers.put(892, minute - 40);
		ticks(1);
		assertEquals("ready again", 3, trips().size());
		assertEquals(drawn + 2, sent("shortestpath", "path").size());
		assertTrue(plugin.trip().missed().isEmpty());
		// On a short way it does not matter.
		tripAnswer(trips().get(2), "TARGET_REACHED", true, slow.subList(0, 30));
		numbers.put(888, minute);
		ticks(1);
		assertTrue(plugin.trip().missed().isEmpty());
		numbers.put(888, 0);
		ticks(1);
		assertEquals(3, trips().size());
	}

	/** The name of the last question about this walk. It may have to wait for others. */
	private Object walkId(Ahead.Leg leg)
	{
		for (int i = 0; i < 30; i++)
		{
			List<Object> ids = sent.stream().filter(m -> m.getName().equals("query")).map(m -> m.getData().get("id")).filter(id -> String.valueOf(id).contains("walk:" + leg.key() + "#")).collect(Collectors.toList());
			if (!ids.isEmpty())
			{
				return ids.get(ids.size() - 1);
			}
			injector.getInstance(com.osrsquestplanner.connect.ShortestPathConnection.class).tick();
		}
		throw new AssertionError("never asked");
	}

	/** Shortest Path with its settings: every way takes 1000 ticks, or less with the home teleport where that helps. It reads the settings only while idle. */
	private class TheirTeleports
	{
		private final Map<WorldPoint, Integer> saves = new HashMap<>();
		/** Places that nobody can stand on, with the square where the way to them ends. */
		private final Map<WorldPoint, WorldPoint> ends = new HashMap<>();
		private final List<Map<String, Object>> asked = new ArrayList<>();
		/** Per question whether the home teleport was left out. */
		private final Map<String, Boolean> without = new HashMap<>();
		private Object settings;
		private boolean off;
		private int seen;

		private void answer()
		{
			List<Map<String, Object>> waiting = new ArrayList<>();
			do
			{
				waiting.clear();
				for (; seen < sent.size(); seen++)
				{
					PluginMessage m = sent.get(seen);
					if (!m.getNamespace().equals("shortestpath"))
					{
						continue;
					}
					if (m.getName().equals("clear"))
					{
						settings = null;
					}
					else if (m.getName().equals("path"))
					{
						settings = m.getData().getOrDefault("config", settings);
						if (!settingsOnly(m))
						{
							read();
							List<Map<String, Object>> gone = new ArrayList<>(waiting);
							waiting.clear();
							gone.forEach(q -> tripAnswer(q, "CANCELLED", false, new ArrayList<>()));
						}
					}
					else if (m.getName().equals("query"))
					{
						if (waiting.isEmpty())
						{
							read();
						}
						waiting.add(m.getData());
					}
				}
				new ArrayList<>(waiting).forEach(this::say);
			}
			while (seen < sent.size());
		}

		private void read()
		{
			off = settings != null && Boolean.FALSE.equals(((Map<?, ?>) settings).get("useTeleportationSpellsHome"));
		}

		private void say(Map<String, Object> q)
		{
			asked.add(q);
			without.put(String.valueOf(q.get("id")).replaceAll("#.*", ""), off);
			WorldPoint to = (WorldPoint) q.get("target");
			WorldPoint from = q.get("start") == null ? new WorldPoint(2600, 3300, 0) : (WorldPoint) q.get("start");
			int less = off ? 0 : saves.getOrDefault(to, 0);
			List<WorldPoint> way = new ArrayList<>();
			for (int i = 0; i < 150; i++)
			{
				way.add(from);
			}
			WorldPoint lumbridge = new WorldPoint(3221, 3218, 0);
			way.add(lumbridge);
			way.add(ends.getOrDefault(to, to));
			Map<String, Object> data = new HashMap<>();
			data.put("id", q.get("id"));
			data.put("reached", true);
			data.put("reason", "TARGET_REACHED");
			data.put("path", way);
			data.put("closest", to);
			data.put("cost", 1000 - less);
			data.put("transports", less == 0 ? new ArrayList<>() : Arrays.asList(hop(from, lumbridge, null, "Lumbridge Home Teleport")));
			bus.post(new PluginMessage("shortestpath", "result", data));
		}
	}

	private Map<?, ?> lastPath()
	{
		return sent.stream().filter(m -> m.getName().equals("path") && !settingsOnly(m)).reduce((a, b) -> b).get().getData();
	}

	/** here and later: what the home teleport saves on the way to this step and to a later one. */
	private TheirTeleports twoSteps(int here, int later) throws Exception
	{
		return twoSteps(here, later, false);
	}

	/** beside: nobody can stand on the place of the first step, as with a cave entrance. */
	private TheirTeleports twoSteps(int here, int later, boolean beside) throws Exception
	{
		install("Shortest Path");
		character("Made Up", 7);
		standAt(2600, 3300);
		load(visit("Rune Mysteries", "1-4"), visit("Dwarf Cannon", "1-10"));
		TheirTeleports theirs = new TheirTeleports();
		Tracker t = (Tracker) field("tracker").get(plugin);
		Spot goal = t.current().spot;
		theirs.saves.put(new WorldPoint(goal.x, goal.y, goal.plane), here);
		if (beside)
		{
			theirs.ends.put(new WorldPoint(goal.x, goal.y, goal.plane), new WorldPoint(goal.x, goal.y - 2, goal.plane));
		}
		target = t.ahead(t.position(), 10).stream().filter(l -> l.spot != null && !Ahead.together(goal, l.spot)).findFirst().get();
		theirs.saves.put(new WorldPoint(target.spot.x, target.spot.y, target.spot.plane), later);
		number = t.route.number(target);
		theirs.answer();
		ticks(1);
		theirs.answer();
		return theirs;
	}

	private Line target;
	private String number;

	@Test
	public void keepsTheHomeTeleportForAStepThatNeedsItMore() throws Exception
	{
		TheirTeleports theirs = twoSteps(100, 400);
		assertEquals("which step it is for", number, plugin.trip().saved().get(Cooldown.HOME));
		assertTrue("another way for this one", plugin.trip().rides().isEmpty());
		assertEquals("on screen too", false, ((Map<?, ?>) lastPath().get("config")).get("useTeleportationSpellsHome"));
		assertEquals("drawn once, not first the one and then the other", 1, sent("shortestpath", "path").size());
		assertTrue(plugin.trip().open());
		assertTrue("the box says it", plugin.trip().missed().isEmpty());
		plugin.box().render(new BufferedImage(400, 700, BufferedImage.TYPE_INT_RGB).createGraphics());
		// The walk it is kept for may use it on the map, the others may not.
		ticks(8);
		theirs.answer();
		List<String> with = theirs.without.entrySet().stream().filter(e -> e.getKey().contains("walk:") && !e.getValue()).map(Map.Entry::getKey).collect(Collectors.toList());
		assertEquals(with.toString(), 1, with.size());
		assertTrue(with.get(0), with.get(0).endsWith(">" + target.spot.x + "," + target.spot.y + "," + target.spot.plane));
		int drawn = sent("shortestpath", "path").size();
		ticks(30);
		theirs.answer();
		assertEquals("and that is settled", drawn, sent("shortestpath", "path").size());
		assertEquals("the player's settings are only changed for this path", false, ((Map<?, ?>) theirs.settings).get("useTeleportationSpellsHome"));
	}

	/** From the square of a cave entrance the way can start on the wrong side of the mountain, and then a teleport seems worth a lot. */
	@Test
	public void theNextWalkStartsWhereTheLastOneEnds() throws Exception
	{
		TheirTeleports theirs = twoSteps(100, 400, true);
		Spot goal = plugin.tracker().current().spot;
		WorldPoint blocked = new WorldPoint(goal.x, goal.y, goal.plane);
		WorldPoint beside = new WorldPoint(goal.x, goal.y - 2, goal.plane);
		List<Object> starts = theirs.asked.stream().filter(q -> String.valueOf(q.get("id")).contains("cost:")).map(q -> q.get("start")).collect(Collectors.toList());
		assertTrue(starts.toString(), starts.contains(beside));
		assertFalse(starts.toString(), starts.contains(blocked));
		ticks(8);
		theirs.answer();
		List<Object> walks = theirs.asked.stream().filter(q -> String.valueOf(q.get("id")).contains("walk:" + goal.x + "," + goal.y + "," + goal.plane + ">")).map(q -> q.get("start")).collect(Collectors.toList());
		assertEquals("on the maps too", beside, walks.get(walks.size() - 1));
	}

	@Test
	public void usesTheHomeTeleportNowWhenThatSavesMore() throws Exception
	{
		TheirTeleports theirs = twoSteps(400, 100);
		assertTrue(plugin.trip().saved().isEmpty());
		assertEquals(Cooldown.HOME, plugin.trip().rides().get(0).cooldown);
		assertFalse("it was compared", plugin.trip().looking(Cooldown.HOME));
		assertEquals(1, sent("shortestpath", "path").size());
		theirs.read();
		assertFalse("the settings are the player's again", theirs.off);
		ticks(8);
		theirs.answer();
		assertTrue("no walk after it counts on it", theirs.without.entrySet().stream().filter(e -> e.getKey().contains("walk:")).allMatch(Map.Entry::getValue));
	}

	@Test
	public void usesTheHomeTeleportNowWhenNobodyElseWantsIt() throws Exception
	{
		TheirTeleports theirs = twoSteps(40, 0);
		assertTrue(plugin.trip().saved().isEmpty());
		assertFalse(plugin.trip().looking(Cooldown.HOME));
		assertEquals(Cooldown.HOME, plugin.trip().rides().get(0).cooldown);
		assertTrue("no need to know the other way", theirs.asked.stream().noneMatch(q -> String.valueOf(q.get("id")).contains("cost:player")));
	}

	private List<Map<String, Object>> trips()
	{
		return sent.stream().filter(m -> m.getName().equals("query") && String.valueOf(m.getData().get("id")).contains("trip:")).map(PluginMessage::getData).collect(Collectors.toList());
	}

	@SafeVarargs
	private final void tripAnswer(Map<String, Object> asked, String reason, boolean reached, List<WorldPoint> path, Map<String, Object>... hops)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("id", asked.get("id"));
		data.put("reached", reached);
		data.put("reason", reason);
		data.put("path", path);
		data.put("closest", path.isEmpty() ? null : path.get(path.size() - 1));
		data.put("transports", Arrays.asList(hops));
		bus.post(new PluginMessage("shortestpath", "result", data));
	}

	@Test
	public void theirSwitchesTurnThemOff() throws Exception
	{
		when(config.path()).thenReturn(false);
		when(config.guiding()).thenReturn(PlannerRouteConfig.Guiding.OWN);
		install("Shortest Path", "Quest Helper");
		load(visit("Rune Mysteries", "1-4"));
		ticks(20);
		assertTrue(sent.isEmpty());
	}

	@Test
	public void keepsARouteForEachAccount() throws Exception
	{
		load(visit("Rune Mysteries", "1-4"));
		numbers.put(RUNE_MYSTERIES, 1);
		ticks(2);
		account = "two";
		changeAccount();
		assertNull("the other account has no route", plugin.tracker());
		account = "one";
		changeAccount();
		assertEquals(2, plugin.tracker().current().step.n);
	}

	private void changeAccount()
	{
		bus.post(new RuneScapeProfileChanged("before", "after"));
	}

	@Test
	public void aRouteLoadedBeforeSigningInIsSavedLater() throws Exception
	{
		account = null;
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		bus.post(state(GameState.LOGIN_SCREEN));
		load(visit("Rune Mysteries", "1-4"));
		assertTrue(saved.isEmpty());
		// A reload before signing in: a new copy finds the route again.
		SwingUtilities.invokeAndWait(plugin::shutDown);
		assertNull(plugin.tracker());
		SwingUtilities.invokeAndWait(plugin::startUp);
		assertNotNull(plugin.tracker());
		account = "one";
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		bus.post(state(GameState.LOGGED_IN));
		ticks(1);
		assertNotNull(saved.get("one.route"));
		assertTrue("still waiting: " + general.keySet(), general.isEmpty());
		account = "two";
		changeAccount();
		assertNull("the route of one is not for two", plugin.tracker());
	}

	/** The route of the last player is still there on the login screen. */
	@Test
	public void aRouteLoadedBeforeSigningInGetsTheTicksOfItsOwnAccount() throws Exception
	{
		load(visit("Cook's Assistant", "1-2"), visit("Rune Mysteries", "1-4"));
		plugin.new Actions().done();
		String ticked = plugin.tracker().route.lines.get(0).key;
		logout();
		load(visit("Cook's Assistant", "1-2"), visit("Rune Mysteries", "1-4"), visit("Dwarf Cannon", "1"));
		assertEquals("not known whose it is", 0, plugin.tracker().count(Tracker.Tick.DONE));
		login("two");
		assertEquals("somebody else", 0, plugin.tracker().count(Tracker.Tick.DONE));
		logout();
		load(visit("Cook's Assistant", "1-2"), visit("Rune Mysteries", "1-4"), visit("Dwarf Cannon", "1"));
		login("one");
		assertEquals("the ticks of this account", 1, plugin.tracker().count(Tracker.Tick.DONE));
		assertEquals(ticked, plugin.tracker().route.lines.get(0).key);
		assertEquals(Tracker.Tick.DONE, plugin.tracker().tick(0));
	}

	private void logout()
	{
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		bus.post(state(GameState.LOGIN_SCREEN));
	}

	private void login(String who)
	{
		account = who;
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		changeAccount();
		bus.post(state(GameState.LOGGED_IN));
	}

	/** By the last thing that we told Shortest Path about its settings. */
	private boolean homeTeleportOff()
	{
		Object settings = null;
		for (PluginMessage m : sent)
		{
			if (m.getNamespace().equals("shortestpath"))
			{
				settings = m.getName().equals("clear") ? null : m.getName().equals("path") ? m.getData().getOrDefault("config", settings) : settings;
			}
		}
		return settings != null && Boolean.FALSE.equals(((Map<?, ?>) settings).get("useTeleportationSpellsHome"));
	}

	/** Shortest Path keeps what it was told last. */
	@Test
	public void leavesShortestPathWithThePlayersOwnSettings() throws Exception
	{
		twoSteps(400, 100);
		com.osrsquestplanner.connect.ShortestPathConnection link = injector.getInstance(com.osrsquestplanner.connect.ShortestPathConnection.class);
		// No path of ours on screen: then there is nothing to clear that takes the settings along.
		link.clear();
		link.ask("walk:test", new WorldPoint(3200, 3200, 0), new WorldPoint(3300, 3200, 0), Cooldown.settings(Cooldown.ALL));
		for (int i = 0; i < 50 && !homeTeleportOff(); i++)
		{
			link.tick();
		}
		// Not answered yet.
		assertTrue("in the middle of a question", homeTeleportOff());
		SwingUtilities.invokeAndWait(plugin::shutDown);
		assertFalse(homeTeleportOff());
	}

	@Test
	public void tellsInTheLogWhatHappensAndWhy() throws Exception
	{
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1"));
		assertLogged("Route loaded from the clipboard: 2 stops");
		ticks(Conductor.SETTLE + 1);
		assertLogged("Asked Quest Helper to show Rune Mysteries");
		questHelperSays("Rune Mysteries");
		ticks(1);
		assertLogged("Quest Helper shows the quest Rune Mysteries");
		assertLogged("Quest Helper leads");
		numbers.put(RUNE_MYSTERIES, 1);
		ticks(2);
		assertLogged("Rune Mysteries step 2. Why: the game shows that it is done");
		plugin.new Actions().skip();
		assertLogged("Cook's Assistant step 1. Why: Skip");
		questHelperSays("Cook's Assistant");
		ticks(2);
		int size = log.list.size();
		ticks(50);
		assertEquals("nothing changes, so nothing is said: " + logged(), size, log.list.size());
		SwingUtilities.invokeAndWait(() -> plugin.loadText("my \"secret\" words"));
		assertLogged("Text from the clipboard refused");
		assertTrue(logged().stream().noneMatch(m -> m.contains("secret") || m.contains(account + ".")));
	}

	private static GameStateChanged state(GameState s)
	{
		GameStateChanged e = new GameStateChanged();
		e.setGameState(s);
		return e;
	}

	@Test
	public void survivesDamagedSettings() throws Exception
	{
		saved.put("one.route", "not a route");
		saved.put("one.place", "nor a place");
		changeAccount();
		assertNull(plugin.tracker());
		load(visit("Rune Mysteries", "1-4"));
		saved.put("one.place", "9;9;9");
		changeAccount();
		assertEquals(1, plugin.tracker().current().step.n);
	}

	@Test
	public void worldHopKeepsThePlace() throws Exception
	{
		load(visit("Rune Mysteries", "1-4"));
		numbers.put(RUNE_MYSTERIES, 1);
		ticks(2);
		bus.post(state(GameState.HOPPING));
		bus.post(state(GameState.LOADING));
		bus.post(state(GameState.LOGGED_IN));
		ticks(3);
		assertEquals(2, plugin.tracker().current().step.n);
	}

	private static ItemContainer container(int... idsAndAmounts)
	{
		Item[] all = new Item[idsAndAmounts.length / 2];
		for (int i = 0; i < all.length; i++)
		{
			all[i] = new Item(idsAndAmounts[2 * i], idsAndAmounts[2 * i + 1]);
		}
		ItemContainer c = mock(ItemContainer.class);
		when(c.getItems()).thenReturn(all);
		return c;
	}

	private void openBank(ItemContainer c)
	{
		Widget window = mock(Widget.class);
		when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(window);
		when(client.getItemContainer(InventoryID.BANK)).thenReturn(c);
		bus.post(new ItemContainerChanged(InventoryID.BANK, c));
	}

	/** A made-up character: Dragon Slayer I started, Cook's Assistant finished. */
	private void character(String name, long hash)
	{
		Player me = mock(Player.class);
		when(me.getName()).thenReturn(name.replace(' ', (char) 160));
		when(client.getLocalPlayer()).thenReturn(me);
		when(client.getAccountHash()).thenReturn(hash);
		when(client.getSkillExperience(any())).thenReturn(1154);
		when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS, WorldType.HARDCORE_MAIN));
		when(client.getVarbitValue(anyInt())).thenAnswer(i -> numbers.getOrDefault(-(int) i.getArgument(0), 0));
		doAnswer(i ->
		{
			int id = i.getArgument(1);
			questState[0] = id == Quest.DRAGON_SLAYER_I.getId() || id == Quest.SHIELD_OF_ARRAV.getId() ? 0 : id == Quest.COOKS_ASSISTANT.getId() ? 2 : 1;
			return null;
		}).when(client).runScript(any());
		// 1002 is the note of 1001, 1003 the worn form of 1001.
		when(items.canonicalize(anyInt())).thenAnswer(i -> (int) i.getArgument(0) == 1002 || (int) i.getArgument(0) == 1003 ? 1001 : (int) i.getArgument(0) == 1352 ? 1351 : i.getArgument(0));
	}

	private void standAt(int x, int y)
	{
		net.runelite.api.WorldView view = mock(net.runelite.api.WorldView.class);
		when(view.getId()).thenReturn(net.runelite.api.WorldView.TOPLEVEL);
		when(view.isTopLevel()).thenReturn(true);
		when(view.getBaseX()).thenReturn(x - 50);
		when(view.getBaseY()).thenReturn(y - 50);
		net.runelite.api.IndexedObjectSet nobody = mock(net.runelite.api.IndexedObjectSet.class);
		when(nobody.iterator()).thenAnswer(i -> new ArrayList<>().iterator());
		when(view.npcs()).thenReturn(nobody);
		when(client.getTopLevelWorldView()).thenReturn(view);
		when(client.getWorldView(anyInt())).thenReturn(view);
		Player me = client.getLocalPlayer();
		when(me.getWorldView()).thenReturn(view);
		when(me.getLocalLocation()).thenReturn(new net.runelite.api.coords.LocalPoint(50 * 128 + 64, 50 * 128 + 64, net.runelite.api.WorldView.TOPLEVEL));
	}

	private JsonObject copy()
	{
		AccountExport.Copy c = plugin.account();
		assertNotNull(c);
		assertFalse("one line", c.text.contains("\n"));
		return new Gson().fromJson(c.text, JsonObject.class);
	}

	@Test
	public void remembersTheBankForEachCharacter() throws Exception
	{
		character("Made Up Hero", 7);
		load(visit("Rune Mysteries", "1-4"));
		ticks(1);
		assertFalse(plugin.bankSeen());
		// Never seen for this character: said once in the game's chat, and not again on the next ticks.
		ticks(3);
		verify(client, org.mockito.Mockito.times(1)).addChatMessage(eq(net.runelite.api.ChatMessageType.GAMEMESSAGE), eq(""), org.mockito.ArgumentMatchers.contains("open your bank once"), org.mockito.ArgumentMatchers.isNull());
		openBank(container(1944, 3));
		ticks(1);
		assertNull("not while it is open", saved.get("one.bank"));
		when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(null);
		ticks(1);
		assertNotNull(saved.get("one.bank"));
		assertFalse("nobody can see whose it is", saved.get("one.bank").contains("Made"));
		// A new build of the plugin, or another day.
		SwingUtilities.invokeAndWait(plugin::shutDown);
		SwingUtilities.invokeAndWait(plugin::startUp);
		((Bag) field("bag").get(plugin)).bank(null);
		field("bankAt").set(plugin, null);
		set("bankLooked", false);
		ticks(1);
		assertTrue(plugin.bankSeen());
		assertEquals(3, ((Bag) field("bag").get(plugin)).owned(new int[]{1944}));
		set("bankAsked", false);
		ticks(2);
		verify(client, org.mockito.Mockito.times(1)).addChatMessage(any(), anyString(), org.mockito.ArgumentMatchers.contains("open your bank once"), any());
		// Another character has a bank of its own, and is told that it was not seen: once it has a route to follow.
		character("Someone Else", 8);
		account = "two";
		changeAccount();
		ticks(1);
		assertFalse(plugin.bankSeen());
		if (plugin.tracker() == null)
		{
			verify(client, org.mockito.Mockito.times(1)).addChatMessage(any(), anyString(), org.mockito.ArgumentMatchers.contains("open your bank once"), any());
			load(visit("Rune Mysteries", "1-4"));
			ticks(1);
		}
		verify(client, org.mockito.Mockito.times(2)).addChatMessage(any(), anyString(), org.mockito.ArgumentMatchers.contains("open your bank once"), any());
		ticks(2);
		verify(client, org.mockito.Mockito.times(2)).addChatMessage(any(), anyString(), org.mockito.ArgumentMatchers.contains("open your bank once"), any());
		// The same settings with another owner: not taken over.
		saved.put("two.bank", saved.get("one.bank"));
		changeAccount();
		ticks(1);
		assertFalse(plugin.bankSeen());
	}

	/** Everything still to get at this stop is marked, except what is there already and what belongs to someone else. */
	@Test
	public void marksWhatToPickUp() throws Exception
	{
		int egg = TestData.GUIDE.itemIds("Egg")[0];
		int bucket = TestData.GUIDE.itemIds("Bucket")[0];
		int rope = TestData.GUIDE.itemIds("Rope")[0];
		String get = "{\"item\":\"%s\",\"quantity\":1,\"stock\":1,\"how\":\"spawn\",\"at\":[3200,3200,0]}";
		SwingUtilities.invokeAndWait(() -> plugin.loadText("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"One\",\"at\":[3200,3200,0],\"pickups\":["
			+ String.format(get, "Egg") + "," + String.format(get, "Bucket") + "," + String.format(get, "Rope") + "],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}]}"));
		net.runelite.api.WorldView view = mock(net.runelite.api.WorldView.class);
		when(view.getId()).thenReturn(net.runelite.api.WorldView.TOPLEVEL);
		when(client.getTopLevelWorldView()).thenReturn(view);
		ground(0, item(egg, 0), item(1, 0));
		ground(0, item(egg, net.runelite.api.TileItem.OWNERSHIP_OTHER), item(bucket, net.runelite.api.TileItem.OWNERSHIP_SELF));
		ground(0, item(rope, 0));
		ground(1, item(bucket, 0)); // upstairs
		bus.post(new ItemContainerChanged(InventoryID.INV, container(rope, 1)));
		ticks(1);
		Scene scene = injector.getInstance(Scene.class);
		assertEquals(Arrays.asList(egg, bucket), scene.items().stream().map(i -> i.item.getId()).sorted(java.util.Comparator.comparing(i -> i == bucket)).collect(Collectors.toList()));
		assertEquals("what this line is about", 1, scene.items().stream().filter(i -> i.now).count());
		openBank(container(egg, 1));
		when(items.canonicalize(anyInt())).thenAnswer(i -> i.getArgument(0));
		openBank(container(egg, 1));
		ticks(3);
		// In the bank is not with you: the goal is the bank, and nothing on the ground is marked meanwhile.
		assertEquals("Egg", plugin.tracker().current().item);
		assertEquals(Goal.Kind.BANK, plugin.goal().kind);
		assertTrue(plugin.goal().holds);
		assertEquals("Take Egg out of the bank.", plugin.shown().words());
		assertTrue(scene.items().isEmpty());
		bus.post(new ItemContainerChanged(InventoryID.INV, container(rope, 1, egg, 1)));
		ticks(3);
		assertEquals("taken out: on to the next thing", "Bucket", plugin.tracker().current().item);
		assertEquals(Goal.Kind.GET, plugin.goal().kind);
		assertEquals(Arrays.asList(bucket), scene.items().stream().map(i -> i.item.getId()).collect(Collectors.toList()));
		// Taken, and back again.
		Ground2 back = new Ground2(scene.items().get(0).item);
		bus.post(new ItemDespawned(back.tile, back.item));
		ticks(1);
		assertTrue(scene.items().isEmpty());
		bus.post(new ItemSpawned(back.tile, back.item));
		ticks(1);
		assertEquals(1, scene.items().size());
		// Another area: the game tells anew what lies there.
		GameStateChanged loading = new GameStateChanged();
		loading.setGameState(GameState.LOADING);
		bus.post(loading);
		ticks(1);
		assertTrue(scene.items().isEmpty());
	}

	/**
	 * Something a monster drops: those monsters are outlined, not the others around; the box says whom to kill; when the thing lies on
	 * the floor it is marked and the monsters go thin; with the amount carried every mark goes.
	 */
	@Test
	public void marksWhoDropsTheThing() throws Exception
	{
		character("Made Up Hero", 7);
		int feather = TestData.GUIDE.itemIds("Feather")[0];
		net.runelite.api.NPC chicken = person(7001);
		net.runelite.api.NPC dead = person(7001);
		when(dead.isDead()).thenReturn(true);
		net.runelite.api.NPC theirs = person(7001);
		net.runelite.api.Player other = mock(net.runelite.api.Player.class);
		when(theirs.getInteracting()).thenReturn(other);
		net.runelite.api.NPC farmer = person(7003);
		standAmong(3100, 3100, farmer, dead, theirs, chicken);
		SwingUtilities.invokeAndWait(() -> plugin.loadText("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"A field\",\"at\":[3100,3100,0],\"pickups\":["
			+ "{\"item\":\"Feather\",\"quantity\":5,\"stock\":5,\"how\":\"drop\",\"from\":\"Chicken\",\"at\":[3102,3100,0]}],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}]}"));
		Line get = plugin.tracker().route.lines.get(0);
		get.prey = Arrays.asList(new Hunt.Prey("Chicken", new int[]{7001}, new int[0], true));
		Scene scene = injector.getInstance(Scene.class);
		ticks(3);
		assertEquals(Line.Kind.PICKUP, plugin.tracker().current().kind);
		assertEquals("the one to kill: not the dead one, not the one another player fights, not the farmer", Arrays.asList(chicken), scene.prey());
		assertFalse(scene.preyThin());
		assertEquals("Kill Chicken for Feather: 0 of 5", plugin.shown().words());
		assertTrue(scene.marks().contains("monsters to kill"));
		// Somebody else's feathers on the floor change nothing.
		ground(0, item(feather, net.runelite.api.TileItem.OWNERSHIP_OTHER));
		ticks(1);
		assertFalse(scene.preyThin());
		assertTrue(scene.items().isEmpty());
		// Our own: marked, the first thing to go for, and the chicken thin meanwhile.
		net.runelite.api.TileItem dropped = item(feather, net.runelite.api.TileItem.OWNERSHIP_SELF);
		when(dropped.getQuantity()).thenReturn(3);
		ground(0, dropped);
		ticks(1);
		assertTrue(scene.preyThin());
		assertEquals(Arrays.asList(chicken), scene.prey());
		assertEquals(Arrays.asList(dropped), scene.items().stream().map(i -> i.item).collect(Collectors.toList()));
		assertEquals(3, plugin.hunt().lying);
		assertEquals("Pick up Feather: 0 of 5", plugin.shown().words());
		// Picked up: back to the chicken, with the count.
		bus.post(new ItemDespawned(tileOf.get(dropped), dropped));
		bus.post(new ItemContainerChanged(InventoryID.INV, container(feather, 3)));
		ticks(1);
		assertFalse(scene.preyThin());
		assertEquals("Kill Chicken for Feather: 3 of 5", plugin.shown().words());
		// All five carried: the line is over and every mark goes.
		bus.post(new ItemContainerChanged(InventoryID.INV, container(feather, 5)));
		ticks(6);
		assertEquals(Line.Kind.STEP, plugin.tracker().current().kind);
		assertTrue("every mark goes", scene.prey().isEmpty());
		assertNull(plugin.hunt());
		assertNull(plugin.shown().hunt);
	}

	/**
	 * Where a quest of the plan starts is blue, with the quest's name, while the game lists the quest as not begun: the one who gives it
	 * and nobody else, and not in the usual colour as well. When the game lists it as started the usual mark is back.
	 */
	@Test
	public void theStartOfAQuestIsBlue() throws Exception
	{
		character("Made Up Hero", 7);
		net.runelite.api.NPC duke = person(815);
		net.runelite.api.NPC other = person(7003);
		standAmong(3209, 3222, duke, other);
		load(visit("Rune Mysteries", "1-4"));
		ticks(2);
		Starts starts = injector.getInstance(Starts.class);
		Scene scene = injector.getInstance(Scene.class);
		assertEquals("Start: Rune Mysteries", starts.word());
		assertEquals("the one who gives the quest, nobody else", Arrays.asList(duke), starts.people());
		assertTrue("our own mark for this step is the blue one", starts.present() && starts.marks(duke) && !starts.marks(other));
		assertEquals("nobody else outlines him", -1, starts.theirs());
		assertEquals(StartOverlay.WIDTH, StartOverlay.width(starts.theirs()));
		// The game lists the quest as started: the usual mark.
		doAnswer(i ->
		{
			questState[0] = 0;
			return null;
		}).when(client).runScript(any());
		ticks(2);
		assertNull(starts.word());
		assertFalse(starts.marks(duke));
		assertEquals(Arrays.asList(duke), scene.people());
	}

	/** From the journey on, and beside Quest Helper's own mark: there ours is wider than its outline, which then lies inside ours. */
	@Test
	public void theStartIsBlueOnTheJourneyAndBesideQuestHelper() throws Exception
	{
		install("Quest Helper");
		character("Made Up Hero", 7);
		net.runelite.api.NPC duke = person(815);
		standAmong(3100, 3100, duke);
		SwingUtilities.invokeAndWait(() -> plugin.loadText("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3209,3222,1],\"travel\":\"Lumbridge Teleport\","
			+ "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}]}"));
		ticks(2);
		Starts starts = injector.getInstance(Starts.class);
		assertEquals(Line.Kind.TRAVEL, plugin.tracker().current().kind);
		assertEquals("Start: Rune Mysteries", starts.word());
		assertEquals(Arrays.asList(duke), starts.people());
		assertFalse("the present line is the journey", starts.present());
		ticks(Conductor.SETTLE + 4);
		questHelperSays("Rune Mysteries");
		ticks(6);
		assertTrue(plugin.shown().lead.helper);
		assertEquals("still marked, beside Quest Helper's own mark", Arrays.asList(duke), starts.people());
		assertEquals("Quest Helper's outline is 4 wide unless the player chose otherwise", 4, starts.theirs());
		assertEquals(4 + StartOverlay.AROUND, StartOverlay.width(starts.theirs()));
		general.put("outlineThickness", "6");
		ticks(1);
		assertEquals(6 + StartOverlay.AROUND, StartOverlay.width(starts.theirs()));
	}

	/** What we said last to Shortest Path about its settings. */
	private Map<?, ?> lastLook()
	{
		return (Map<?, ?>) sent.stream().filter(m -> m.getNamespace().equals("shortestpath") && m.getName().equals("path") && m.getData().containsKey("config")).reduce((a, b) -> b).get().getData().get("config");
	}

	/**
	 * Our own path is a line in our own colour. That is said to Shortest Path with the path and held there in memory only: nothing is
	 * written into its settings (onlyOurOwnSettings checks that after every test). Another colour is said at once, without a new path;
	 * switched off, the path looks the way the player chose in Shortest Path.
	 */
	@Test
	public void ourPathIsALineInOurColour() throws Exception
	{
		install("Shortest Path");
		load(visit("Rune Mysteries", "1-4"));
		ticks(3);
		assertEquals(new java.awt.Color(255, 140, 0), ((Map<?, ?>) lastPath().get("config")).get("colourPath"));
		assertEquals("Lines", ((Map<?, ?>) lastPath().get("config")).get("pathStyle"));
		int paths = sent("shortestpath", "path").size();
		when(config.pathColour()).thenReturn(java.awt.Color.MAGENTA);
		ticks(1);
		assertEquals("no new path", paths, sent("shortestpath", "path").size());
		assertEquals(java.awt.Color.MAGENTA, lastLook().get("colourPath"));
		when(config.pathLook()).thenReturn(false);
		ticks(1);
		assertEquals("no new path", paths, sent("shortestpath", "path").size());
		assertFalse(lastLook().containsKey("colourPath"));
		assertFalse(lastLook().containsKey("pathStyle"));
	}

	/**
	 * The path that Quest Helper asks for itself looks like ours while the plan is on that quest. Between two of its steps Quest Helper
	 * clears the path, and Shortest Path forgets with it what it was told: it is said again.
	 */
	@Test
	public void questHelpersOwnPathLooksLikeOurs() throws Exception
	{
		install("Quest Helper", "Shortest Path");
		general.put("useShortestPath", "true");
		load(visit("Rune Mysteries", "1-4"));
		ticks(Conductor.SETTLE + 4);
		questHelperSays("Rune Mysteries");
		ticks(6);
		assertTrue(plugin.shown().lead.helper);
		assertEquals(new java.awt.Color(255, 140, 0), lastLook().get("colourPath"));
		assertEquals("Lines", lastLook().get("pathStyle"));
		int before = sent.size();
		bus.post(new PluginMessage("shortestpath", "clear"));
		ticks(2);
		assertTrue("said again after Quest Helper cleared the path", sent.subList(before + 1, sent.size()).stream()
			.anyMatch(m -> settingsOnly(m) && ((Map<?, ?>) m.getData().get("config")).containsKey("colourPath")));
		// The player takes the look away: Quest Helper's path is as the player chose in Shortest Path.
		when(config.pathLook()).thenReturn(false);
		ticks(1);
		assertFalse(lastLook().containsKey("colourPath"));
	}

	/**
	 * While the plan gets something, our path leads there. A Quest Helper that still has a quest open, and is set to draw its own way,
	 * puts its path over ours, or takes ours away as it closes. Ours is drawn again, and the two do not take turns.
	 */
	@Test
	public void ourPathWinsWhileThePlanDoesSomethingElse() throws Exception
	{
		install("Quest Helper", "Shortest Path");
		general.put("useShortestPath", "true");
		character("Made Up Hero", 7);
		standAmong(3100, 3100);
		SwingUtilities.invokeAndWait(() -> plugin.loadText("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3210,3222,0],\"travel\":\"Lumbridge teleport\",\"pickups\":["
			+ "{\"item\":\"Feather\",\"quantity\":5,\"stock\":5,\"how\":\"shop\",\"from\":\"A shop\",\"at\":[3130,3100,0]}],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}]}"));
		ticks(Conductor.SETTLE + 3);
		WorldPoint shop = new WorldPoint(3130, 3100, 0);
		assertEquals("our path goes to the shop", shop, targets().get(targets().size() - 1));
		int ours = targets().size();
		// Quest Helper's own path, for the quest that it still has open.
		Map<String, Object> theirs = new HashMap<>();
		theirs.put("start", new WorldPoint(3100, 3100, 0));
		theirs.put("target", new WorldPoint(3000, 3000, 0));
		bus.post(new PluginMessage("shortestpath", "path", theirs));
		ticks(4);
		assertEquals("ours again, one time", ours + 2, targets().size());
		assertEquals(shop, targets().get(targets().size() - 1));
		// It keeps at it: ours comes back, but not at every turn.
		int before = targets().size();
		for (int i = 0; i < 4; i++)
		{
			bus.post(new PluginMessage("shortestpath", "path", theirs));
			ticks(1);
		}
		long again = targets().stream().skip(before).filter(shop::equals).count();
		assertTrue("drawn again " + again + " times in four ticks", again <= 1);
		ticks(10);
		assertEquals("and ours has the last word", shop, targets().get(targets().size() - 1));
		// As it closes, Quest Helper takes the path away.
		before = targets().size();
		bus.post(new PluginMessage("shortestpath", "clear"));
		ticks(10);
		assertEquals("drawn again", before + 1, targets().size());
		assertEquals(shop, targets().get(targets().size() - 1));
		general.clear();
	}

	private static net.runelite.api.NPC person(int id)
	{
		net.runelite.api.NPC n = mock(net.runelite.api.NPC.class);
		when(n.getId()).thenReturn(id);
		when(n.getLocalLocation()).thenReturn(new net.runelite.api.coords.LocalPoint(52 * 128 + 64, 50 * 128 + 64, net.runelite.api.WorldView.TOPLEVEL));
		return n;
	}

	/** Stand there, with these people around. */
	private void standAmong(int x, int y, net.runelite.api.NPC... people)
	{
		standAt(x, y);
		net.runelite.api.IndexedObjectSet all = mock(net.runelite.api.IndexedObjectSet.class);
		when(all.iterator()).thenAnswer(i -> Arrays.asList(people).iterator());
		when(client.getTopLevelWorldView().npcs()).thenReturn(all);
	}

	/**
	 * Something to buy comes before the step it is for: the path goes to the shop, its keepers are marked, and nothing of the step after it
	 * shows on the maps or in the path until the amount is carried. Then all of that appears by itself, and goes again when the items are dropped.
	 */
	@Test
	public void leadsToTheShopBeforeTheStepItIsFor() throws Exception
	{
		install("Shortest Path");
		character("Made Up Hero", 7);
		int feather = TestData.GUIDE.itemIds("Feather")[0];
		net.runelite.api.NPC keeper = person(7001);
		net.runelite.api.NPC assistant = person(7002);
		net.runelite.api.NPC other = person(7003);
		standAmong(3100, 3100, keeper, assistant, other);
		SwingUtilities.invokeAndWait(() -> plugin.loadText("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3210,3222,0],\"travel\":\"Lumbridge teleport\",\"pickups\":["
			+ "{\"item\":\"Feather\",\"quantity\":5,\"stock\":5,\"how\":\"shop\",\"from\":\"A shop\",\"at\":[3130,3100,0]}],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}]}"));
		Guide.Shop shop = new Guide.Shop();
		shop.npcs = new int[]{7001, 7002};
		shop.objects = new int[0];
		shop.option = "Trade";
		plugin.tracker().route.lines.get(1).seller = shop;
		Scene scene = injector.getInstance(Scene.class);
		ticks(3);
		assertEquals(Line.Kind.TRAVEL, plugin.tracker().current().kind);
		assertTrue(plugin.goal().holds);
		assertEquals("the path goes to the shop, not to the quest", new WorldPoint(3130, 3100, 0), targets().get(targets().size() - 1));
		assertTrue("no sign of the quest step on the maps", plugin.ahead().signs.isEmpty() && plugin.ahead().legs.isEmpty());
		assertTrue(plugin.marked().same(new Spot(3130, 3100, 0)));
		assertEquals("the keeper and the assistant, nobody else", Arrays.asList(keeper, assistant), scene.people());
		// At the shop: the journey is over, the path goes away, the sellers stay marked.
		standAmong(3128, 3100, keeper, assistant, other);
		int asked = targets().size();
		int cleared = sent("shortestpath", "clear").size();
		ticks(3);
		assertEquals(Line.Kind.PICKUP, plugin.tracker().current().kind);
		assertTrue(plugin.goal().there && plugin.goal().holds);
		assertEquals("no new path", asked, targets().size());
		assertTrue("and the old one is gone", sent("shortestpath", "clear").size() > cleared);
		assertEquals(2, scene.people().size());
		assertTrue(plugin.ahead().signs.isEmpty());
		assertEquals("Choose Trade.", plugin.goal().note);
		// Bought: the way to the step shows by itself, and the sellers are no longer marked.
		bus.post(new ItemContainerChanged(InventoryID.INV, container(feather, 5)));
		// Two ticks to see it, and some for the ways with and without a teleport, which nobody answers here.
		ticks(6);
		assertEquals(Line.Kind.STEP, plugin.tracker().current().kind);
		assertFalse(plugin.goal().holds);
		assertTrue(scene.people().isEmpty());
		assertEquals(asked + 1, targets().size());
		Spot step = plugin.tracker().current().spot;
		assertEquals(new WorldPoint(step.x, step.y, step.plane), targets().get(asked));
		assertFalse("the next steps are on the maps again", plugin.ahead().signs.isEmpty());
		// Dropped again before leaving: back to the shop, and the path to the step goes.
		bus.post(new ItemContainerChanged(InventoryID.INV, container(feather, 1)));
		ticks(3);
		assertEquals(Line.Kind.PICKUP, plugin.tracker().current().kind);
		assertTrue(plugin.goal().holds);
		assertEquals(4, plugin.goal().more);
		assertEquals(2, scene.people().size());
		assertTrue(plugin.ahead().signs.isEmpty());
		// The switch for people in the world is the one that hides them: the overlay asks it, the scene only finds them.
		// While the route waits nothing of ours shows.
		assertTrue(plugin.shown().goal.holds);
	}

	/** The box says how many coins the coming fare and purchase take; in the open bank the coins are a row to take out until enough are carried. */
	@Test
	public void saysWhichCoinsToTake() throws Exception
	{
		character("Made Up Hero", 7);
		standAt(3100, 3100);
		SwingUtilities.invokeAndWait(() -> plugin.loadText("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3210,3222,0],\"travel\":\"Ship\","
			+ "\"pay\":[{\"what\":\"Ship to Karamja\",\"coins\":30,\"kind\":\"fare\"}],\"pickups\":[{\"item\":\"Feather\",\"quantity\":5,\"stock\":5,\"how\":\"shop\",\"price\":2,\"from\":\"A shop\",\"at\":[3130,3100,0]}],"
			+ "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}]}"));
		ticks(3);
		// 5 feathers at 2 and one coin more for the rise, and the ship: 41, said as a round figure.
		assertEquals("Take about 50 coins: Ship to Karamja, 5 Feather. What your bank holds is not known: open it once.", plugin.shown().coins);
		assertFalse(plugin.shown().coinsQuiet);
		BankList list = injector.getInstance(BankList.class);
		openBank(container(ItemID.COINS, 1000));
		ticks(2);
		assertEquals("Take about 50 coins: Ship to Karamja, 5 Feather.", plugin.shown().coins);
		BankList.Row row = list.mark(ItemID.COINS);
		assertNotNull("the coins are marked in the bank", row);
		assertEquals(50, row.left);
		assertTrue(row.about);
		bus.post(new ItemContainerChanged(InventoryID.INV, container(ItemID.COINS, 20)));
		ticks(2);
		assertEquals("Take about 30 more coins: Ship to Karamja, 5 Feather.", plugin.shown().coins);
		assertEquals(30, list.mark(ItemID.COINS).left);
		bus.post(new ItemContainerChanged(InventoryID.INV, container(ItemID.COINS, 60)));
		ticks(2);
		assertNull("enough with you: no mark", list.mark(ItemID.COINS));
		assertTrue("and only a quiet word, since the bank is open", plugin.shown().coinsQuiet);
		assertEquals("Coins ready: about 50 for Ship to Karamja, 5 Feather.", plugin.shown().coins);
		// The switch takes both away.
		bus.post(new ItemContainerChanged(InventoryID.INV, container(ItemID.COINS, 20)));
		when(config.coins()).thenReturn(false);
		ticks(2);
		assertNull(plugin.shown().coins);
		assertNull(list.mark(ItemID.COINS));
	}

	/** Something that the plan puts away is kept: closing the bank with everything taken goes on all the same, and not before that. */
	@Test
	public void closingTheBankEndsTheBankVisit() throws Exception
	{
		character("Made Up Hero", 7);
		int feather = TestData.GUIDE.itemIds("Feather")[0];
		int rope = TestData.GUIDE.itemIds("Rope")[0];
		standAt(3093, 3243);
		SwingUtilities.invokeAndWait(() -> plugin.loadText("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Draynor\",\"at\":[3093,3243,0],"
			+ "\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\",\"take\":[{\"item\":\"Feather\",\"quantity\":5,\"stop\":1}],\"put\":[{\"item\":\"Rope\",\"quantity\":1}]}],"
			+ "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}]}"));
		Line bank = plugin.tracker().current();
		assertEquals(Line.Kind.BANK, bank.kind);
		ItemContainer pack = container(rope, 1);
		when(client.getItemContainer(InventoryID.INV)).thenReturn(pack);
		bus.post(new ItemContainerChanged(InventoryID.INV, pack));
		openBank(container(feather, 5));
		ticks(3);
		when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(null);
		ticks(6);
		assertSame("closed without the feathers", bank, plugin.tracker().current());
		openBank(container(feather, 5));
		ticks(1);
		ItemContainer both = container(rope, 1, feather, 5);
		when(client.getItemContainer(InventoryID.INV)).thenReturn(both);
		bus.post(new ItemContainerChanged(InventoryID.INV, both));
		openBank(container());
		ticks(4);
		assertSame("the bank is still open", bank, plugin.tracker().current());
		when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(null);
		ticks(1);
		assertNotSame("closed: on to the quest", bank, plugin.tracker().current());
		assertEquals("Rune Mysteries", plugin.tracker().current().title);
	}

	/** What is in the bank is taken out, not bought: the path leads to the nearest bank, and the shop is no goal. */
	@Test
	public void leadsToTheBankForWhatLiesThere() throws Exception
	{
		install("Shortest Path");
		character("Made Up Hero", 7);
		int feather = TestData.GUIDE.itemIds("Feather")[0];
		standAt(3100, 3100);
		// A stop without a bank beside it: the feathers are needed there, so they are fetched from the bank now.
		String route = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"PLACE\",\"at\":AT,\"travel\":\"Lumbridge teleport\",\"pickups\":["
			+ "{\"item\":\"Feather\",\"quantity\":5,\"stock\":5,\"how\":\"shop\",\"price\":2,\"from\":\"A shop\",\"at\":[3130,3100,0]}],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}]}";
		SwingUtilities.invokeAndWait(() -> plugin.loadText(route.replace("PLACE", "A field").replace("AT", "[3160,3300,0]")));
		openBank(container(feather, 5));
		when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(null);
		// Some ticks for the ways with and without a teleport, which nobody answers here.
		ticks(8);
		Banks.Bank bank = injector.getInstance(Banks.class).nearest(new Spot(3100, 3100, 0));
		assertNotNull("the plugin knows the banks", bank);
		assertEquals(Goal.Kind.BANK, plugin.goal().kind);
		assertTrue(plugin.goal().holds);
		assertTrue(plugin.goal().spot.same(bank.at));
		assertEquals(new WorldPoint(bank.at.x, bank.at.y, bank.at.plane), targets().get(targets().size() - 1));
		assertNull("nothing to pay for what is there", plugin.shown().coins);
		// On the way to a stop with a bank beside it, they are taken out there: said, and nothing is held.
		SwingUtilities.invokeAndWait(() -> plugin.loadText(route.replace("PLACE", "Lumbridge").replace("AT", "[3210,3222,0]")));
		ticks(4);
		assertEquals(Goal.Kind.BANK, plugin.goal().kind);
		assertFalse(plugin.goal().holds);
		assertEquals("Feather is in your bank. Take 5 out at the bank in Lumbridge.", plugin.goal().note);
		assertEquals("the box keeps the journey's own words", plugin.shown().text, plugin.shown().words());
	}

	/** Something made with a person, without a place in the route: the one in sight is the goal and gets the mark, until the made thing is carried. */
	@Test
	public void leadsToWhereAThingIsMadeWhenTheRouteGivesNoPlace() throws Exception
	{
		install("Shortest Path");
		character("Made Up Hero", 7);
		int feather = TestData.GUIDE.itemIds("Feather")[0];
		net.runelite.api.NPC dyer = person(7001);
		net.runelite.api.NPC other = person(7003);
		standAmong(3100, 3100, dyer, other);
		SwingUtilities.invokeAndWait(() -> plugin.loadText("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Here\",\"at\":[3100,3100,0],\"pickups\":["
			+ "{\"item\":\"Feather\",\"stock\":1,\"how\":\"make\",\"from\":\"Dyer\",\"uses\":[{\"item\":\"Rope\"}]}],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}]}"));
		Line make = plugin.tracker().route.lines.get(0);
		assertEquals("Make first", make.title);
		ticks(2);
		assertFalse("nobody of that kind is known: the box says how, and nothing is held back", plugin.goal().holds);
		assertEquals("a place the plugin does not know: as the route has it, with what it takes", "Make a Feather at: Dyer. You need: Rope.", make.text);
		assertNull(plugin.goal().note);
		Guide.Shop kind = new Guide.Shop();
		kind.npcs = new int[]{7001};
		kind.objects = new int[0];
		kind.option = "Talk-to";
		make.seller = kind;
		Scene scene = injector.getInstance(Scene.class);
		Spot at = scene.nearest(kind, new Spot(3100, 3100, 0));
		assertNotNull("the dyer is in sight", at);
		ticks(8);
		assertTrue(make == plugin.goal().get);
		assertTrue(plugin.goal().holds);
		assertTrue(plugin.goal().place.same(at));
		assertEquals("the dyer, nobody else", Arrays.asList(dyer), scene.people());
		assertTrue("the way leads there, unless the player stands there already", plugin.goal().there || targets().contains(new WorldPoint(at.x, at.y, at.plane)));
		assertTrue(plugin.ahead().signs.isEmpty());
		assertEquals(Arrays.asList("Feather", "Rope"), plugin.shown().needs.stream().map(n -> n.name).collect(Collectors.toList()));
		// Made: the line is over by itself, and the mark goes.
		bus.post(new ItemContainerChanged(InventoryID.INV, container(feather, 1)));
		ticks(6);
		assertEquals(Line.Kind.STEP, plugin.tracker().current().kind);
		assertFalse(plugin.goal().holds);
		assertTrue(scene.people().isEmpty());
	}

	/**
	 * While something is still to buy, the person of the step after it keeps a thin grey outline when the player is near: an outline is not
	 * a way, and nothing else of that step shows. The seller is the present target. Once it is bought, that person is the present target.
	 */
	@Test
	public void theNextPersonStaysGreyWhileSomethingIsToBuy() throws Exception
	{
		install("Shortest Path");
		character("Made Up Hero", 7);
		// The quest is begun: where a quest starts that is not begun, the person is blue, not grey.
		doAnswer(i ->
		{
			questState[0] = 0;
			return null;
		}).when(client).runScript(any());
		int feather = TestData.GUIDE.itemIds("Feather")[0];
		net.runelite.api.NPC keeper = person(7001);
		net.runelite.api.NPC duke = person(TestData.GUIDE.quest("Rune Mysteries").step(1).npcs[0]);
		standAmong(3128, 3100, keeper, duke);
		SwingUtilities.invokeAndWait(() -> plugin.loadText("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3210,3222,0],\"travel\":\"Lumbridge teleport\",\"pickups\":["
			+ "{\"item\":\"Feather\",\"quantity\":5,\"stock\":5,\"how\":\"shop\",\"from\":\"A shop\",\"at\":[3130,3100,0]}],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}]}"));
		Guide.Shop shop = new Guide.Shop();
		shop.npcs = new int[]{7001};
		shop.objects = new int[0];
		plugin.tracker().route.lines.get(1).seller = shop;
		// The game tells who is there.
		bus.post(new net.runelite.api.events.NpcSpawned(keeper));
		bus.post(new net.runelite.api.events.NpcSpawned(duke));
		Scene scene = injector.getInstance(Scene.class);
		Marks marks = injector.getInstance(Marks.class);
		ticks(3);
		assertTrue(plugin.goal().holds);
		assertEquals("the seller is the present target", Arrays.asList(keeper), scene.people());
		assertEquals("the person of the step after it: thin and grey", Arrays.asList(duke), marks.coming().stream().map(s -> s.person).collect(Collectors.toList()));
		assertTrue("nothing else of that step: no sign and no walk on the maps", plugin.ahead().signs.isEmpty() && plugin.ahead().legs.isEmpty());
		assertTrue(marks.now().isEmpty());
		// Bought: that person is the present target now, so no longer a coming one.
		bus.post(new ItemContainerChanged(InventoryID.INV, container(feather, 5)));
		ticks(6);
		assertFalse(plugin.goal().holds);
		assertEquals(Arrays.asList(duke), scene.people());
		assertTrue(marks.coming().stream().noneMatch(s -> s.person == duke || s.person == keeper));
		// Another route, without that step: nothing of it stays.
		SwingUtilities.invokeAndWait(() -> plugin.loadText(text(visit("Rune Mysteries", "2-4"))));
		ticks(2);
		assertTrue(marks.coming().stream().noneMatch(s -> s.person == duke));
	}

	private static final String BY_SHIP = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[%s{\"n\":2,\"place\":\"Musa Point\",\"at\":[2952,3150,0],"
		+ "\"travel\":\"Ship: Port Sarim - Musa Point\",\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"2-4\"}]}]}";

	private static net.runelite.api.NPC person(int id, String name)
	{
		net.runelite.api.NPC n = person(id);
		when(n.getName()).thenReturn(name);
		return n;
	}

	private static List<net.runelite.api.NPC> people(List<Marks.Seen> seen)
	{
		return seen.stream().map(s -> s.person).filter(java.util.Objects::nonNull).collect(Collectors.toList());
	}

	/**
	 * A journey by ship without Shortest Path: the captain is found by the route's own words, whatever number the game gives him. Thin
	 * and grey while the ship comes later, the present target with what to choose once it is the journey to make. Nobody else of the crew
	 * that the words do not name, and on the other side nobody of that journey.
	 */
	@Test
	public void theOneToTravelWithIsMarked() throws Exception
	{
		character("Made Up Hero", 7);
		net.runelite.api.NPC tobias = person(99001, "Captain Tobias");
		net.runelite.api.NPC cook = person(99002, "Cook");
		standAmong(3027, 3217, tobias, cook);
		SwingUtilities.invokeAndWait(() -> plugin.loadText(String.format(BY_SHIP, "{\"n\":1,\"place\":\"Port Sarim\",\"at\":[3027,3217,0],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]},")));
		bus.post(new net.runelite.api.events.NpcSpawned(tobias));
		bus.post(new net.runelite.api.events.NpcSpawned(cook));
		Marks marks = injector.getInstance(Marks.class);
		ticks(3);
		assertEquals(Line.Kind.STEP, plugin.tracker().current().kind);
		assertTrue(marks.now().isEmpty());
		assertEquals("the ship comes later: thin and grey", Arrays.asList(tobias), people(marks.coming()));
		plugin.tracker().done();
		ticks(3);
		assertEquals(Line.Kind.TRAVEL, plugin.tracker().current().kind);
		assertEquals("the one to travel with now", Arrays.asList(tobias), people(marks.now()));
		assertEquals("Captain Tobias: Musa Point", marks.now().get(0).mark.ride);
		assertTrue(people(marks.coming()).stream().noneMatch(n -> n == tobias));
		// On the other side: the one who sails back is not for this journey.
		net.runelite.api.NPC officer = person(14985, "Customs officer");
		bus.post(new net.runelite.api.events.NpcDespawned(tobias));
		bus.post(new net.runelite.api.events.NpcDespawned(cook));
		standAmong(2954, 3146, officer);
		bus.post(new net.runelite.api.events.NpcSpawned(officer));
		ticks(3);
		assertTrue(people(marks.now()).isEmpty());
		assertTrue(people(marks.coming()).stream().noneMatch(n -> n == officer));
	}

	/** With Shortest Path: until it has told the way, the route's own words; then what it tells, with what to choose. A way without the ship marks nobody. */
	@Test
	public void shortestPathSaysWhoToTravelWith() throws Exception
	{
		install("Shortest Path");
		character("Made Up Hero", 7);
		net.runelite.api.NPC tobias = person(14979, "Captain Tobias");
		standAmong(3027, 3217, tobias);
		SwingUtilities.invokeAndWait(() -> plugin.loadText(String.format(BY_SHIP, "")));
		bus.post(new net.runelite.api.events.NpcSpawned(tobias));
		Marks marks = injector.getInstance(Marks.class);
		ticks(2);
		assertEquals(Line.Kind.TRAVEL, plugin.tracker().current().kind);
		assertFalse(plugin.trip().told());
		assertEquals("not told yet: by the route's own words", Arrays.asList(tobias), people(marks.now()));
		WorldPoint here = new WorldPoint(3027, 3217, 0);
		WorldPoint quay = new WorldPoint(3029, 3217, 0);
		WorldPoint deck = new WorldPoint(2956, 3146, 0);
		List<Map<String, Object>> asked = trips();
		assertFalse(asked.isEmpty());
		tripAnswer(asked.get(asked.size() - 1), "TARGET_REACHED", true, Arrays.asList(here, quay, deck, new WorldPoint(2952, 3150, 0)), hop(quay, deck, "Musa Point Captain Tobias 14979", "Musa Point"));
		ticks(2);
		assertTrue(plugin.trip().told());
		assertEquals(Arrays.asList(tobias), people(marks.now()));
		assertEquals("Captain Tobias: Musa Point", marks.now().get(0).mark.ride);
	}

	/** An item with the tile it was put on. */
	private class Ground2
	{
		final net.runelite.api.TileItem item;
		final net.runelite.api.Tile tile;

		Ground2(net.runelite.api.TileItem item)
		{
			this.item = item;
			this.tile = tileOf.get(item);
		}
	}

	private final Map<net.runelite.api.TileItem, net.runelite.api.Tile> tileOf = new HashMap<>();

	private static net.runelite.api.TileItem item(int id, int owner)
	{
		net.runelite.api.TileItem i = mock(net.runelite.api.TileItem.class);
		when(i.getId()).thenReturn(id);
		when(i.getOwnership()).thenReturn(owner);
		return i;
	}

	/** Puts items on one tile, as the game tells it. */
	private void ground(int floor, net.runelite.api.TileItem... on)
	{
		net.runelite.api.Tile t = mock(net.runelite.api.Tile.class);
		net.runelite.api.ItemLayer layer = mock(net.runelite.api.ItemLayer.class);
		when(t.getItemLayer()).thenReturn(layer);
		when(t.getWorldLocation()).thenReturn(new WorldPoint(3200, 3200, floor));
		for (net.runelite.api.TileItem i : on)
		{
			tileOf.put(i, t);
			bus.post(new ItemSpawned(t, i));
		}
	}

	@Test
	public void copiesTheAccount() throws Exception
	{
		character("Made Up Hero", 7);
		numbers.put(176, 2); // Dragon Slayer I
		numbers.put(-VarbitID.ATJUN_EASY_BANANA, 4);
		numbers.put(-VarbitID.ATJUN_EASY_SWING, 1);
		numbers.put(VarPlayerID.ARDOUNGE_ACHIEVEMENT_DIARY, 1 | 1 << 31);
		numbers.put(-VarbitID.LUMBRIDGE_EASY_REWARD, 1);
		numbers.put(-VarbitID.FAIRY2_QUEENCURE_QUEST, 40);
		numbers.put(-VarbitID.RUNE_POUCH_TYPE_1, 1);
		numbers.put(-VarbitID.RUNE_POUCH_QUANTITY_1, 500);
		EnumComposition runes = mock(EnumComposition.class);
		when(runes.getIntValue(1)).thenReturn(556);
		when(client.getEnum(EnumID.RUNEPOUCH_RUNE)).thenReturn(runes);
		ItemContainer bag = container(1001, 1, 1001, 1, 1002, 5, -1, 0);
		when(client.getItemContainer(InventoryID.INV)).thenReturn(bag);
		assertNull("too early", plugin.account());
		ticks(3);
		assertTrue("nobody knows where", copy().get("position").isJsonNull());
		standAt(3222, 3218);
		assertEquals("{\"x\":3222,\"y\":3218,\"plane\":0,\"exact\":true}", copy().get("position").toString());
		standAt(1900, 7050);
		assertFalse("in a house", copy().getAsJsonObject("position").get("exact").getAsBoolean());
		standAt(3222, 3218);

		JsonObject none = copy();
		assertTrue(none.getAsJsonObject("items").get("bank").isJsonNull());
		assertTrue("not sent by the game", none.getAsJsonObject("items").get("equipment").isJsonNull());
		assertEquals("[[1001,7]]", none.getAsJsonObject("items").get("inventory").toString());
		assertEquals("{\"Rune pouch\":[[556,500]]}", none.getAsJsonObject("items").get("other").toString());
		assertEquals("{\"name\":\"Made Up Hero\",\"type\":\"NORMAL\",\"members\":true,\"worldTypes\":[\"MEMBERS\",\"HARDCORE_MAIN\"],\"hardcoreWorld\":true}", none.get("account").toString());
		assertEquals("FINISHED", none.getAsJsonObject("quests").get("COOKS_ASSISTANT").getAsString());
		assertEquals("IN_PROGRESS", none.getAsJsonObject("quests").get("DRAGON_SLAYER_I").getAsString());
		assertEquals(2, none.getAsJsonObject("questProgress").get("DRAGON_SLAYER_I").getAsInt());
		assertFalse("only quests in progress", none.getAsJsonObject("questProgress").has("COOKS_ASSISTANT"));
		JsonObject tasks = none.getAsJsonObject("diaries").getAsJsonObject("tasks");
		assertEquals(492, tasks.size());
		assertFalse("4 of 5 bananas", tasks.get("KE1").getAsBoolean());
		assertTrue(tasks.get("KE2").getAsBoolean());
		assertTrue(tasks.get("RE1").getAsBoolean());
		assertFalse(tasks.get("RE2").getAsBoolean());
		assertTrue("the last bit", tasks.get("RH6").getAsBoolean());
		assertEquals(48, none.getAsJsonObject("diaries").getAsJsonObject("claimed").size());
		assertTrue(none.getAsJsonObject("diaries").getAsJsonObject("claimed").get("Lumbridge & Draynor Easy").getAsBoolean());
		assertTrue(none.getAsJsonObject("vars").get("fairyRings").getAsBoolean());

		// Closed: the game empties the container, but that is not an empty bank.
		when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(null);
		bus.post(new ItemContainerChanged(InventoryID.BANK, container()));
		assertTrue(copy().getAsJsonObject("items").get("bank").isJsonNull());
		openBank(container());
		assertEquals("an empty bank", "[]", copy().getAsJsonObject("items").getAsJsonObject("bank").get("items").toString());
		// A placeholder, a filler, a note, a worn form and a full stack.
		openBank(container(995, Integer.MAX_VALUE, 995, 5, 1004, 0, 1002, 3, 1003, 1, ItemID.BANK_FILLER, 1, 999999, 2));
		JsonObject full = copy();
		assertEquals("[[995,2147483647],[1001,4],[999999,2]]", full.getAsJsonObject("items").getAsJsonObject("bank").get("items").toString());
		assertEquals("Z", full.getAsJsonObject("items").getAsJsonObject("bank").get("seenAt").getAsString().replaceAll(".*(.)$", "$1"));

		File example = new File("../test/account-example.json");
		if (example.exists())
		{
			sameShape("", new Gson().fromJson(new String(java.nio.file.Files.readAllBytes(example.toPath()), java.nio.charset.StandardCharsets.UTF_8), JsonObject.class), full);
		}
		// For the planner's own tests: real items, some of them noted, and one that does not exist.
		openBank(container(995, 25310, 1351, 1, 1352, 3, 954, 2, 8778, 9, 1944, 0, 999999, 4));
		ItemContainer carried = container(1351, 1, 590, 1, 995, 150);
		ItemContainer worn = container(1277, 1, 1171, 1);
		when(client.getItemContainer(InventoryID.INV)).thenReturn(carried);
		when(client.getItemContainer(InventoryID.WORN)).thenReturn(worn);
		File out = new File(System.getProperty("pictures"), "account.json");
		out.getParentFile().mkdirs();
		java.nio.file.Files.write(out.toPath(), plugin.account().text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
		assertLogged("bank 5 items");
		assertTrue("the name is in the log", logged().stream().noneMatch(m -> m.contains("Hero") || m.contains("999999")));
	}

	/** Every quest that has a number in the plugin: in progress, the copy has that number, read from the place the plugin's data names. */
	@Test
	public void copiesTheNumberOfEveryQuestInProgress() throws Exception
	{
		character("Made Up Hero", 7);
		doAnswer(i ->
		{
			questState[0] = 0;
			return null;
		}).when(client).runScript(any());
		java.util.Set<String> inTheGame = Arrays.stream(Quest.values()).map(Enum::name).collect(Collectors.toSet());
		Map<String, Integer> expected = new HashMap<>();
		List<String> none = new ArrayList<>();
		List<String> strange = new ArrayList<>();
		for (Guide.Quest q : TestData.GUIDE.quests())
		{
			if (q.varbit == null && q.varp == null)
			{
				none.add(q.name);
				continue;
			}
			if (q.id == null || !inTheGame.contains(q.id))
			{
				strange.add(q.name);
				continue;
			}
			// A different value in nearly every place, so that a number read from the wrong one shows.
			int value = q.varbit != null ? 3 + q.varbit % 97 : 103 + q.varp % 89;
			numbers.put(q.varbit != null ? -q.varbit : q.varp, value);
			expected.put(q.id, value);
		}
		ticks(3);
		JsonObject progress = copy().getAsJsonObject("questProgress");
		assertEquals(expected.keySet(), progress.keySet());
		expected.forEach((id, value) -> assertEquals(id, value.intValue(), progress.get(id).getAsInt()));
		none.sort(null);
		assertEquals("no number of the game that we know", Arrays.asList("Into the Tombs", "Learning the Ropes", "The Frozen Door"), none);
		assertEquals("a quest that this RuneLite does not know cannot be asked about", new ArrayList<String>(), strange);
		// Only quests in progress: a finished or unstarted one says nothing, whatever its number is.
		doAnswer(i ->
		{
			int id = i.getArgument(1);
			questState[0] = id == Quest.DRAGON_SLAYER_I.getId() ? 0 : id % 2 == 0 ? 2 : 1;
			return null;
		}).when(client).runScript(any());
		assertEquals("[DRAGON_SLAYER_I]", copy().getAsJsonObject("questProgress").keySet().toString());
		// The further signs of a quest in progress go along, and none of a quest that is not.
		JsonObject signs = copy().getAsJsonObject("questSigns");
		assertTrue(signs.getAsJsonObject("varbit").has("1832"));
		assertFalse("Monkey Madness I is not in progress", signs.getAsJsonObject("varbit").has("121"));
	}

	/** Every field of the example is in the real export, with the same kind of value. */
	private static void sameShape(String path, JsonObject example, JsonObject real)
	{
		if (!path.equals(".questProgress"))
		{
			example.entrySet().forEach(e ->
			{
				assertTrue("missing: " + path + "." + e.getKey(), real.has(e.getKey()));
				assertEquals(path + "." + e.getKey(), kind(e.getValue()), real.get(e.getKey()).isJsonNull() ? kind(e.getValue()) : kind(real.get(e.getKey())));
				if (e.getValue().isJsonObject())
				{
					sameShape(path + "." + e.getKey(), e.getValue().getAsJsonObject(), real.getAsJsonObject(e.getKey()));
				}
			});
		}
		if (path.isEmpty() || path.equals(".account") || path.equals(".items") || path.equals(".vars") || path.equals(".quests") || path.equals(".skills"))
		{
			assertEquals("fields of " + path, example.keySet(), real.keySet());
		}
	}

	private static String kind(JsonElement e)
	{
		return e.isJsonObject() ? "object" : e.isJsonArray() ? "list" : e.isJsonNull() ? "nothing" : e.getAsJsonPrimitive().isBoolean() ? "yes or no" : e.getAsJsonPrimitive().isNumber() ? "number" : "text";
	}

	@Test
	public void neverGivesOneCharacterTheBankOfAnother() throws Exception
	{
		character("Made Up Hero", 7);
		ticks(3);
		openBank(container(995, 10));
		assertFalse(copy().getAsJsonObject("items").get("bank").isJsonNull());
		// A world hop keeps it.
		bus.post(state(GameState.HOPPING));
		bus.post(state(GameState.LOGGED_IN));
		assertNull("wait after the hop", plugin.account());
		ticks(3);
		assertFalse(copy().getAsJsonObject("items").get("bank").isJsonNull());
		// The same account on a normal world is another character.
		when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS));
		assertTrue(copy().getAsJsonObject("items").get("bank").isJsonNull());
		openBank(container(995, 10));
		bus.post(state(GameState.LOGIN_SCREEN));
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		assertNull("not signed in", plugin.account());
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		character("Someone Else", 8);
		when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS));
		ticks(3);
		JsonObject other = copy();
		assertEquals("Someone Else", other.getAsJsonObject("account").get("name").getAsString());
		assertTrue(other.getAsJsonObject("items").get("bank").isJsonNull());
	}

	/** Pictures of the overlay and the side panel, to look at. They are in the build folder. */
	@Test
	public void draws() throws Exception
	{
		String[][] route = {visit("Dragon Slayer I", "6-8"), visit("Rune Mysteries", "1-2"), visit("Cook's Assistant", "1-5")};
		load(route);
		install("Shortest Path");
		ticks(2);
		picture("own");
		install("Quest Helper", "Shortest Path");
		ticks(7);
		questHelperSays("Dragon Slayer I");
		ticks(1);
		assertTrue(plugin.shown().lead.helper);
		picture("quest-helper");
		questHelperSays("Cook's Assistant");
		ticks(1);
		picture("aside");
		plugin.new Actions().pause();
		ticks(1);
		assertTrue(plugin.shown().lead.paused);
		picture("paused");
	}

	/** The same for the Quest Helper of the Plugin Hub, which does not answer: the box says which quest to open there. */
	@Test
	public void drawsWithAQuestHelperThatDoesNotListen() throws Exception
	{
		install("Quest Helper", "Shortest Path");
		load(visit("Dragon Slayer I", "6-8"), visit("Rune Mysteries", "1-2"), visit("Cook's Assistant", "1-5"));
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		assertEquals("Dragon Slayer I", plugin.shown().lead.open);
		picture("quest-helper-by-hand");
		assertTrue(words(), words().contains("Quest Helper: open Dragon Slayer I"));
		plugin.clipboard = x -> true;
		plugin.switchQuest();
		ticks(PlannerRoutePlugin.SAID_TICKS + 1);
		assertNull(plugin.shown().lead.open);
		picture("quest-helper-calm");
		assertTrue(words(), words().startsWith("Dragon Slayer I") && !words().contains("Quest Helper: "));
	}

	/**
	 * The hammer and the saw of Pandemonium lie at the shipyard, where Quest Helper sends you. The box asks for neither while Quest Helper
	 * guides. With our own steps it says that they come from the quest, and never that they are missing.
	 */
	@Test
	public void doesNotAskForWhatTheQuestHandsOut() throws Exception
	{
		install("Quest Helper");
		load(visit("Pandemonium", "9-13"), visit("Rune Mysteries", "1-2"));
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		Shown s = plugin.shown();
		assertEquals("Pandemonium", s.lead.open);
		assertTrue("nothing to bring for this part", s.needs.isEmpty());
		picture("pandemonium-by-hand");
		questHelperSays("Pandemonium");
		ticks(1);
		assertTrue(plugin.shown().lead.helper);
		assertNull("it told us what it shows", plugin.shown().lead.open);
		assertTrue(plugin.shown().needs.isEmpty());
		picture("pandemonium-quest-helper");
		when(config.guiding()).thenReturn(PlannerRouteConfig.Guiding.OWN);
		ticks(2);
		s = plugin.shown();
		assertTrue(s.ours());
		assertEquals(Arrays.asList("Hammer", "Saw"), s.needs.stream().map(n -> n.name).collect(Collectors.toList()));
		assertTrue(s.needs.stream().allMatch(n -> n.here && Shown.IN_QUEST.equals(n.state(false)) && Shown.IN_QUEST.equals(n.state(true))));
		picture("pandemonium-own");
	}

	/** The step before a fight has an orange line in the box, the fight itself a red one. */
	@Test
	public void drawsTheWarningThenTheDanger() throws Exception
	{
		load(visit("Dragon Slayer I", "27-28"));
		ticks(1);
		int orange = new java.awt.Color(255, 150, 40).getRGB();
		int red = new java.awt.Color(220, 50, 40).getRGB();
		while (plugin.shown().next != null && !plugin.shown().next.danger)
		{
			plugin.page(true);
		}
		assertTrue(plugin.shown().next.danger);
		assertTrue(words(), words().contains("(a fight)") || words().contains("(monsters around)"));
		assertFalse(plugin.shown().fight && !edge(red));
		plugin.page(true);
		assertTrue(plugin.shown().fight);
		assertTrue(edge(red));
		assertFalse("nothing comes after it", edge(orange));
	}

	/** The words of a step that the box draws in cyan. */
	private static String names(String text)
	{
		boolean[] key = Keys.of(text, null, "A Tail of Two Cats");
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < key.length; i++)
		{
			b.append(key[i] ? text.charAt(i) : '|');
		}
		return b.toString().replaceAll("\\|+", "|").replaceAll("^\\||\\|$", "");
	}

	/** The - in the box: one line stays, with Switch and the button that opens it again. */
	@Test
	public void theBoxFoldsToOneLine() throws Exception
	{
		load(visit("Dragon Slayer I", "6-28"), visit("Rune Mysteries", "1-2"));
		ticks(2);
		StepOverlay overlay = plugin.box();
		Graphics2D g = new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB).createGraphics();
		g.setFont(net.runelite.client.ui.FontManager.getRunescapeFont());
		overlay.render(g);
		Dimension open = overlay.render(g);
		assertNotNull(overlay.buttons().button(StepOverlay.FOLD));
		click(overlay, g, StepOverlay.FOLD);
		verify(settings).setConfiguration(PlannerRouteConfig.GROUP, "folded", true);
		when(config.folded()).thenReturn(true);
		overlay.render(g);
		Dimension folded = overlay.render(g);
		assertTrue(folded + " of " + open, folded.height <= 32 && folded.width < open.width && open.height > 3 * folded.height);
		assertNotNull("the button stays", overlay.buttons().button(StepOverlay.STUCK));
		assertNull(overlay.buttons().button(StepOverlay.FORWARD));
		picture("folded");
		click(overlay, g, StepOverlay.UNFOLD);
		verify(settings).setConfiguration(PlannerRouteConfig.GROUP, "folded", false);
		assertEquals("Dishop Dennis|Farming Guild", names("Talk to Dishop Dennis at the entrance of the Farming Guild."));
		assertEquals("Crabclaw Caves", names("Enter the Crabclaw Caves."));
		assertEquals("Konar quo Maten|Mount Karuulm", names("Give stew to Konar quo Maten, then climb to the top of Mount Karuulm."));
		assertEquals("", names("Cross the stepping stones."));
		assertEquals("Unferth|Burthorpe", names("Go to Unferth in Burthorpe to start A Tail of Two Cats: Games necklace: Burthorpe."));
	}

	private static final int DANGER = new java.awt.Color(220, 50, 40).getRGB();
	/** Any ground of the game behind the box. */
	private static final java.awt.Color GROUND = new java.awt.Color(70, 90, 60);

	/** The box as the game shows it, cut to its size. */
	private BufferedImage drawn()
	{
		BufferedImage image = new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setFont(net.runelite.client.ui.FontManager.getRunescapeFont());
		Dimension d = null;
		// Again and again, as RuneLite draws a part in the size of the time before.
		for (int i = 0; i < 3; i++)
		{
			g.setColor(GROUND);
			g.fillRect(0, 0, 260, 420);
			d = plugin.box().render(g);
		}
		return image.getSubimage(0, 0, d.width, d.height);
	}

	/** How many pixels of the outermost two rows and columns are red: all of them, or none. */
	private static boolean redRim(BufferedImage box)
	{
		int red = 0;
		int all = 0;
		for (int y = 0; y < box.getHeight(); y++)
		{
			for (int x = 0; x < box.getWidth(); x++)
			{
				if (x < 2 || y < 2 || x >= box.getWidth() - 2 || y >= box.getHeight() - 2)
				{
					all++;
					red += box.getRGB(x, y) == DANGER ? 1 : 0;
				}
			}
		}
		assertTrue(red + " of " + all, red == 0 || red == all);
		return red > 0;
	}

	private boolean foldedRed()
	{
		when(config.folded()).thenReturn(true);
		return redRim(drawn());
	}

	/** In one line the box cannot say who is there, so its edge is red for as long as the step is dangerous. Nothing moves by it. */
	@Test
	public void theFoldedBoxHasARedEdgeAtADangerousStep() throws Exception
	{
		load(visit("Priest in Peril", "5-7"));
		ticks(2);
		assertEquals(5, plugin.tracker().current().step.n);
		assertTrue("the fight comes next: orange in the open box, as before", plugin.shown().next.danger);
		assertFalse(redRim(drawn()));
		assertFalse("and not red yet", foldedRed());
		BufferedImage calm = drawn();
		List<java.awt.Rectangle> buttons = Arrays.asList(new java.awt.Rectangle(plugin.box().buttons().button(StepOverlay.STUCK)), new java.awt.Rectangle(plugin.box().buttons().button(StepOverlay.UNFOLD)));

		plugin.page(true);
		assertEquals(6, plugin.tracker().current().step.n);
		assertTrue(foldedRed());
		BufferedImage red = drawn();
		assertEquals(calm.getWidth() + " " + calm.getHeight(), red.getWidth() + " " + red.getHeight());
		assertEquals("the buttons stay under the mouse", buttons, Arrays.asList(plugin.box().buttons().button(StepOverlay.STUCK), plugin.box().buttons().button(StepOverlay.UNFOLD)));
		assertTrue("the name is whole", words().startsWith("Priest in Peril"));
		// The open box has its red part inside, and no edge of its own.
		when(config.folded()).thenReturn(false);
		assertFalse(redRim(drawn()));
		assertTrue(edge(DANGER));

		plugin.new Actions().pause();
		assertTrue(plugin.shown().lead.paused);
		assertFalse("paused", foldedRed());
		plugin.new Actions().pause();
		assertTrue("and on again", foldedRed());

		plugin.page(true);
		assertEquals(7, plugin.tracker().current().step.n);
		assertFalse("the next step is safe", foldedRed());

		BufferedImage both = new BufferedImage(calm.getWidth() + 20, 2 * calm.getHeight() + 30, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = both.createGraphics();
		g.setColor(GROUND);
		g.fillRect(0, 0, both.getWidth(), both.getHeight());
		g.drawImage(calm, 10, 10, null);
		g.drawImage(red, 10, 20 + calm.getHeight(), null);
		File out = new File(System.getProperty("pictures"));
		out.mkdirs();
		ImageIO.write(both, "png", new File(out, "folded-danger.png"));
	}

	/** While Quest Helper leads, the open box warns for the whole part of the quest. The edge of the folded one is for the step to do now. */
	@Test
	public void theRedEdgeIsForTheStepNowWhileQuestHelperLeads() throws Exception
	{
		install("Quest Helper");
		numbers.put(302, 5); // the quest is under way: between the temple guardian and the golden key
		load(visit("Priest in Peril", "9-13"));
		ticks(Conductor.SETTLE + 1);
		questHelperSays("Priest in Peril");
		Line line = plugin.tracker().current();
		questHelperStep(line, 9);
		ticks(2);
		assertNotNull("the whole part", plugin.shown().until);
		assertTrue("the open box warns early", plugin.shown().fight && edge(DANGER));
		assertFalse("a talk", foldedRed());
		questHelperStep(line, 10);
		ticks(1);
		assertTrue("the monk", foldedRed());
		ticks(StepWatch.CERTAIN + 2);
		assertEquals(10, plugin.tracker().current().step.n);
		// Leaving a fight takes a moment, so that the edge does not come and go while the player is still in it.
		questHelperStep(line, 11);
		ticks(2);
		assertTrue(foldedRed());
		ticks(StepWatch.CERTAIN + 2);
		assertEquals(11, plugin.tracker().current().step.n);
		assertNotNull("still the same part", plugin.shown().until);
		assertFalse("the monk is dead", foldedRed());
		when(config.folded()).thenReturn(false);
		assertTrue("the open box is as it was", edge(DANGER));

		// A step of Quest Helper that can be several of ours: its own mark says whether it is a fight.
		Guide.Thing fight = line.quest.things.stream().filter(t -> t.f).findFirst().get();
		fight.k = new String[]{StepWatch.key("Made up fight")};
		line.quest.seen.put(fight.k[0], new int[]{2, 21, 0});
		Map<String, Object> data = new HashMap<>();
		data.put("text", "Made up fight");
		bus.post(new PluginMessage("plannerroute", "questHelperStep", data));
		ticks(1);
		assertTrue(foldedRed());
		plugin.new Actions().pause();
		ticks(1);
		assertNotNull(plugin.shown().until);
		assertFalse("paused", foldedRed());
	}

	/** On the way to a fight the open box has no red part, only an orange line at the end. The folded one stays calm as well. */
	@Test
	public void theJourneyToAFightIsNotRed() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> plugin.loadText("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":["
			+ "{\"n\":1,\"place\":\"Temple\",\"at\":[3405,3506,0],\"travel\":\"Varrock Teleport\",\"visits\":[{\"quest\":\"Priest in Peril\",\"steps\":\"6-7\"}]}]}"));
		ticks(1);
		assertEquals(Line.Kind.TRAVEL, plugin.tracker().current().kind);
		assertTrue(plugin.shown().next.danger);
		assertFalse(edge(DANGER));
		assertFalse(foldedRed());
		plugin.page(true);
		assertEquals(Line.Kind.STEP, plugin.tracker().current().kind);
		assertTrue(foldedRed());
	}

	/** Whether the box has a level line of this colour, longer than any letter. */
	private boolean edge(int colour)
	{
		BufferedImage box = new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = box.createGraphics();
		g.setFont(net.runelite.client.ui.FontManager.getRunescapeFont());
		// Twice, as RuneLite draws a part in the size of the time before.
		plugin.box().render(g);
		plugin.box().render(g);
		for (int y = 0; y < 420; y++)
		{
			int n = 0;
			for (int x = 0; x < 260; x++)
			{
				n = box.getRGB(x, y) == colour ? n + 1 : 0;
				if (n > 150)
				{
					return true;
				}
			}
		}
		return false;
	}

	private void picture(String name) throws Exception
	{
		File out = new File(System.getProperty("pictures"));
		out.mkdirs();
		StepOverlay overlay = injector.getInstance(StepOverlay.class);
		BufferedImage box = new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = box.createGraphics();
		g.setColor(new java.awt.Color(70, 90, 60));
		g.fillRect(0, 0, 260, 420);
		g.setFont(net.runelite.client.ui.FontManager.getRunescapeFont());
		Dimension d = null;
		for (int i = 0; i < 3; i++) // in the game it is drawn all the time: only then does everything have its place and size
		{
			g.setColor(new java.awt.Color(70, 90, 60));
			g.fillRect(0, 0, 260, 420);
			d = overlay.render(g);
		}
		assertTrue("the box is " + d, d != null && d.height < 400);
		ImageIO.write(box.getSubimage(0, 0, Math.min(260, d.width), d.height), "png", new File(out, name + "-box.png"));
		PlannerRoutePanel panel = panel();
		SwingUtilities.invokeAndWait(() ->
		{
		});
		SwingUtilities.invokeAndWait(() ->
		{
			// The width RuneLite gives a panel that brings its own scroll bar.
			int wide = net.runelite.client.ui.PluginPanel.PANEL_WIDTH + net.runelite.client.ui.PluginPanel.SCROLLBAR_WIDTH;
			panel.setSize(wide, 700);
			// Without a window nothing marks itself as laid out, so do it by hand.
			forget(panel);
			layout(panel);
			forget(panel);
			layout(panel);
			BufferedImage side = new BufferedImage(wide, 700, BufferedImage.TYPE_INT_RGB);
			panel.printAll(side.createGraphics());
			try
			{
				ImageIO.write(side, "png", new File(out, name + "-panel.png"));
			}
			catch (java.io.IOException e)
			{
				throw new IllegalStateException(e);
			}
		});
	}

	/** By games necklace to a quest that has not begun. */
	private static final String JOURNEY = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":["
		+ "{\"n\":1,\"place\":\"Burthorpe\",\"at\":[2900,3550,0],\"travel\":\"Games necklace: Burthorpe\",\"visits\":[{\"quest\":\"A Tail of Two Cats\",\"steps\":\"1-2\"}]}]}";

	/**
	 * On the way to a quest, Quest Helper has it open from the start, and there is one path on screen. Quest Helper draws none by itself:
	 * ours leads to where the quest begins. Set to draw its own, its path leads and ours stays away.
	 */
	@Test
	public void onePathOnTheJourneyToAQuest() throws Exception
	{
		install("Quest Helper", "Shortest Path");
		SwingUtilities.invokeAndWait(() -> plugin.loadText(JOURNEY));
		ticks(Conductor.SETTLE + 1);
		assertEquals(Line.Kind.TRAVEL, plugin.tracker().current().kind);
		assertEquals("asked at the start of the journey, for a quest that has not begun", Arrays.asList("A Tail of Two Cats"), sent("questhelper", "start"));
		questHelperSays("A Tail of Two Cats");
		ticks(3);
		assertTrue(plugin.shown().lead.helper);
		assertTrue(words(), words().replaceAll("\\s+", " ").contains("Burthorpe to start A Tail of Two Cats") && words().startsWith("A Tail of"));
		sameWords("the journey to a quest");
		picture("journey");
		Line start = plugin.tracker().target();
		List<WorldPoint> to = targets();
		assertEquals("our path leads to where the quest begins", new WorldPoint(start.spot.x, start.spot.y, start.spot.plane), to.get(to.size() - 1));
		ticks(8);
		assertEquals("one path, asked once", to.size(), targets().size());
		int paths = sent("shortestpath", "path").size();
		int cleared = sent("shortestpath", "clear").size();
		// Quest Helper is set to draw its own way through Shortest Path.
		general.put("useShortestPath", "true");
		ticks(3);
		assertEquals("ours goes", cleared + 1, sent("shortestpath", "clear").size());
		ticks(10);
		assertEquals("and stays away: Quest Helper's path leads, and the two do not take turns", paths, sent("shortestpath", "path").size());
		assertEquals(cleared + 1, sent("shortestpath", "clear").size());
		general.clear();
	}

	/** The Quest Helper of the Plugin Hub cannot be told: at the start of the journey the box says which quest to open there. */
	@Test
	public void theJourneyNamesTheQuestToOpen() throws Exception
	{
		install("Quest Helper");
		SwingUtilities.invokeAndWait(() -> plugin.loadText(JOURNEY));
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		assertEquals(Line.Kind.TRAVEL, plugin.tracker().current().kind);
		assertEquals("A Tail of Two Cats", plugin.shown().lead.open);
		assertTrue(words(), words().contains("Quest Helper: open A Tail of Two Cats"));
		sameWords("asked to open the quest at the start of the journey");
		picture("journey-by-hand");
	}

	private static void forget(java.awt.Container c)
	{
		for (java.awt.Component child : c.getComponents())
		{
			if (child instanceof java.awt.Container)
			{
				forget((java.awt.Container) child);
			}
		}
		c.invalidate();
	}

	private static void layout(java.awt.Container c)
	{
		c.doLayout();
		for (java.awt.Component child : c.getComponents())
		{
			if (child instanceof java.awt.Container)
			{
				layout((java.awt.Container) child);
			}
		}
	}
}
