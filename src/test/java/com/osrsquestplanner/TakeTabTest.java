package com.osrsquestplanner;

import com.google.gson.Gson;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import java.awt.Canvas;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Point;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptCallbackEvent;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.RuneLite;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.RuneLiteConfig;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.game.chatbox.ChatboxPanelManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.bank.BankSearch;
import net.runelite.client.plugins.banktags.BankTag;
import net.runelite.client.plugins.banktags.BankTagsConfig;
import net.runelite.client.plugins.banktags.BankTagsPlugin;
import net.runelite.client.plugins.banktags.TagManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.util.GameEventManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The bank with only what is still to take: a tag of Bank Tags, first with a stand-in for that plugin and at the end with the real one. */
public class TakeTabTest
{
	private static final int LAW = 563;
	private static final int COINS = 995;
	private static final int RING8 = 2552;
	private static final int RING7 = 2554;
	private static final int LOGS = 1511;
	private static final Banks BANKS = Banks.load(TestData.GSON);

	private final MadeUp game = new MadeUp();
	private final Client client = game.client;
	private final EventBus bus = new EventBus();
	private final PluginManager plugins = mock(PluginManager.class);
	private final BankSearch search = mock(BankSearch.class);
	private final BankTagsPlugin bankTags = mock(BankTagsPlugin.class);
	private final TagManager tagManager = mock(TagManager.class);
	private final ClientThread clientThread = mock(ClientThread.class);
	private final Deque<Runnable> later = new ArrayDeque<>();
	private final Map<String, BankTag> registered = new HashMap<>();
	private final Widget window = mock(Widget.class);
	/** The tag that the stand-in for Bank Tags has open. */
	private String active;
	private boolean on = true;
	private boolean open;
	private Tracker tracker = new Tracker(BankListTest.made("", ""));
	private final BankList list = new BankList(() -> tracker, client, BANKS);
	private final TakeTab tab = tab();
	private PlannerRoutePlugin plugin;
	private Injector before;

	private TakeTab tab()
	{
		return new TakeTab(client, clientThread, bus, plugins, search, list, () -> tracker, () -> on);
	}

	@Before
	public void start()
	{
		before = RuneLite.getInjector();
		doAnswer(i ->
		{
			((Runnable) i.getArgument(0)).run();
			return null;
		}).when(clientThread).invoke(any(Runnable.class));
		doAnswer(i -> later.add(i.getArgument(0))).when(clientThread).invokeLater(any(Runnable.class));
		doAnswer(i -> game.varbits.put(i.getArgument(0), i.getArgument(1))).when(client).setVarbit(anyInt(), anyInt());
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenAnswer(i -> open ? window : null);
		when(window.getBounds()).thenReturn(new Rectangle(10, 5, 488, 330));
		when(plugins.isPluginActive(bankTags)).thenReturn(true);
		when(bankTags.getActiveTag()).thenAnswer(i -> active);
		doAnswer(i -> active = i.getArgument(0)).when(bankTags).openBankTag(anyString(), anyInt());
		doAnswer(i -> active = null).when(bankTags).closeBankTag();
		doAnswer(i -> registered.put(i.getArgument(0), i.getArgument(1))).when(tagManager).registerTag(anyString(), any());
		doAnswer(i -> registered.remove((String) i.getArgument(0))).when(tagManager).unregisterTag(anyString());
		tab.service = bankTags;
		tab.tags = tagManager;
		list.start(game.bag);
	}

	@After
	public void stop()
	{
		RuneLite.setInjector(before);
	}

	private void takes(Take... takes)
	{
		list.add((t, s) -> Arrays.asList(takes));
	}

	private static Take take(int amount, int... ids)
	{
		return new Take("Thing " + ids[0], ids, amount, "test", false);
	}

	private void run()
	{
		while (!later.isEmpty())
		{
			later.poll().run();
		}
	}

	/** As the game does it: the window, then a tick, and after that what waits for the client. */
	private void openBank()
	{
		open = true;
		WidgetLoaded e = new WidgetLoaded();
		e.setGroupId(InterfaceID.BANKMAIN);
		bus.post(e);
		tick();
	}

	private void closeBank()
	{
		bus.post(new WidgetClosed(InterfaceID.BANKMAIN, 0, true));
		// Bank Tags hears it after us and forgets what was open.
		active = null;
		open = false;
		run();
	}

	private void tick()
	{
		game.tick++;
		bus.post(new GameTick());
		run();
	}

	private List<Integer> shown(int... of)
	{
		return IntStream.of(of).filter(id -> registered.get(TakeTab.NAME).contains(id)).boxed().collect(Collectors.toList());
	}

	private void opened(int times)
	{
		verify(bankTags, times(times)).openBankTag(TakeTab.NAME, TakeTab.OPTIONS);
	}

	@Test
	public void holdsWhatIsStillToTakeAndInTheBank()
	{
		game.bank(COINS, 5000, RING7, 1, LOGS, 9, LAW + MadeUp.PLACEHOLDER, 0, LAW, 0);
		takes(take(100, COINS), take(1, RING8, RING7), take(3, LAW));
		tab.start();
		openBank();
		assertEquals(TakeTab.NAME, active);
		assertEquals("the kinds that are there; no placeholder, nothing that the route does not ask for", Arrays.asList(COINS, RING7),
			shown(COINS, RING8, RING7, LOGS, LAW, LAW + MadeUp.PLACEHOLDER, COINS + MadeUp.NOTE));
		verify(tagManager, never()).addTag(anyInt(), anyString(), org.mockito.ArgumentMatchers.anyBoolean());
		assertEquals("only our own name", Collections.singleton(TakeTab.NAME), registered.keySet());
		assertTrue("no tag of a player can have a colon", TakeTab.NAME.contains(":"));
	}

	@Test
	public void holdsTheWholeListOfAPlannedBankVisit()
	{
		tracker = new Tracker(BankStepsTest.made());
		game.bank(BankStepsTest.CLAY, 6, BankStepsTest.SPADE, 1, LAW, 2, BankStepsTest.BLUE, 1, LOGS, 5, BankStepsTest.ROPE, 2, COINS, 10);
		game.inventory(BankStepsTest.COPPER, 4, LOGS, 5);
		tab.start();
		openBank();
		assertEquals("also the runes of a teleport and the dye of a later step; not what is with the player or goes into the bank",
			Arrays.asList(BankStepsTest.CLAY, BankStepsTest.SPADE, LAW, BankStepsTest.BLUE),
			shown(BankStepsTest.CLAY, BankStepsTest.COPPER, BankStepsTest.SPADE, LAW, BankStepsTest.BLUE, LOGS, BankStepsTest.ROPE, COINS));
	}

	@Test
	public void whatToTakeOutAsWellIsInItToo()
	{
		// The list asks for 20 feathers and the steps up to the next bank use 30: the note beside the bank names the other ten.
		Stock.Held held = StockTest.held(StockTest.map(), StockTest.map(), StockTest.map(StockTest.FEATHER, 40));
		game.bank(COINS, 5000, StockTest.FEATHER, 40, LOGS, 3);
		takes(take(100, COINS));
		Stock more = StockTest.feathers(held);
		assertFalse(more.takes().isEmpty());
		tab.stock = () -> more;
		tab.start();
		openBank();
		assertEquals(Arrays.asList(COINS, StockTest.FEATHER), shown(COINS, StockTest.FEATHER, LOGS));
		game.bank(COINS, 4900, StockTest.FEATHER, 40, LOGS, 3).inventory(COINS, 100);
		tick();
		assertEquals("still open for them", TakeTab.NAME, active);
		assertEquals(Collections.singletonList(StockTest.FEATHER), shown(COINS, StockTest.FEATHER, LOGS));
		tab.stock = () -> null;
		tick();
		assertNull(active);
	}

	@Test
	public void whatIsTakenLeavesItAndItClosesWhenNothingIsLeft()
	{
		game.bank(COINS, 5000, LAW, 10);
		game.varbits.put(VarbitID.BANK_CURRENTTAB, 3);
		game.varbits.put(VarbitID.BANK_TAB_3, 7);
		takes(take(100, COINS), take(3, LAW));
		tab.start();
		openBank();
		assertEquals("a tag filters only the tab the bank is at", 0, (int) game.varbits.get(VarbitID.BANK_CURRENTTAB));
		tick();
		verify(search, never()).layoutBank();
		game.bank(COINS, 5000, LAW, 9).inventory(LAW, 1);
		tick();
		assertEquals("one of three is not enough", Arrays.asList(COINS, LAW), shown(COINS, LAW));
		game.bank(COINS, 5000, LAW, 7).inventory(LAW, 3);
		tick();
		assertEquals(Collections.singletonList(COINS), shown(COINS, LAW));
		verify(search, times(1)).layoutBank();
		verify(bankTags, never()).closeBankTag();
		game.bank(COINS, 4900, LAW, 7).inventory(LAW, 3, COINS, 100);
		tick();
		assertNull("nothing left: the bank is as it was", active);
		assertEquals("at the tab the player was at", 3, (int) game.varbits.get(VarbitID.BANK_CURRENTTAB));
		assertNull("and there is no button", tab.word());
		// Put back: the button is there again, but nothing opens by itself.
		game.bank(COINS, 5000, LAW, 10).inventory();
		tick();
		assertNull(active);
		assertEquals(TakeTab.ONLY, tab.word());
		opened(1);
	}

	@Test
	public void opensByItselfAtMostOnceForEachOpeningOfTheBank()
	{
		game.bank(COINS, 5000);
		takes(take(100, COINS));
		tab.start();
		openBank();
		opened(1);
		// The player goes to another tab, or searches: Bank Tags closes ours.
		active = null;
		tick();
		tick();
		opened(1);
		assertNull(active);
		closeBank();
		openBank();
		opened(2);
	}

	@Test
	public void opensNothingWhenNothingIsToTakeOrTheSwitchIsOff()
	{
		game.bank(COINS, 5000);
		tab.start();
		openBank();
		opened(0);
		assertNull(tab.word());
		// Something comes up while the bank is open already: the button, not the tag.
		takes(take(100, COINS));
		list.again();
		tick();
		opened(0);
		assertEquals(TakeTab.ONLY, tab.word());
		closeBank();
		on = false;
		openBank();
		opened(0);
		assertEquals("the button is there all the same", TakeTab.ONLY, tab.word());
	}

	@Test
	public void waitsUntilTheBankHasItsContent()
	{
		takes(take(100, COINS));
		tab.start();
		openBank();
		opened(0);
		game.bank(COINS, 5000);
		tick();
		opened(1);
	}

	@Test
	public void neverTakesOverWhatThePlayerHasOpen()
	{
		game.bank(COINS, 5000);
		takes(take(100, COINS));
		tab.start();
		active = "my potions";
		openBank();
		assertEquals("Bank Tags opened their last tab again", "my potions", active);
		tick();
		assertEquals("my potions", active);
		verify(bankTags, never()).closeBankTag();
		closeBank();
		// Nor a search, nor the potion store.
		when(client.getVarcIntValue(VarClientID.MESLAYERMODE)).thenReturn(11);
		openBank();
		opened(0);
		when(client.getVarcIntValue(VarClientID.MESLAYERMODE)).thenReturn(0);
		closeBank();
		game.varbits.put(VarbitID.BANK_CURRENTTAB, TakeTab.POTIONS);
		openBank();
		opened(0);
		assertNull("the potion store stays open: no button either", tab.word());
		tab.press();
		opened(0);
		assertEquals(TakeTab.POTIONS, (int) game.varbits.get(VarbitID.BANK_CURRENTTAB));
	}

	private Widget helper(int sprite)
	{
		Widget w = mock(Widget.class);
		when(w.getName()).thenReturn("quest-helper");
		when(w.getSpriteId()).thenReturn(sprite);
		return w;
	}

	@Test
	public void leavesTheBankToTheTabOfQuestHelper()
	{
		Widget theirs = helper(SpriteID.Miscgraphics3.UNKNOWN_BUTTON_SQUARE_SMALL_SELECTED);
		Widget old = helper(SpriteID.Miscgraphics3.UNKNOWN_BUTTON_SQUARE_SMALL_SELECTED);
		when(old.isHidden()).thenReturn(true);
		when(window.getDynamicChildren()).thenReturn(new Widget[]{theirs, old, null, mock(Widget.class)});
		game.bank(COINS, 5000);
		takes(take(100, COINS));
		tab.start();
		openBank();
		opened(0);
		assertNull("no button of ours on top of it", tab.word());
		tab.press();
		opened(0);
		// Closed there: ours can be opened. Opened again there: ours goes.
		when(theirs.getSpriteId()).thenReturn(SpriteID.Miscgraphics3.UNKNOWN_BUTTON_SQUARE_SMALL);
		assertEquals(TakeTab.ONLY, tab.word());
		tab.press();
		assertEquals(TakeTab.NAME, active);
		when(theirs.getSpriteId()).thenReturn(SpriteID.Miscgraphics3.UNKNOWN_BUTTON_SQUARE_SMALL_SELECTED);
		tick();
		assertNull(active);
	}

	@Test
	public void theButtonOpensAndClosesIt()
	{
		game.bank(COINS, 5000);
		takes(take(100, COINS));
		on = false;
		tab.start();
		assertNull("no bank", tab.word());
		openBank();
		TakeTabButton button = new TakeTabButton(tab, client, clientThread);
		when(client.getCanvasWidth()).thenReturn(765);
		when(client.getMouseCanvasPosition()).thenReturn(new Point(0, 0));
		BufferedImage picture = new BufferedImage(765, 503, BufferedImage.TYPE_INT_ARGB);
		assertFalse("not drawn yet", click(button, 510, 30, MouseEvent.BUTTON1));
		button.render(picture.createGraphics());
		assertFalse("beside it", click(button, 400, 200, MouseEvent.BUTTON1));
		assertFalse("the right button is the game's", click(button, 510, 30, MouseEvent.BUTTON3));
		assertNull(active);
		assertTrue(click(button, 510, 30, MouseEvent.BUTTON1));
		assertEquals(TakeTab.NAME, active);
		assertEquals(TakeTab.WHOLE, tab.word());
		tick();
		assertEquals("it stays, although it does not open by itself", TakeTab.NAME, active);
		assertTrue(click(button, 510, 30, MouseEvent.BUTTON1));
		assertNull(active);
		when(client.isMenuOpen()).thenReturn(true);
		assertFalse("a menu lies over it", click(button, 510, 30, MouseEvent.BUTTON1));
		when(client.isMenuOpen()).thenReturn(false);
		// The player's own tag: only by their own click.
		active = "my potions";
		assertTrue(click(button, 510, 30, MouseEvent.BUTTON1));
		assertEquals(TakeTab.NAME, active);
		closeBank();
		button.render(picture.createGraphics());
		assertFalse("gone with the bank", click(button, 510, 30, MouseEvent.BUTTON1));
	}

	private static boolean click(TakeTabButton button, int x, int y, int which)
	{
		return button.mouse.mousePressed(new MouseEvent(new Canvas(), MouseEvent.MOUSE_PRESSED, 0, 0, x, y, 1, false, which)).isConsumed();
	}

	@Test
	public void theButtonStandsAboveTheListAndInsideTheWindow()
	{
		assertEquals("right of the bank", new Rectangle(502, 26, 100, 15), TakeTabButton.place(100, 15, new Rectangle(10, 5, 488, 330), 765));
		assertEquals("left of it", new Rectangle(196, 26, 100, 15), TakeTabButton.place(100, 15, new Rectangle(300, 5, 488, 330), 800));
		assertEquals("on its upper edge", new Rectangle(14, 23, 100, 15), TakeTabButton.place(100, 15, new Rectangle(10, 40, 488, 330), 500));
		assertEquals("in it", new Rectangle(14, 26, 100, 15), TakeTabButton.place(100, 15, new Rectangle(10, 5, 488, 330), 500));
	}

	/** One look at the button at this time: the colour just outside its upper edge. */
	private int glow(TakeTabButton button, long now)
	{
		BufferedImage picture = new BufferedImage(765, 180, BufferedImage.TYPE_INT_RGB);
		button.clock = () -> now;
		button.render(picture.createGraphics());
		return new Color(picture.getRGB(550, 24)).getBlue();
	}

	@Test
	public void theButtonGlowsAsLongAsTheBankIsOpen()
	{
		game.bank(COINS, 5000);
		takes(take(100, COINS));
		tab.start();
		when(client.getCanvasWidth()).thenReturn(765);
		TakeTabButton button = new TakeTabButton(tab, client, clientThread);
		assertEquals("no bank", 0, glow(button, 0));
		openBank();
		assertEquals(TakeTab.WHOLE, tab.word());
		int weak = glow(button, 0);
		int strong = glow(button, TakeTabButton.BREATH / 2);
		assertTrue("never out", weak > 20);
		assertTrue("it swells", strong > weak + 40);
		assertEquals("and fades again", weak, glow(button, TakeTabButton.BREATH));
		tab.press();
		assertEquals("with the whole bank too", TakeTab.ONLY, tab.word());
		assertEquals(strong, glow(button, TakeTabButton.BREATH / 2));
		closeBank();
		assertEquals("gone with the bank", 0, glow(button, TakeTabButton.BREATH / 2));
	}

	@Test
	public void picture() throws Exception
	{
		game.bank(COINS, 5000);
		takes(take(100, COINS));
		tab.start();
		when(client.getCanvasWidth()).thenReturn(765);
		BufferedImage picture = new BufferedImage(765, 180, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = picture.createGraphics();
		g.setColor(new Color(73, 64, 52));
		g.fillRect(0, 0, 765, 180);
		openBank();
		TakeTabButton button = new TakeTabButton(tab, client, clientThread);
		button.clock = () -> TakeTabButton.BREATH / 2;
		button.render(g);
		Rectangle note = BankNote.draw(g, Arrays.asList("Take along, not on this screen:", "1 x Ring of dueling (tab 3)"), window.getBounds(), 765, 503);
		g.dispose();
		assertNotEquals("the glow in the gap between the button and the list", new Color(73, 64, 52).getRGB(), picture.getRGB(note.x + 5, note.y - 2));
		assertNotEquals("weaker than the edge", BankOverlay.COLOUR.getRGB(), picture.getRGB(note.x + 5, note.y - 2));
		assertEquals("its lower edge above that", BankOverlay.COLOUR.getRGB(), picture.getRGB(note.x + 5, note.y - 5));
		String to = System.getProperty("pictures");
		if (to != null)
		{
			new File(to).mkdirs();
			ImageIO.write(picture, "png", new File(to, "bank-take-tab.png"));
		}
	}

	@Test
	public void bankTagsDoesNotRememberOursForTheNextTime()
	{
		game.bank(COINS, 5000);
		takes(take(100, COINS));
		tab.start();
		openBank();
		verify(bankTags, never()).closeBankTag();
		closeBank();
		verify(bankTags, times(1)).closeBankTag();
		// Their own tab is remembered as always.
		active = "my potions";
		openBank();
		closeBank();
		verify(bankTags, times(1)).closeBankTag();
		// The game stopped while ours was open: Bank Tags opens it again, and it goes when it would be empty.
		game.inventory(COINS, 100);
		active = TakeTab.NAME;
		openBank();
		assertNull(active);
		closeBank();
		game.inventory();
		active = TakeTab.NAME;
		openBank();
		assertEquals("still of use", TakeTab.NAME, active);
		closeBank();
		on = false;
		active = TakeTab.NAME;
		openBank();
		assertNull("not when the player does not want it by itself", active);
	}

	@Test
	public void withoutBankTagsNothingHappens()
	{
		game.bank(COINS, 5000);
		takes(take(100, COINS));
		TakeTab bare = tab();
		bare.start();
		openBank();
		assertNull(bare.word());
		bare.press();
		closeBank();
		bare.stop();
		// There, but switched off.
		when(plugins.isPluginActive(bankTags)).thenReturn(false);
		tab.start();
		openBank();
		assertNull(tab.word());
		tab.press();
		closeBank();
		opened(0);
		verify(bankTags, never()).closeBankTag();
		assertNotNull("the marks go on", list.mark(COINS));
		// Switched on again: it works at the next opening.
		when(plugins.isPluginActive(bankTags)).thenReturn(true);
		openBank();
		opened(1);
	}

	@Test
	public void switchedOffEverythingIsGone()
	{
		game.bank(COINS, 5000);
		takes(take(100, COINS));
		tab.start();
		openBank();
		assertEquals(TakeTab.NAME, active);
		tab.stop();
		assertNull(active);
		assertTrue(registered.isEmpty());
		assertNull(tab.word());
		tab.press();
		closeBank();
		openBank();
		opened(1);
		assertTrue("nothing listens any more", later.isEmpty());
		// Not ours: it stays.
		tab.start();
		active = "my potions";
		tab.stop();
		assertEquals("my potions", active);
	}

	/** RuneLite's own way of loading plugins, with the real Bank Tags. off: the player has Bank Tags switched off. */
	private BankTagsPlugin load(boolean off, Map<String, String> settings) throws Exception
	{
		ConfigManager config = mock(ConfigManager.class);
		when(config.getConfig(PlannerRouteConfig.class)).thenReturn(mock(PlannerRouteConfig.class, CALLS_REAL_METHODS));
		BankTagsConfig theirs = mock(BankTagsConfig.class, CALLS_REAL_METHODS);
		doAnswer(i -> settings.put("tab", i.getArgument(0))).when(theirs).tab(anyString());
		when(config.getConfig(BankTagsConfig.class)).thenReturn(theirs);
		when(config.getConfiguration(anyString(), anyString())).thenAnswer(i -> settings.get(i.getArgument(0) + "." + i.getArgument(1)));
		settings.put(RuneLiteConfig.GROUP_NAME + ".banktagsplugin", String.valueOf(!off));
		ItemManager items = mock(ItemManager.class);
		when(items.canonicalize(anyInt())).thenAnswer(i -> i.getArgument(0));
		Injector runeLite = Guice.createInjector(b ->
		{
			b.bindConstant().annotatedWith(Names.named("developerMode")).to(false);
			b.bindConstant().annotatedWith(Names.named("safeMode")).to(false);
			b.bind(Client.class).toInstance(client);
			b.bind(ClientThread.class).toInstance(clientThread);
			b.bind(ConfigManager.class).toInstance(config);
			b.bind(Gson.class).toInstance(new Gson());
			b.bind(ClientToolbar.class).toInstance(mock(ClientToolbar.class));
			b.bind(OverlayManager.class).toInstance(mock(OverlayManager.class));
			b.bind(ItemManager.class).toInstance(items);
			b.bind(ScheduledExecutorService.class).toInstance(mock(ScheduledExecutorService.class));
			b.bind(EventBus.class).toInstance(bus);
			b.bind(KeyManager.class).toInstance(mock(KeyManager.class));
			b.bind(MouseManager.class).toInstance(mock(MouseManager.class));
			b.bind(WorldMapPointManager.class).toInstance(mock(WorldMapPointManager.class));
			b.bind(SpriteManager.class).toInstance(mock(SpriteManager.class));
			b.bind(ChatboxPanelManager.class).toInstance(mock(ChatboxPanelManager.class));
			b.bind(ChatMessageManager.class).toInstance(mock(ChatMessageManager.class));
			b.bind(GameEventManager.class).toInstance(mock(GameEventManager.class));
			b.bind(BankSearch.class).toInstance(search);
		});
		RuneLite.setInjector(runeLite);
		PluginManager manager = runeLite.getInstance(PluginManager.class);
		List<Plugin> loaded = manager.loadPlugins(Arrays.asList(PlannerRoutePlugin.class, BankTagsPlugin.class), null);
		assertEquals(2, loaded.size());
		plugin = (PlannerRoutePlugin) loaded.stream().filter(p -> p instanceof PlannerRoutePlugin).findFirst().get();
		BankTagsPlugin real = (BankTagsPlugin) loaded.stream().filter(p -> p instanceof BankTagsPlugin).findFirst().get();
		SwingUtilities.invokeAndWait(net.runelite.client.ui.laf.RuneLiteLAF::setup);
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				assertEquals(!off, manager.startPlugin(real));
				assertTrue("ours starts either way", manager.startPlugin(plugin));
			}
			catch (Exception e)
			{
				throw new IllegalStateException(e);
			}
		});
		run();
		assertEquals(!off, manager.isPluginActive(real));
		return real;
	}

	/** The question that the game's own script puts to Bank Tags for each thing in the bank. */
	private boolean passes(int item)
	{
		int[] numbers = {-1, item};
		when(client.getIntStack()).thenReturn(numbers);
		when(client.getIntStackSize()).thenReturn(2);
		when(client.getObjectStack()).thenReturn(new Object[]{""});
		when(client.getObjectStackSize()).thenReturn(1);
		ScriptCallbackEvent e = new ScriptCallbackEvent();
		e.setEventName("bankSearchFilter");
		bus.post(e);
		return numbers[0] != 0;
	}

	@Test
	public void theRealBankTagsFiltersTheBankWithIt() throws Exception
	{
		Map<String, String> settings = new HashMap<>();
		// The player's own tag on something else, and one on the coins.
		settings.put("banktags.item_" + LOGS, "wood");
		settings.put("banktags.item_" + COINS, "money");
		BankTagsPlugin real = load(false, settings);
		TakeTab ours = plugin.getInjector().getInstance(TakeTab.class);
		assertSame(real, ours.service);
		assertSame("the one that Bank Tags itself uses, not a second one", real.getInjector().getInstance(TagManager.class), ours.tags);
		BankList theList = plugin.getInjector().getInstance(BankList.class);
		theList.start(game.bag);
		java.lang.reflect.Field t = PlannerRoutePlugin.class.getDeclaredField("tracker");
		t.setAccessible(true);
		t.set(plugin, tracker);
		theList.add((x, s) -> Collections.singletonList(take(100, COINS)));
		game.bank(COINS, 5000, LOGS, 3, COINS + MadeUp.PLACEHOLDER, 0);
		open = true;
		ours.look();
		assertTrue("no filter yet", passes(LOGS));
		Map<String, String> saved = new HashMap<>(settings);
		ours.press();
		assertEquals(TakeTab.NAME, real.getActiveTag());
		assertTrue(passes(COINS));
		assertFalse(passes(LOGS));
		assertFalse("asked with the number of the placeholder itself", passes(COINS + MadeUp.PLACEHOLDER));
		// A click on a tab of the game: Bank Tags closes ours by itself.
		MenuEntry entry = mock(MenuEntry.class);
		when(entry.getOption()).thenReturn("View tab");
		when(entry.getType()).thenReturn(MenuAction.CC_OP);
		bus.post(new MenuOptionClicked(entry));
		assertNull(real.getActiveTag());
		assertTrue(passes(LOGS));
		ours.press();
		bus.post(new WidgetClosed(InterfaceID.BANKMAIN, 0, true));
		assertNull(real.getActiveTag());
		assertEquals("Bank Tags keeps the name of the last tab", TakeTab.NAME, settings.get("tab"));
		open = false;
		run();
		assertEquals("and we have it forget ours", "", settings.remove("tab"));
		assertEquals("nothing else is written", saved, settings);
		open = true;
		ours.look();
		ours.press();
		SwingUtilities.invokeAndWait(plugin::shutDown);
		assertNull(real.getActiveTag());
		assertTrue(passes(LOGS));
	}

	@Test
	public void oursLoadsAndWorksWithTheRealBankTagsSwitchedOff() throws Exception
	{
		Map<String, String> settings = new HashMap<>();
		BankTagsPlugin real = load(true, settings);
		TakeTab ours = plugin.getInjector().getInstance(TakeTab.class);
		assertSame(real, ours.service);
		game.bank(COINS, 5000);
		openBank();
		assertNull(ours.word());
		ours.press();
		closeBank();
		SwingUtilities.invokeAndWait(plugin::shutDown);
		assertNull(real.getActiveTag());
		assertNull("nothing written", settings.get("tab"));
	}
}
