package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.text;
import static com.osrsquestplanner.TestData.visit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.google.gson.Gson;
import com.google.inject.Guice;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.WorldType;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.slf4j.LoggerFactory;

/**
 * The whole plugin with a stand-in for the game, as in PluginTest: a part of a quest ends when the game shows that Quest Helper is past
 * it, although the quest's own number has not moved and Quest Helper says nothing.
 *
 * The Dig Site, steps 20 and 21, end with the talk to Terry Balando. The quest's number stays 5 through steps 19 to 22. Quest Helper
 * goes on to its next step, a sure partner of our step 22, when the game sets another number (varbit 2550).
 */
public class HelperWatchPluginTest
{
	private static final int DIG_SITE = 131;
	private static final int TALKED = 2550;

	private final Client client = mock(Client.class);
	private final EventBus bus = new EventBus();
	private final PluginManager plugins = mock(PluginManager.class);
	private final ConfigManager settings = mock(ConfigManager.class);
	private final PlannerRouteConfig config = mock(PlannerRouteConfig.class, CALLS_REAL_METHODS);
	private final ListAppender<ILoggingEvent> log = new ListAppender<>();
	private final Map<Integer, Integer> varps = new HashMap<>();
	private final Map<Integer, Integer> varbits = new HashMap<>();
	private final Map<String, String> saved = new HashMap<>();
	private PlannerRoutePlugin plugin;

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
		when(client.getVarpValue(anyInt())).thenAnswer(i -> varps.getOrDefault((int) i.getArgument(0), 0));
		when(client.getVarbitValue(anyInt())).thenAnswer(i -> varbits.getOrDefault((int) i.getArgument(0), 0));
		when(client.getIntStack()).thenReturn(new int[]{1});
		when(client.getRealSkillLevel(any())).thenReturn(1);
		when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS));
		when(settings.getConfig(PlannerRouteConfig.class)).thenReturn(config);
		when(settings.getRSProfileKey()).thenReturn("one");
		when(settings.getRSProfileConfiguration(anyString(), anyString())).thenAnswer(i -> saved.get((String) i.getArgument(1)));
		doAnswer(i -> saved.put(i.getArgument(1), i.getArgument(2))).when(settings).setRSProfileConfiguration(anyString(), anyString(), any());
		Plugin questHelper = mock(Plugin.class);
		when(questHelper.getName()).thenReturn("Quest Helper");
		when(plugins.getPlugins()).thenReturn(Collections.singletonList(questHelper));
		when(plugins.isPluginActive(any())).thenReturn(true);
		log.start();
		((Logger) LoggerFactory.getLogger("com.osrsquestplanner")).setLevel(Level.DEBUG);
		((Logger) LoggerFactory.getLogger("com.osrsquestplanner")).addAppender(log);
		plugin = new PlannerRoutePlugin();
		Guice.createInjector(b ->
		{
			b.bind(PlannerRoutePlugin.class).toInstance(plugin);
			b.install(plugin);
			b.bind(Client.class).toInstance(client);
			b.bind(ClientThread.class).toInstance(clientThread);
			b.bind(ConfigManager.class).toInstance(settings);
			b.bind(Gson.class).toInstance(new Gson());
			b.bind(ClientToolbar.class).toInstance(mock(ClientToolbar.class));
			b.bind(OverlayManager.class).toInstance(mock(OverlayManager.class));
			b.bind(ItemManager.class).toInstance(mock(ItemManager.class));
			b.bind(ScheduledExecutorService.class).toInstance(executor);
			b.bind(EventBus.class).toInstance(bus);
			b.bind(PluginManager.class).toInstance(plugins);
			b.bind(KeyManager.class).toInstance(mock(KeyManager.class));
			b.bind(MouseManager.class).toInstance(mock(MouseManager.class));
			b.bind(WorldMapPointManager.class).toInstance(mock(WorldMapPointManager.class));
		});
		SwingUtilities.invokeAndWait(net.runelite.client.ui.laf.RuneLiteLAF::setup);
		SwingUtilities.invokeAndWait(plugin::startUp);
		bus.register(plugin);
	}

	@After
	public void stop()
	{
		((Logger) LoggerFactory.getLogger("com.osrsquestplanner")).detachAppender(log);
	}

	private void ticks(int n)
	{
		for (int i = 0; i < n; i++)
		{
			bus.post(new GameTick());
		}
	}

	private boolean logged(String part)
	{
		return log.list.stream().anyMatch(m -> m.getFormattedMessage().contains(part));
	}

	private void begin() throws Exception
	{
		varps.put(DIG_SITE, 5);
		SwingUtilities.invokeAndWait(() -> plugin.loadText(text(visit("The Dig Site", "20-21"), visit("Cook's Assistant", "1"))));
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		assertTrue("Quest Helper leads inside the quest", plugin.shown().lead.helper);
		assertEquals("The Dig Site", plugin.tracker().current().title);
	}

	@Test
	public void thePartEndsWhenTheGameShowsThatQuestHelperIsPastIt() throws Exception
	{
		begin();
		ticks(30);
		assertEquals("the quest's number says nothing here, and nothing else has happened", "The Dig Site", plugin.tracker().current().title);
		// The talk is over: the game sets its number, and Quest Helper goes on to the step after this part.
		varbits.put(TALKED, 1);
		ticks(HelperWatch.STEADY);
		assertEquals("not before it has stayed for a moment", "The Dig Site", plugin.tracker().current().title);
		ticks(4);
		assertEquals("both steps of the part are behind", "Cook's Assistant", plugin.tracker().current().title);
		assertTrue("one short line says why", logged("Why: Quest Helper is past this, by what the game shows"));
	}

	private void carry(int... idsAndAmounts)
	{
		Item[] all = new Item[idsAndAmounts.length / 2];
		for (int i = 0; i < all.length; i++)
		{
			all[i] = new Item(idsAndAmounts[2 * i], idsAndAmounts[2 * i + 1]);
		}
		ItemContainer c = mock(ItemContainer.class);
		when(c.getItems()).thenReturn(all);
		when(client.getItemContainer(InventoryID.INV)).thenReturn(c);
		bus.post(new ItemContainerChanged(InventoryID.INV, c));
	}

	/**
	 * Goblin Diplomacy, steps 1 to 5: the three goblin mails. Quest Helper leads; the box counts the mails in whatever colour, each crate
	 * ticks on the game's own number, and with the third mail in the pack the part is over within a few ticks, without a press on Next.
	 */
	@Test
	public void theGoblinMailsAreCountedAndEndTheGathering() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> plugin.loadText(text(visit("Goblin Diplomacy", "1-5"), visit("Cook's Assistant", "1"))));
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		assertTrue("Quest Helper leads inside the quest", plugin.shown().lead.helper);
		assertEquals("Goblin Diplomacy", plugin.tracker().current().title);
		assertTrue(TestData.box(plugin.shown(), false), TestData.box(plugin.shown(), false).contains("\nGoblin mail: 0 of 3\n"));
		// The crate up the ladder, then the one in the west hut; the second mail is dyed at once.
		varbits.put(2381, 1);
		carry(288, 1);
		ticks(3);
		assertEquals(Tracker.Tick.DONE, plugin.tracker().tick(4));
		assertEquals(Tracker.Tick.OPEN, plugin.tracker().tick(3));
		varbits.put(2380, 1);
		carry(288, 1, 287, 1);
		ticks(3);
		assertEquals(Tracker.Tick.DONE, plugin.tracker().tick(3));
		assertEquals(Tracker.Tick.OPEN, plugin.tracker().tick(2));
		assertTrue(TestData.box(plugin.shown(), false), TestData.box(plugin.shown(), false).contains("\nGoblin mail: 2 of 3\n"));
		assertEquals("two are not three", "Goblin Diplomacy", plugin.tracker().current().title);
		// The third one comes from a goblin, not from the last crate: three are three.
		carry(288, 2, 287, 1);
		ticks(4);
		assertEquals("the gathering is over", "Cook's Assistant", plugin.tracker().current().title);
	}

	@Test
	public void theBridgeNamesTheStepAndAHelperBuiltDifferentlyIsNotBelieved() throws Exception
	{
		begin();
		HelperSteps.Quest q = plugin.helperSteps().quest("The Dig Site");
		int next = -1;
		for (Map.Entry<String, int[]> e : q.place.entrySet())
		{
			// Quest Helper's step at this number that is the sure partner of our step 22.
			if (e.getKey().startsWith("5:") && e.getValue()[0] == 22 && e.getValue()[2] == HelperSteps.CERTAIN)
			{
				next = Integer.parseInt(e.getKey().substring(2));
			}
		}
		assertTrue(next >= 0);
		// A step the game cannot account for (its own number has not been set): we do not understand Quest Helper here, so nothing moves.
		Map<String, Object> data = new HashMap<>();
		data.put("text", "whatever it says");
		data.put("quest", "The Dig Site");
		data.put("n", next);
		data.put("of", q.walk[0]);
		data.put("sum", q.walk[1]);
		bus.post(new PluginMessage("plannerroute", "questHelperStep", data));
		ticks(12);
		assertEquals("The Dig Site", plugin.tracker().current().title);
		// The game agrees, but the helper in the game is built differently from our list: the number is not used, the game alone decides.
		data.put("sum", q.walk[1] + 1);
		bus.post(new PluginMessage("plannerroute", "questHelperStep", data));
		varbits.put(TALKED, 1);
		ticks(HelperWatch.STEADY + 4);
		assertEquals("Cook's Assistant", plugin.tracker().current().title);
	}
}
