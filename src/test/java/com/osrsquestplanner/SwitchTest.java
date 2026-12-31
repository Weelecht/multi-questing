package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.text;
import static com.osrsquestplanner.TestData.visit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.AdditionalMatchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.Gson;
import com.google.inject.Guice;
import com.google.inject.Injector;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.WorldType;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The Switch button, which takes Quest Helper to the quest of the plan. The whole plugin with a stand-in for the game, as in PluginTest,
 * and a stand-in for Quest Helper: one that answers a request as the bridge in our developer client does, or one that never says a word,
 * as the Quest Helper of the Plugin Hub.
 */
public class SwitchTest
{
	private static final int CALM = 0x1e462d;
	private static final int BRIGHT = 0xc8961e;
	private static final int GREY = 0x303030;

	private final Client client = mock(Client.class);
	private final EventBus bus = new EventBus();
	private final PluginManager plugins = mock(PluginManager.class);
	private final ConfigManager settings = mock(ConfigManager.class);
	private final PlannerRouteConfig config = mock(PlannerRouteConfig.class, CALLS_REAL_METHODS);
	private final ClientToolbar toolbar = mock(ClientToolbar.class);
	private final Player me = mock(Player.class);
	private final Map<String, String> saved = new HashMap<>();
	private final List<PluginMessage> sent = new ArrayList<>();
	/** What went to the clipboard. */
	private final List<String> copied = new ArrayList<>();
	/** The clock of the plugin: the pulse of the button is at its brightest. */
	private long time = 6_000_000L + ButtonRow.PULSE / 2;
	private Injector injector;
	private PlannerRoutePlugin plugin;

	// The stand-in for Quest Helper.
	/** It answers a request, as the bridge does. */
	private boolean listens;
	/** The quest it has open. */
	private String shows;
	/** How often its own page was asked for. */
	private int pages;
	/** It does not close a quest when asked to. */
	private boolean keeps;

	@Subscribe
	public void onPluginMessage(PluginMessage m)
	{
		sent.add(m);
		if (listens && m.getNamespace().equals("questhelper") && m.getName().equals("start"))
		{
			shows = (String) m.getData().get("quest");
			pages += Boolean.TRUE.equals(m.getData().get("page")) ? 1 : 0;
			says(shows);
		}
		else if (listens && m.getNamespace().equals("questhelper") && m.getName().equals("stop"))
		{
			// As the bridge: it closes the quest that is named, if that one is open, and says what it shows then.
			if (!keeps && m.getData().get("quest").equals(shows))
			{
				shows = null;
			}
			says(shows);
		}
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
		when(client.getIntStack()).thenReturn(new int[]{1});
		when(client.getRealSkillLevel(any())).thenReturn(1);
		when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS));
		when(client.getLocalPlayer()).thenReturn(me);
		when(me.getName()).thenReturn("Durial321");
		when(settings.getConfig(PlannerRouteConfig.class)).thenReturn(config);
		when(settings.getRSProfileKey()).thenReturn("profile-key-77");
		when(settings.getRSProfileConfiguration(anyString(), anyString())).thenAnswer(i -> saved.get(i.getArgument(1)));
		doAnswer(i -> saved.put(i.getArgument(1), i.getArgument(2))).when(settings).setRSProfileConfiguration(anyString(), anyString(), any());
		doAnswer(i -> saved.remove(i.getArgument(1))).when(settings).unsetRSProfileConfiguration(anyString(), anyString());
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
		plugin.clock = () -> time;
		plugin.clipboard = words ->
		{
			copied.add(words);
			return true;
		};
	}

	/** Nothing of Quest Helper's is ever changed. */
	@After
	public void onlyOurOwnSettings()
	{
		verify(settings, never()).setConfiguration(not(eq(PlannerRouteConfig.GROUP)), anyString(), anyString());
		verify(settings, never()).unsetConfiguration(not(eq(PlannerRouteConfig.GROUP)), anyString());
		verify(settings, never()).setRSProfileConfiguration(not(eq(PlannerRouteConfig.GROUP)), anyString(), any());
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
			time += 600;
			bus.post(new GameTick());
		}
	}

	/** The requests to Quest Helper so far. */
	private List<PluginMessage> starts()
	{
		return sent.stream().filter(m -> m.getNamespace().equals("questhelper") && m.getName().equals("start")).collect(Collectors.toList());
	}

	/** Quest Helper says which quest it shows; null for none. */
	private void says(String quest)
	{
		Map<String, Object> data = new HashMap<>();
		if (quest != null)
		{
			data.put("quest", quest);
		}
		bus.post(new PluginMessage("questhelper", "selected", data));
	}

	/** The player picks a quest in Quest Helper by hand, or closes it there with null. */
	private void picks(String quest)
	{
		shows = quest;
		says(quest);
	}

	private PlannerRoutePanel panel()
	{
		org.mockito.ArgumentCaptor<NavigationButton> b = org.mockito.ArgumentCaptor.forClass(NavigationButton.class);
		verify(toolbar).addNavigation(b.capture());
		return (PlannerRoutePanel) b.getValue().getPanel();
	}

	/** Whether the Switch button of the side panel pulses, after everything waiting for Swing is done: the panel is brought up to date there. */
	private boolean sideFlashes() throws Exception
	{
		PlannerRoutePanel panel = panel();
		SwingUtilities.invokeAndWait(() ->
		{
		});
		return panel.flashes();
	}

	/** The Switch button of the side panel, as it is after everything waiting for Swing is done. */
	private JButton sideButton() throws Exception
	{
		JButton[] found = new JButton[1];
		PlannerRoutePanel panel = panel();
		SwingUtilities.invokeAndWait(() -> found[0] = find(panel));
		assertTrue("the side panel has a Switch button", found[0] != null);
		return found[0];
	}

	private static JButton find(java.awt.Container in)
	{
		for (java.awt.Component c : in.getComponents())
		{
			if (c instanceof JButton && StepOverlay.SWITCH.equals(((JButton) c).getText()))
			{
				return (JButton) c;
			}
			JButton inside = c instanceof java.awt.Container ? find((java.awt.Container) c) : null;
			if (inside != null)
			{
				return inside;
			}
		}
		return null;
	}

	private Graphics2D paper(BufferedImage image)
	{
		Graphics2D g = image.createGraphics();
		g.setFont(net.runelite.client.ui.FontManager.getRunescapeFont());
		return g;
	}

	/** Move the mouse to a button of the box and press it with this mouse button. @return whether the click was kept from the game */
	private boolean click(String name, int button)
	{
		StepOverlay overlay = plugin.box();
		Graphics2D g = paper(new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB));
		MenuEntry walk = mock(MenuEntry.class);
		when(walk.getType()).thenReturn(MenuAction.WALK);
		Menu menu = mock(Menu.class);
		when(menu.getMenuEntries()).thenReturn(new MenuEntry[]{walk});
		when(client.getMenu()).thenReturn(menu);
		overlay.render(g);
		Rectangle b = overlay.buttons().button(name);
		when(client.getMouseCanvasPosition()).thenReturn(new net.runelite.api.Point((int) b.getCenterX(), (int) b.getCenterY()));
		overlay.render(g);
		boolean taken = overlay.mouse.mousePressed(new MouseEvent(new JPanel(), MouseEvent.MOUSE_PRESSED, 0, 0, (int) b.getCenterX(), (int) b.getCenterY(), 1, false, button)).isConsumed();
		when(client.getMouseCanvasPosition()).thenReturn(null);
		overlay.render(g);
		return taken;
	}

	/** Sets the clock to where the pulse of the button is at its brightest. */
	private void brightest()
	{
		time += (ButtonRow.PULSE / 2 - time % ButtonRow.PULSE + ButtonRow.PULSE) % ButtonRow.PULSE;
	}

	private void press()
	{
		assertTrue("the click is ours", click(StepOverlay.SWITCH, MouseEvent.BUTTON1));
	}

	/** The colour of a button's face in the box, as it is drawn now and with the mouse elsewhere. */
	private int face(String name)
	{
		BufferedImage image = new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = paper(image);
		plugin.box().render(g);
		plugin.box().render(g);
		Rectangle b = plugin.box().buttons().button(name);
		return image.getRGB(b.x + 2, b.y + 2) & 0xffffff;
	}

	/** Everything that the box says, in one line. */
	private String words()
	{
		Graphics2D real = paper(new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB));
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

	/** A picture of the box, and of the top of the side panel, to look at. They are in the build folder. */
	private void picture(String name) throws Exception
	{
		File out = new File(System.getProperty("pictures"));
		out.mkdirs();
		BufferedImage box = new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = paper(box);
		Dimension d = null;
		for (int i = 0; i < 3; i++) // in the game it is drawn all the time: only then does everything have its place and size
		{
			g.setColor(new java.awt.Color(70, 90, 60));
			g.fillRect(0, 0, 260, 420);
			d = plugin.box().render(g);
		}
		assertTrue("the box is " + d, d != null && d.height < 400);
		ImageIO.write(box.getSubimage(0, 0, Math.min(260, d.width), d.height), "png", new File(out, name + "-box.png"));
		PlannerRoutePanel panel = panel();
		SwingUtilities.invokeAndWait(() ->
		{
		});
		SwingUtilities.invokeAndWait(() ->
		{
			int wide = net.runelite.client.ui.PluginPanel.PANEL_WIDTH + net.runelite.client.ui.PluginPanel.SCROLLBAR_WIDTH;
			panel.setSize(wide, 330);
			for (int i = 0; i < 2; i++)
			{
				forget(panel);
				layout(panel);
			}
			BufferedImage side = new BufferedImage(wide, 330, BufferedImage.TYPE_INT_RGB);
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

	/** A click on an entry that Quest Helper added to one of the game's menus. */
	private void menu(String option, String target)
	{
		MenuEntry e = mock(MenuEntry.class);
		when(e.getOption()).thenReturn(option);
		when(e.getTarget()).thenReturn(target);
		when(e.getType()).thenReturn(MenuAction.RUNELITE);
		bus.post(new MenuOptionClicked(e));
	}

	/**
	 * Where the switch works by itself it goes on doing so: Quest Helper opens each quest of the plan with its page, and the button never
	 * draws the eye. It is there, left of the arrows, for when Quest Helper is not on the right quest.
	 */
	@Test
	public void staysCalmWhileTheSwitchWorksByItself() throws Exception
	{
		listens = true;
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1"));
		for (int i = 0; i < 40; i++)
		{
			ticks(1);
			assertFalse("at tick " + i, plugin.shown().toSwitch.flash || plugin.shown().toSwitch.due);
		}
		assertEquals("Rune Mysteries", shows);
		assertEquals("asked once, by itself", 1, starts().size());
		assertEquals("with its page, as this part begins", 1, pages);
		assertTrue(plugin.shown().lead.told);
		assertEquals("there to press all the same", "Rune Mysteries", plugin.shown().toSwitch.quest);
		assertEquals(CALM, face(StepOverlay.SWITCH));
		plugin.new Actions().done();
		for (int i = 0; i < 40; i++)
		{
			ticks(1);
			assertFalse("at tick " + i, plugin.shown().toSwitch.flash);
		}
		assertEquals("Cook's Assistant", shows);
		assertEquals(2, starts().size());
		assertEquals(2, pages);
		assertTrue(plugin.lastAsk(), plugin.lastAsk().startsWith("Asked for Cook's Assistant ") && plugin.lastAsk().endsWith(" (by itself, with its page): Quest Helper shows Cook's Assistant"));

		// The button: left of the arrows, in the same row, of the same size.
		StepOverlay overlay = plugin.box();
		overlay.render(paper(new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB)));
		Rectangle to = overlay.buttons().button(StepOverlay.SWITCH);
		Rectangle back = overlay.buttons().button(StepOverlay.BACK);
		Rectangle forward = overlay.buttons().button(StepOverlay.FORWARD);
		assertTrue("Switch, back, forward", to.getMaxX() < back.x && back.getMaxX() < forward.x);
		assertEquals("in one row", back.y, to.y);
		assertEquals("of one height", back.height, to.height);
		assertEquals("of one width", back.width, to.width);
		assertTrue("inside the box", to.x >= 0 && forward.getMaxX() <= 240);
		JButton side = sideButton();
		assertTrue(side.isEnabled());
		assertFalse(sideFlashes());
		assertEquals("what the mouse reads on it", plugin.lastAsk(), side.getToolTipText(null));
		picture("switch-calm");

		// Pressed all the same: Quest Helper shows its page again, and is not asked to start the quest anew by anything but that one request.
		press();
		assertEquals(3, starts().size());
		assertEquals(3, pages);
		assertTrue(copied.isEmpty());
		assertNull("it listens: nothing to say", plugin.shown().toSwitch.said);
		ticks(1);
		assertTrue(plugin.lastAsk(), plugin.lastAsk().contains("(Switch pressed, with its page): Quest Helper shows Cook's Assistant"));
	}

	/** While the mouse is on the button, a few words beside it say where a press goes and what was asked last. */
	@Test
	public void saysBesideTheMouseWhatWasAskedLast() throws Exception
	{
		listens = true;
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-4"));
		ticks(Conductor.SETTLE + 3);
		StepOverlay overlay = plugin.box();
		Graphics2D g = paper(new BufferedImage(260, 420, BufferedImage.TYPE_INT_ARGB));
		MenuEntry walk = mock(MenuEntry.class);
		when(walk.getType()).thenReturn(MenuAction.WALK);
		Menu menu = mock(Menu.class);
		when(menu.getMenuEntries()).thenReturn(new MenuEntry[]{walk});
		when(client.getMenu()).thenReturn(menu);
		overlay.render(g);
		TooltipManager tips = injector.getInstance(TooltipManager.class);
		assertTrue("nothing while the mouse is elsewhere", tips.getTooltips().isEmpty());
		Rectangle b = overlay.buttons().button(StepOverlay.SWITCH);
		when(client.getMouseCanvasPosition()).thenReturn(new net.runelite.api.Point((int) b.getCenterX(), (int) b.getCenterY()));
		overlay.render(g);
		overlay.render(g);
		assertFalse(tips.getTooltips().isEmpty());
		String tip = tips.getTooltips().get(tips.getTooltips().size() - 1).getText();
		assertTrue(tip, tip.startsWith("Quest Helper goes to Rune Mysteries</br>Asked for Rune Mysteries ") && tip.contains("Quest Helper shows Rune Mysteries") && tip.endsWith("</br>Right click: copy the last requests"));
	}

	/**
	 * The switch by itself is lost: a request and its repeat get no answer. The button draws the eye, but never in a fight and not when
	 * the player switched that off. A press repairs it at once. The words in the box stay as they are through all of it.
	 */
	@Test
	public void flashesWhenTheSwitchIsLostAndAPressRepairsIt() throws Exception
	{
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1"));
		says(null); // as the bridge does at the start: somebody listens
		ticks(Conductor.SETTLE + Conductor.LOST);
		assertFalse("the repeat may still be answered", plugin.shown().toSwitch.flash);
		ticks(2);
		Shown s = plugin.shown();
		assertTrue(s.toSwitch.due && s.toSwitch.flash);
		assertEquals("Rune Mysteries", s.toSwitch.quest);
		assertNull("it listens: no word about opening the quest by hand", s.lead.open);
		assertTrue("Quest Helper guides all the same", s.lead.helper);
		String before = words();
		brightest();
		assertEquals("the pulse at its brightest", BRIGHT, face(StepOverlay.SWITCH));
		time += ButtonRow.PULSE / 2;
		assertEquals("and half a round later the button's own colour", CALM, face(StepOverlay.SWITCH));
		time += ButtonRow.PULSE / 4;
		int between = face(StepOverlay.SWITCH);
		assertTrue("no jump: a colour in between, " + Integer.toHexString(between), between != CALM && between != BRIGHT);
		time += ButtonRow.PULSE / 4;
		assertTrue(sideFlashes());
		picture("switch-flash");

		when(me.getHealthScale()).thenReturn(30);
		ticks(1);
		assertFalse("never in a fight", plugin.shown().toSwitch.flash || plugin.shown().toSwitch.due);
		assertEquals(CALM, face(StepOverlay.SWITCH));
		when(me.getHealthScale()).thenReturn(-1);
		ticks(1);
		assertTrue(plugin.shown().toSwitch.flash);

		when(config.flashSwitch()).thenReturn(false);
		ticks(1);
		assertFalse("switched off in the settings", plugin.shown().toSwitch.flash);
		assertTrue("still time to press", plugin.shown().toSwitch.due);
		assertEquals(CALM, face(StepOverlay.SWITCH));
		assertFalse(sideFlashes());
		when(config.flashSwitch()).thenReturn(true);
		ticks(1);
		assertTrue(plugin.shown().toSwitch.flash);

		listens = true;
		int asked = starts().size();
		press();
		assertEquals("asked at once", asked + 1, starts().size());
		assertEquals("Rune Mysteries", shows);
		assertEquals("with its page", Boolean.TRUE, starts().get(asked).getData().get("page"));
		assertFalse("pressed: calm at once", plugin.shown().toSwitch.flash);
		assertTrue("it listens: nothing for the clipboard", copied.isEmpty());
		assertNull(plugin.shown().toSwitch.said);
		ticks(1);
		assertTrue(plugin.shown().lead.told);
		assertEquals("the words in the box never changed", before, words());
		assertTrue(plugin.lastAsk(), plugin.lastAsk().contains("(Switch pressed, with its page): Quest Helper shows Rune Mysteries"));
		for (int i = 0; i < 30; i++)
		{
			ticks(1);
			assertFalse(plugin.shown().toSwitch.flash);
		}
		assertEquals("nothing more was asked", asked + 1, starts().size());
	}

	/**
	 * The player chose another quest in Quest Helper: the route waits, and the box says how to return. A press, in the box or in the side
	 * panel, takes Quest Helper back to the quest of the plan and the route goes on.
	 */
	@Test
	public void returnsFromAQuestThePlayerChose() throws Exception
	{
		listens = true;
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1"));
		ticks(Conductor.SETTLE + 3);
		assertEquals("Rune Mysteries", shows);
		picks("Dragon Slayer I");
		ticks(1);
		assertTrue(plugin.shown().lead.paused);
		assertTrue(words(), words().contains("The route waits: you chose Dragon Slayer I in Quest Helper.") && words().contains(Shown.RETURN));
		assertEquals("the quest of the plan is there to press", "Rune Mysteries", plugin.shown().toSwitch.quest);
		assertFalse("just chosen: not yet", plugin.shown().toSwitch.flash);
		ticks(Conductor.LOST + 1);
		assertTrue(plugin.shown().toSwitch.flash);
		brightest();
		picture("switch-waits");
		int asked = starts().size();
		press();
		assertFalse("back on the route", plugin.shown().lead.paused);
		assertEquals(asked + 1, starts().size());
		assertEquals("Rune Mysteries", shows);
		ticks(1);
		assertTrue(plugin.shown().lead.told);
		assertFalse(plugin.shown().toSwitch.flash);
		assertFalse(words(), words().contains("The route waits"));

		// The same with the button of the side panel.
		picks("Dragon Slayer I");
		ticks(1);
		assertTrue(plugin.shown().lead.paused);
		JButton side = sideButton();
		SwingUtilities.invokeAndWait(side::doClick);
		assertFalse(plugin.shown().lead.paused);
		assertEquals("Rune Mysteries", shows);
		ticks(1);
		assertTrue(plugin.shown().lead.told);
	}

	/**
	 * The Quest Helper of the Plugin Hub never answers. The box asks to open the quest there and says the shortest way; that stays until
	 * the player has done it. A press sends the same request, puts the quest's name on the clipboard, and says so for some seconds. It
	 * counts as "the player has it open": calm until the plan's next quest. Starting the quest from the game's quest list counts too.
	 */
	@Test
	public void copiesTheNameWhereQuestHelperCannotBeTold() throws Exception
	{
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1"));
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		for (int i = 0; i < 2 * Conductor.SLOW; i++)
		{
			ticks(1);
			assertEquals("for the player who has not done it yet", "Rune Mysteries", plugin.shown().lead.open);
			assertTrue(plugin.shown().toSwitch.flash);
		}
		assertTrue(words(), words().contains("Quest Helper: open Rune Mysteries") && words().contains("Right-click it in your quest list, or press Switch."));
		brightest();
		assertEquals(BRIGHT, face(StepOverlay.SWITCH));
		picture("switch-by-hand");
		int asked = starts().size();
		press();
		assertEquals("the same request, so that it works by itself once Quest Helper listens", asked + 1, starts().size());
		assertEquals("Rune Mysteries", starts().get(asked).getData().get("quest"));
		assertEquals("Quest Helper's own name, which its search box finds", Collections.singletonList("Rune Mysteries"), copied);
		Shown s = plugin.shown();
		assertEquals(Shown.COPIED, s.toSwitch.said);
		assertNull("the press counts as: the player has it open", s.lead.open);
		assertFalse(s.toSwitch.flash);
		assertTrue(words(), words().contains("Name copied. Paste it in Quest Helper's search.") && words().contains("Quest Helper: Rune Mysteries") && !words().contains(Shown.OPEN));
		assertEquals(CALM, face(StepOverlay.SWITCH));
		picture("switch-copied");
		ticks(PlannerRoutePlugin.SAID_TICKS - 1);
		assertEquals("for some seconds", Shown.COPIED, plugin.shown().toSwitch.said);
		ticks(1);
		assertNull(plugin.shown().toSwitch.said);
		for (int i = 0; i < 2 * Conductor.SLOW; i++)
		{
			ticks(1);
			assertFalse("calm for the rest of this quest", plugin.shown().toSwitch.flash || plugin.shown().lead.open != null);
		}

		plugin.new Actions().done();
		ticks(1);
		assertEquals("the plan's next quest", "Cook's Assistant", plugin.shown().lead.open);
		assertTrue(plugin.shown().toSwitch.flash);
		// Quest Helper's own entry in the game's quest list: we see the click, and that is enough.
		menu("Start Quest Helper", "<col=ff9040>Cook's Assistant</col>");
		ticks(1);
		assertNull(plugin.shown().lead.open);
		assertFalse(plugin.shown().toSwitch.flash);
		assertEquals("nothing more on the clipboard", 1, copied.size());
		// Another quest started there: ours is not open any more.
		menu("Start Quest Helper", "<col=ff9040>Dragon Slayer I</col>");
		ticks(1);
		assertEquals("Cook's Assistant", plugin.shown().lead.open);
		assertTrue(plugin.shown().toSwitch.flash);
	}

	/** Nothing to switch to: the button is grey, and a press only says why. The click is kept from the game all the same. */
	@Test
	public void isGreyWhenThereIsNothingToSwitchTo() throws Exception
	{
		install("Shortest Path");
		load(visit("Rune Mysteries", "1-4"));
		ticks(3);
		assertNull(plugin.shown().toSwitch.quest);
		assertFalse(plugin.shown().toSwitch.flash);
		assertEquals(GREY, face(StepOverlay.SWITCH));
		assertFalse(sideButton().isEnabled());
		press();
		assertTrue(starts().isEmpty());
		assertTrue(copied.isEmpty());
		assertEquals("Quest Helper is not installed or is switched off.", plugin.shown().toSwitch.said);
		assertTrue(words(), words().contains("Quest Helper is not installed or is switched off."));
		picture("switch-grey");
		ticks(PlannerRoutePlugin.SAID_TICKS);
		assertNull(plugin.shown().toSwitch.said);

		// Quest Helper is there, but the player chose our own steps.
		when(config.guiding()).thenReturn(PlannerRouteConfig.Guiding.OWN);
		install("Quest Helper");
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		assertNull(plugin.shown().toSwitch.quest);
		assertEquals(GREY, face(StepOverlay.SWITCH));
		press();
		assertEquals("Quest Helper is not asked: our own steps are chosen in the settings.", plugin.shown().toSwitch.said);
		assertTrue(starts().isEmpty());

		// With Quest Helper as the guide there is something to switch to.
		when(config.guiding()).thenReturn(PlannerRouteConfig.Guiding.AUTO);
		ticks(1);
		assertEquals("Rune Mysteries", plugin.shown().toSwitch.quest);
		assertTrue(sideButton().isEnabled());
	}

	/**
	 * For finding faults: a right click on Switch copies the last requests to Quest Helper and what came back, with one line about how
	 * things stand. Names of quests only: not the character and nothing else of the account. Nothing is asked of Quest Helper by it.
	 */
	@Test
	public void aRightClickCopiesTheLastRequests() throws Exception
	{
		listens = true;
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1"));
		ticks(Conductor.SETTLE + 3);
		picks("Dragon Slayer I");
		ticks(2);
		press();
		ticks(5);
		int asked = starts().size();
		assertTrue("the click is ours", click(StepOverlay.SWITCH, MouseEvent.BUTTON3));
		assertEquals("nothing asked by it", asked, starts().size());
		assertEquals(1, copied.size());
		String words = copied.get(0);
		String[] rows = words.split("\n");
		assertEquals(words, Asks.HEAD, rows[0]);
		assertTrue(words, rows[1].startsWith("Asked for Rune Mysteries ") && rows[1].endsWith(" (by itself, with its page): Quest Helper shows Rune Mysteries"));
		assertTrue(words, rows[2].startsWith("Not asked, ") && rows[2].endsWith(": Quest Helper shows Dragon Slayer I"));
		assertTrue(words, rows[3].startsWith("Asked for Rune Mysteries 3 seconds ago (Switch pressed, with its page): Quest Helper shows Rune Mysteries"));
		assertEquals(words, "Now: the plan wants Rune Mysteries; Quest Helper shows Rune Mysteries.", rows[4]);
		assertEquals(5, rows.length);
		assertFalse("not the character, not the account", words.contains("Durial321") || words.contains("profile-key-77"));
		assertEquals(PlannerRoutePlugin.COPIED_ASKS, plugin.shown().toSwitch.said);

		// The same from the side panel. A right click there is not a press.
		JButton side = sideButton();
		SwingUtilities.invokeAndWait(() ->
		{
			for (java.awt.event.MouseListener l : side.getMouseListeners())
			{
				l.mousePressed(new MouseEvent(side, MouseEvent.MOUSE_PRESSED, 0, 0, 5, 5, 1, false, MouseEvent.BUTTON3));
			}
		});
		assertEquals(2, copied.size());
		assertEquals(asked, starts().size());

		// A right click on the arrows is the game's.
		assertFalse(click(StepOverlay.BACK, MouseEvent.BUTTON3));
		assertEquals(2, copied.size());
	}

	/**
	 * Quest Helper's own page comes up when a part of a quest begins: once for each part, never during a fight, and not when the player
	 * switched it off. The quest itself opens all the same.
	 */
	@Test
	public void thePageWaitsForTheEndOfAFightAndCanBeSwitchedOff() throws Exception
	{
		listens = true;
		install("Quest Helper");
		when(me.getHealthScale()).thenReturn(30);
		load(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1"));
		ticks(Conductor.SETTLE + 20);
		assertEquals("the quest opens", "Rune Mysteries", shows);
		assertEquals("its page not, in a fight", 0, pages);
		assertEquals(1, starts().size());
		when(me.getHealthScale()).thenReturn(-1);
		ticks(2);
		assertEquals("after the fight", 1, pages);
		assertEquals(2, starts().size());
		ticks(30);
		assertEquals("once for this part", 1, pages);
		assertEquals(2, starts().size());

		// The player closes the quest in Quest Helper: it opens again, without its page.
		picks(null);
		ticks(Conductor.SLOW);
		assertEquals("Rune Mysteries", shows);
		assertEquals(1, pages);

		when(config.helperPage()).thenReturn(false);
		plugin.new Actions().done();
		ticks(5);
		assertEquals("Cook's Assistant", shows);
		assertEquals("switched off in the settings", 1, pages);
	}

	// Quest Helper is on the quest of the plan, or on none.

	/** Two quests with something to pick up between them, which is not for Quest Helper. */
	private static final String BETWEEN = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":["
		+ "{\"n\":1,\"place\":\"Place 1\",\"at\":[3200,3200,0],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]},"
		+ "{\"n\":2,\"place\":\"Place 2\",\"at\":[3230,3230,0],\"pickups\":[{\"item\":\"Rope\",\"quantity\":1,\"stock\":1,\"how\":\"spawn\",\"at\":[3230,3230,0]}],"
		+ "\"visits\":[{\"quest\":\"Cook's Assistant\",\"steps\":\"1\"}]}]}";
	/** Something to pick up first, then a quest. */
	private static final String GET_FIRST = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":["
		+ "{\"n\":1,\"place\":\"Place 1\",\"at\":[3200,3200,0],\"pickups\":[{\"item\":\"Rope\",\"quantity\":1,\"stock\":1,\"how\":\"spawn\",\"at\":[3200,3200,0]}],"
		+ "\"visits\":[{\"quest\":\"Cook's Assistant\",\"steps\":\"1\"}]}]}";

	/** The requests to close a quest so far. */
	private List<PluginMessage> stops()
	{
		return sent.stream().filter(m -> m.getNamespace().equals("questhelper") && m.getName().equals("stop")).collect(Collectors.toList());
	}

	/** This part of the plan is done: on to what comes next, past the journey to it. */
	private void done()
	{
		plugin.new Actions().done();
		while (plugin.tracker().current() != null && plugin.tracker().current().kind == Line.Kind.TRAVEL)
		{
			plugin.new Actions().done();
		}
	}

	/** The game says something in the chat box. */
	private void game(String words)
	{
		ChatMessage m = new ChatMessage();
		m.setType(ChatMessageType.GAMEMESSAGE);
		m.setMessage(words);
		bus.post(m);
	}

	/**
	 * Something to get between two quests: Quest Helper would go on pointing at the quest that the plan has left. After a moment it is
	 * put away, by our own request, so the route does not wait. The next quest of the plan opens by itself.
	 */
	@Test
	public void putsQuestHelperAwayWhileThePlanGetsSomething() throws Exception
	{
		listens = true;
		install("Quest Helper");
		SwingUtilities.invokeAndWait(() -> plugin.loadText(BETWEEN));
		ticks(Conductor.SETTLE + 3);
		assertEquals("Rune Mysteries", shows);
		done();
		assertEquals(Line.Kind.PICKUP, plugin.tracker().current().kind);
		for (int i = 0; i < Conductor.AWAY; i++)
		{
			ticks(1);
			assertEquals("a moment first, at tick " + i, "Rune Mysteries", shows);
		}
		ticks(1);
		assertNull("put away", shows);
		assertEquals(1, stops().size());
		assertEquals("Rune Mysteries", stops().get(0).getData().get("quest"));
		ticks(1);
		assertFalse("our own doing: the route does not wait", plugin.shown().lead.paused);
		assertFalse(words(), words().contains("The route waits"));
		assertNull("nothing to switch to", plugin.shown().toSwitch.quest);
		assertEquals(GREY, face(StepOverlay.SWITCH));
		assertTrue(plugin.lastAsk(), plugin.lastAsk().startsWith("Asked to close Rune Mysteries ") && plugin.lastAsk().endsWith(" (by itself): Quest Helper shows no quest"));
		ticks(3 * Conductor.SLOW);
		assertEquals("asked once", 1, stops().size());
		assertNull("nothing to close by hand", plugin.shown().close);
		// The thing is there: on to the next quest, which opens by itself.
		done();
		ticks(2);
		assertEquals("Cook's Assistant", shows);
		assertEquals(2, starts().size());
		assertTrue(plugin.shown().lead.told);
		assertFalse(plugin.shown().toSwitch.flash);
	}

	/**
	 * Three quests under way at once. At each change Quest Helper goes to the quest of the plan by itself, with one request, and the
	 * route never waits. Nothing is closed in between: one quest takes the place of the other.
	 */
	@Test
	public void followsThePlanThroughThreeQuestsUnderWay() throws Exception
	{
		listens = true;
		install("Quest Helper");
		String[][] plan = {visit("Rune Mysteries", "1-2"), visit("Cook's Assistant", "1"), visit("Sheep Shearer", "1-2"), visit("Rune Mysteries", "3-4"), visit("Sheep Shearer", "3"), visit("Cook's Assistant", "2")};
		load(plan);
		for (int i = 0; i < plan.length; i++)
		{
			ticks(i == 0 ? Conductor.SETTLE + 2 : 2);
			assertEquals("at part " + i, plan[i][0], shows);
			assertEquals("one request for each change", i + 1, starts().size());
			ticks(30);
			assertEquals(i + 1, starts().size());
			assertTrue(stops().isEmpty());
			assertFalse(plugin.shown().lead.paused);
			assertFalse(plugin.shown().toSwitch.flash);
			assertTrue(plugin.shown().lead.told);
			done();
		}
	}

	/**
	 * Signing in, Quest Helper opens the quest it had before by itself. That is no choice of the player: it goes to the quest of the
	 * plan at once, or is put away after a moment when the plan is at something that is not for it.
	 */
	@Test
	public void atSignInAnotherQuestIsOpen() throws Exception
	{
		listens = true;
		install("Quest Helper");
		load(visit("Rune Mysteries", "1-4"));
		picks("Sheep Shearer");
		ticks(Conductor.SETTLE + 2);
		assertEquals("Rune Mysteries", shows);
		assertEquals(1, starts().size());
		assertFalse(plugin.shown().lead.paused);
	}

	/** The same while the plan is at something to get. */
	@Test
	public void atSignInAQuestIsOpenThatThePlanDoesNotNeed() throws Exception
	{
		listens = true;
		install("Quest Helper");
		SwingUtilities.invokeAndWait(() -> plugin.loadText(GET_FIRST));
		assertEquals(Line.Kind.PICKUP, plugin.tracker().current().kind);
		picks("Sheep Shearer");
		ticks(Conductor.SETTLE + Conductor.AWAY);
		assertEquals("a moment first", "Sheep Shearer", shows);
		assertTrue(stops().isEmpty());
		ticks(1);
		assertNull(shows);
		assertEquals(1, stops().size());
		ticks(1);
		assertFalse(plugin.shown().lead.paused);
		done();
		ticks(2);
		assertEquals("Cook's Assistant", shows);
	}

	/**
	 * What the player opens in Quest Helper by their own hand stays, also while the plan gets something: the route waits, and nothing
	 * is closed. A quest of the route counts as the player's choice too, until the plan comes to it.
	 */
	@Test
	public void leavesAloneWhatThePlayerOpenedByHand() throws Exception
	{
		listens = true;
		install("Quest Helper");
		SwingUtilities.invokeAndWait(() -> plugin.loadText(BETWEEN));
		ticks(Conductor.SETTLE + 3);
		done();
		ticks(3);
		picks("Dragon Slayer I");
		ticks(Conductor.AWAY + 3 * Conductor.SLOW);
		assertEquals("a quest that is not in the route", "Dragon Slayer I", shows);
		assertTrue(stops().isEmpty());
		assertTrue(plugin.shown().lead.paused);
		picks("Cook's Assistant");
		ticks(Conductor.AWAY + 3 * Conductor.SLOW);
		assertEquals("a quest of the route", "Cook's Assistant", shows);
		assertTrue(stops().isEmpty());
		assertTrue(plugin.shown().lead.paused);
		done();
		ticks(2);
		assertFalse("the plan has come to it", plugin.shown().lead.paused);
		assertEquals("Cook's Assistant", shows);
		assertTrue(plugin.shown().lead.told);
	}

	/** A Quest Helper that does not close the quest is asked a few times, then left alone. The route does not wait for it. */
	@Test
	public void doesNotPullAtQuestHelper() throws Exception
	{
		listens = true;
		keeps = true;
		install("Quest Helper");
		SwingUtilities.invokeAndWait(() -> plugin.loadText(BETWEEN));
		ticks(Conductor.SETTLE + 3);
		done();
		ticks(6 * Conductor.SLOW);
		assertEquals(Conductor.STOPS, stops().size());
		assertEquals("Rune Mysteries", shows);
		assertFalse(plugin.shown().lead.paused);
		assertTrue(plugin.lastAsk(), plugin.lastAsk().startsWith("Asked to close Rune Mysteries ") && plugin.lastAsk().endsWith(" (by itself): Quest Helper shows Rune Mysteries"));
	}

	/**
	 * The game says that a quest began, and Quest Helper opens it by itself, as its "Auto start helper" does when no quest is open
	 * there. Not the player's choice: the route does not wait, and the quest is put away after a moment like any other.
	 */
	@Test
	public void aQuestThatQuestHelperOpensByItselfIsPutAway() throws Exception
	{
		listens = true;
		install("Quest Helper");
		SwingUtilities.invokeAndWait(() -> plugin.loadText(BETWEEN));
		ticks(Conductor.SETTLE + 3);
		done();
		ticks(Conductor.AWAY + 2);
		assertNull(shows);
		game("You've started a new quest: <col=0000ff>Sheep Shearer</col>");
		picks("Sheep Shearer");
		ticks(2);
		assertFalse("not the player's choice", plugin.shown().lead.paused);
		ticks(Conductor.AWAY);
		assertNull("put away again", shows);
		assertEquals(2, stops().size());
		assertFalse(plugin.shown().lead.paused);
	}

	/**
	 * The Quest Helper of the Plugin Hub cannot be told to close a quest. The box asks for it once, for a short while, a moment after
	 * the plan has left the quest, and says how. At the next quest it asks to open that one.
	 */
	@Test
	public void asksToCloseTheQuestWhereQuestHelperCannotBeTold() throws Exception
	{
		install("Quest Helper");
		SwingUtilities.invokeAndWait(() -> plugin.loadText(BETWEEN));
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		assertTrue(words(), words().contains("Quest Helper: open Rune Mysteries"));
		press();
		ticks(PlannerRoutePlugin.SAID_TICKS + 1);
		assertFalse(words(), words().contains(Shown.OPEN));
		done();
		ticks(Conductor.AWAY);
		assertNull("a moment first", plugin.shown().close);
		ticks(1);
		assertEquals("Rune Mysteries", plugin.shown().close);
		assertTrue(words(), words().contains("Quest Helper: close Rune Mysteries") && words().contains("Not needed now."));
		assertTrue("nothing can be asked of it", stops().isEmpty());
		assertFalse(plugin.shown().toSwitch.flash);
		picture("switch-close");
		ticks(Conductor.CLOSE_LINE - 1);
		assertEquals("Rune Mysteries", plugin.shown().close);
		ticks(1);
		assertNull("for a short while", plugin.shown().close);
		assertFalse(words(), words().contains(Shown.CLOSE));
		ticks(3 * Conductor.SLOW);
		assertNull("and once", plugin.shown().close);
		done();
		ticks(2);
		assertTrue(words(), words().contains("Quest Helper: open Cook's Assistant"));
		assertTrue(plugin.shown().toSwitch.flash);
	}

	/** The player closes it from the game's quest list, where Quest Helper adds "Stop Quest Helper": the line goes at once. */
	@Test
	public void theLineGoesWhenThePlayerClosesItFromTheQuestList() throws Exception
	{
		install("Quest Helper");
		SwingUtilities.invokeAndWait(() -> plugin.loadText(BETWEEN));
		ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		menu("Start Quest Helper", "<col=ff9040>Rune Mysteries</col>");
		ticks(1);
		assertFalse(words(), words().contains(Shown.OPEN));
		done();
		ticks(Conductor.AWAY + 1);
		assertEquals("Rune Mysteries", plugin.shown().close);
		menu("Stop Quest Helper", "<col=ff9040>Rune Mysteries</col>");
		ticks(1);
		assertNull(plugin.shown().close);
	}
}
