package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static com.osrsquestplanner.TestData.visit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.JTextComponent;
import net.runelite.api.Constants;
import net.runelite.client.ui.PluginPanel;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * The side panel alone, without RuneLite's window and without a screen. However long the route and its words are, the panel must fit in the
 * side bar: RuneLite makes its window as high as the open panel says it must be at least.
 * Pictures and a list of the sizes go to the build folder (pictures), to look at.
 */
public class SideBarTest
{
	private static final int WIDE = PluginPanel.PANEL_WIDTH + PluginPanel.SCROLLBAR_WIDTH;
	/** The game in fixed mode: the lowest window there is. */
	private static final int SMALL = Constants.GAME_FIXED_HEIGHT;
	private static final int TALL = 900;
	private static final String[] ALWAYS = {"Load route from clipboard", "Copy my account"};
	private static final String[] ROUTE = {"Done", "Back", "Skip", "Undo"};
	private static final String WORD = repeat("Supercalifragilistic", 15);

	private PlannerRoutePanel panel;
	/** What the panel asks for before it ever had a size. */
	private Dimension[] fresh;

	@BeforeClass
	public static void look() throws Exception
	{
		new File(System.getProperty("pictures", "build/pictures"), "side-sizes.txt").delete();
		SwingUtilities.invokeAndWait(net.runelite.client.ui.laf.RuneLiteLAF::setup);
	}

	private interface Work
	{
		void run() throws Exception;
	}

	/** On Swing's thread, after everything that was waiting there. */
	private static void swing(Work w) throws Exception
	{
		Throwable[] thrown = {null};
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				w.run();
			}
			catch (Throwable t)
			{
				thrown[0] = t;
			}
		});
		if (thrown[0] instanceof Error)
		{
			throw (Error) thrown[0];
		}
		if (thrown[0] != null)
		{
			throw (Exception) thrown[0];
		}
	}

	private static String repeat(String s, int n)
	{
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < n; i++)
		{
			b.append(s);
		}
		return b.toString();
	}

	private static View view(Tracker t)
	{
		return new View(t, Shown.of(t, new Bag(), null), new HashMap<>(), false);
	}

	/** Three short visits, as in a normal route. */
	private static Tracker normal()
	{
		return new Tracker(TestData.route(visit("Dragon Slayer I", "6-8"), visit("Rune Mysteries", "1-2"), visit("Cook's Assistant", "1-5")));
	}

	/** Real quests, a few steps at each stop. */
	private static Tracker longRoute(int stops)
	{
		List<Guide.Quest> quests = GUIDE.quests();
		String[][] visits = new String[stops][];
		for (int i = 0; i < stops; i++)
		{
			Guide.Quest q = quests.get(i % quests.size());
			visits[i] = visit(q.name.replace("\"", ""), "1-" + Math.min(4, q.steps()));
		}
		return new Tracker(TestData.route(visits));
	}

	/**
	 * A step of 5,000 letters with a word of 300 letters in it, 60 items of which one has a name of 300 letters, notes, monsters and answers,
	 * at a stop with a name of 300 letters, in a route of 40 stops. The tracker is at that step.
	 */
	private static Tracker extreme()
	{
		StringBuilder text = new StringBuilder("Talk to the " + WORD + " and then");
		while (text.length() < 5000)
		{
			text.append(" walk on to the next place");
		}
		StringBuilder items = new StringBuilder();
		for (int i = 0; i < 60; i++)
		{
			items.append(i == 0 ? "" : ",").append("{\"name\":\"").append(i == 7 ? WORD : i % 5 == 0 ? "A rather long name of item number " + i + " that needs a second line" : "Item " + i).append("\",\"quantity\":").append(1 + i % 3).append(",\"ids\":[").append(1000 + i).append("]}");
		}
		StringBuilder notes = new StringBuilder();
		for (int i = 0; i < 10; i++)
		{
			notes.append(i == 0 ? "" : ",").append("\"Note ").append(i).append(": bring food and keep your prayer up while you cross the bridge\"");
		}
		String guide = "{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"stamp\":\"test\",\"quests\":[{\"name\":\"Long Quest\",\"danger\":4,\"needs\":[\"" + repeat("many things to bring ", 20) + "\"],"
			+ "\"foes\":[{\"name\":\"Somebody\",\"level\":70,\"must\":false}],\"steps\":["
			+ "{\"n\":1,\"text\":\"Talk to the guide.\"},"
			+ "{\"n\":2,\"text\":\"" + text + "\",\"notes\":[" + notes + "],\"chat\":[\"1. Yes\",\"2. " + repeat("a very long answer ", 12) + "\"],\"need\":0,\"fight\":true,"
			+ "\"foes\":[{\"name\":\"Big monster\",\"level\":300,\"must\":true},{\"name\":\"" + WORD + "\",\"level\":2,\"must\":false}],\"items\":[" + items + "]},"
			+ "{\"n\":3,\"text\":\"Go back.\"}]}]}";
		StringBuilder route = new StringBuilder("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Extreme\",\"stops\":[");
		for (int i = 1; i <= 40; i++)
		{
			route.append(i == 1 ? "" : ",").append("{\"n\":").append(i).append(",\"place\":\"").append(i == 20 ? WORD : i % 7 == 0 ? "A place with a name that is far too long for one line of the list, number " + i : "Place " + i)
				.append("\",\"area\":\"").append(i == 20 ? repeat("Area ", 60) : "Area").append("\",\"at\":[3200,3200,0],\"travel\":\"").append(i == 20 ? repeat("teleport ", 40) : "walk")
				.append("\",\"pickups\":[{\"item\":\"").append(i == 20 ? WORD : "Egg").append("\",\"quantity\":3,\"how\":\"spawn\",\"from\":\"").append(i == 20 ? repeat("somewhere ", 30) : "the farm").append("\"}],")
				.append("\"visits\":[{\"quest\":\"Long Quest\",\"steps\":\"").append(i == 20 ? "1-3" : "1").append("\",\"check\":[{\"skill\":\"Attack\",\"level\":40}]},")
				.append("{\"quest\":\"Errands\",\"kind\":\"prep\",\"extra\":[{\"text\":\"").append(i == 20 ? repeat("Buy what you need and ", 40) : "Buy a rope.").append("\"}]}]}");
		}
		route.append("]}");
		Tracker t = new Tracker(Route.of(RouteFile.parse(GSON, route.toString()), Guide.read(GSON, new StringReader(guide))));
		for (int i = 0; i < t.route.lines.size(); i++)
		{
			Line l = t.route.lines.get(i);
			if (l.step != null && l.step.n == 2)
			{
				t.jump(i);
			}
		}
		assertEquals(60, Shown.of(t, new Bag(), null).needs.size());
		assertTrue(t.current().text.length() >= 5000);
		return t;
	}

	/** What a text that is no route leaves behind: the sentence of the plugin with a long piece of the pasted text in it. */
	private static String refused()
	{
		String pasted = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Here\",\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"<html><h1>" + WORD + repeat(" pasted text", 800) + "\"}]}]}";
		try
		{
			RouteFile.parse(GSON, pasted);
		}
		catch (IllegalArgumentException e)
		{
			assertTrue(e.getMessage(), e.getMessage().length() > 600);
			return e.getMessage();
		}
		throw new AssertionError("that text was read as a route");
	}

	private void make(View v, String message, int height) throws Exception
	{
		swing(() ->
		{
			panel = new PlannerRoutePanel(new PlannerRoutePlugin().new Actions());
			panel.bank(null);
			panel.show(v);
			if (message != null)
			{
				panel.say(message);
			}
			fresh = new Dimension[]{panel.getMinimumSize(), panel.getPreferredSize()};
		});
		size(height);
	}

	/** As the side bar does it: its own width and the height of the window. Twice, with what Swing still had to do in between. */
	private void size(int height) throws Exception
	{
		for (int i = 0; i < 2; i++)
		{
			swing(() ->
			{
				panel.setSize(WIDE, height);
				settle();
			});
		}
		swing(this::settle);
	}

	/** Without a window nothing lays itself out, so by hand: every part forgets the sizes it worked out, then each gets its place, from the outside in. */
	private void settle()
	{
		for (int i = 0; i < 2; i++)
		{
			forget(panel);
			lay(panel);
		}
	}

	private static void forget(Container c)
	{
		for (Component child : c.getComponents())
		{
			if (child instanceof Container)
			{
				forget((Container) child);
			}
		}
		c.invalidate();
	}

	private static void lay(Container c)
	{
		c.doLayout();
		for (Component child : c.getComponents())
		{
			if (child instanceof Container)
			{
				lay((Container) child);
			}
		}
	}

	private static <T> List<T> all(Container c, Class<T> kind, List<T> out)
	{
		for (Component child : c.getComponents())
		{
			if (kind.isInstance(child))
			{
				out.add(kind.cast(child));
			}
			if (child instanceof Container)
			{
				all((Container) child, kind, out);
			}
		}
		return out;
	}

	private <T> List<T> all(Class<T> kind)
	{
		return all(panel, kind, new ArrayList<>());
	}

	/** Where it is in the panel, or null when it or something around it is hidden, or it is not in the panel. */
	private Rectangle place(Component c)
	{
		Rectangle r = new Rectangle(0, 0, c.getWidth(), c.getHeight());
		for (Component at = c; at != panel; at = at.getParent())
		{
			if (at == null || !at.isVisible())
			{
				return null;
			}
			r.translate(at.getX(), at.getY());
		}
		return r;
	}

	/** The part of it that can be seen: inside the panel and inside every scroll area around it. Null when hidden, empty when scrolled away. */
	private Rectangle seen(Component c)
	{
		Rectangle r = place(c);
		if (r == null)
		{
			return null;
		}
		r = r.intersection(new Rectangle(0, 0, panel.getWidth(), panel.getHeight()));
		for (Component at = c.getParent(); at != panel; at = at.getParent())
		{
			if (at instanceof JViewport)
			{
				r = r.intersection(place(at));
			}
		}
		return r;
	}

	private AbstractButton button(String name)
	{
		return all(AbstractButton.class).stream().filter(b -> name.equals(b.getText())).findFirst().orElse(null);
	}

	/** The line of the current step in the list. */
	private JTextComponent current()
	{
		return all(JTextComponent.class).stream().filter(t -> t.getText().startsWith("[>] ") && place(t) != null).findFirst().orElse(null);
	}

	private JViewport list()
	{
		List<JScrollPane> scrolls = all(JScrollPane.class);
		return scrolls.isEmpty() ? null : scrolls.get(scrolls.size() - 1).getViewport();
	}

	private void picture(String name) throws Exception
	{
		File out = new File(System.getProperty("pictures", "build/pictures"));
		out.mkdirs();
		swing(() ->
		{
			BufferedImage side = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_RGB);
			Graphics2D g = side.createGraphics();
			panel.printAll(g);
			g.dispose();
			ImageIO.write(side, "png", new File(out, "side-" + name + ".png"));
		});
	}

	private void note(String line) throws Exception
	{
		File out = new File(System.getProperty("pictures", "build/pictures"));
		out.mkdirs();
		Files.write(new File(out, "side-sizes.txt").toPath(), (line + "\n").getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
	}

	/** Everything the panel has to keep to, whatever is in it. buttons: those that must be in sight. */
	private void check(String name, int height, String... buttons) throws Exception
	{
		List<String> wrong = new ArrayList<>();
		swing(() ->
		{
			Dimension least = panel.getMinimumSize();
			Dimension liked = panel.getPreferredSize();
			int lowest = 0;
			for (String b : buttons)
			{
				AbstractButton button = button(b);
				Rectangle r = button == null ? null : seen(button);
				if (r == null || button.getHeight() == 0 || r.height < button.getHeight() || r.width < button.getWidth())
				{
					wrong.add("button " + b + " is not in sight: " + (button == null ? "not there" : place(button) + " of which in sight " + r));
				}
				else
				{
					lowest = Math.max(lowest, r.y + r.height);
					if (r.y + r.height > SMALL)
					{
						wrong.add("button " + b + " ends at " + (r.y + r.height) + ", under the first " + SMALL + " pixels");
					}
				}
			}
			JViewport list = list();
			Rectangle room = list == null ? null : seen(list);
			note(name + " at " + height + ": at least " + least.width + "x" + least.height + ", likes " + liked.width + "x" + liked.height + ", lowest button ends at " + lowest
				+ ", list in sight " + (room == null ? "none" : room.width + "x" + room.height + " from " + room.y) + ", scroll areas " + all(JScrollPane.class).size());
			if (fresh[0].height > SMALL || fresh[1].height > SMALL || fresh[0].width != WIDE || fresh[1].width != WIDE)
			{
				wrong.add("before it had a size it asked for " + fresh[0].width + "x" + fresh[0].height + " at least and " + fresh[1].width + "x" + fresh[1].height + " at best");
			}
			if (least.height > SMALL || liked.height > SMALL)
			{
				wrong.add("asks for a height of " + least.height + " at least and " + liked.height + " at best: over " + SMALL + ", so RuneLite's window grows");
			}
			if (least.width != WIDE || liked.width != WIDE)
			{
				wrong.add("asks for a width of " + least.width + " at least and " + liked.width + " at best, not " + WIDE);
			}
			if (room == null || room.height < 100)
			{
				wrong.add("less than 100 pixels of the list are in sight: " + room);
			}
			if (all(JScrollPane.class).size() != 1)
			{
				wrong.add(all(JScrollPane.class).size() + " scroll areas, not one");
			}
			for (JScrollPane s : all(JScrollPane.class))
			{
				if (s.getHorizontalScrollBar().isVisible() || s.getViewport().getView().getWidth() > s.getViewport().getWidth())
				{
					wrong.add("the list is wider than its room: " + s.getViewport().getView().getWidth() + " in " + s.getViewport().getWidth());
				}
				if (s.getVerticalScrollBar().isVisible() && s.getVerticalScrollBar().getWidth() > PluginPanel.SCROLLBAR_WIDTH)
				{
					wrong.add("the scroll bar is wider than the room RuneLite leaves for it: " + s.getVerticalScrollBar().getWidth());
				}
			}
			for (JComponent c : all(JComponent.class))
			{
				Rectangle r = place(c);
				Container in = c.getParent();
				if (r != null && c.getWidth() > 0 && (r.x < 0 || r.x + r.width > WIDE || c.getX() < 0 || c.getX() + c.getWidth() > in.getWidth()))
				{
					wrong.add(c.getClass().getSimpleName() + " sticks out to the side: " + r + " in a part of " + in.getWidth() + " wide");
					break;
				}
			}
			for (JComponent c : all(JComponent.class))
			{
				if (c.getClientProperty(BasicHTML.propertyKey) != null)
				{
					wrong.add("read as HTML: " + c);
				}
			}
		});
		assertTrue(name + " at " + height + ":\n" + String.join("\n", wrong), wrong.isEmpty());
	}

	private void checkBoth(String name, View v, String message, String... buttons) throws Exception
	{
		List<String> failed = new ArrayList<>();
		for (int height : new int[]{SMALL, TALL})
		{
			make(v, message, height);
			picture(name + "-" + height);
			try
			{
				check(name, height, buttons);
			}
			catch (AssertionError e)
			{
				failed.add(e.getMessage());
			}
		}
		// What the panel says it needs, as RuneLite would then make its window.
		Dimension[] least = {null};
		swing(() -> least[0] = panel.getMinimumSize());
		size(Math.max(SMALL, Math.min(4000, least[0].height)));
		picture(name + "-as-asked");
		assertTrue(String.join("\n", failed), failed.isEmpty());
	}

	private static String[] both()
	{
		List<String> all = new ArrayList<>(Arrays.asList(ALWAYS));
		all.addAll(Arrays.asList(ROUTE));
		return all.toArray(new String[0]);
	}

	@Test
	public void noRouteFits() throws Exception
	{
		checkBoth("empty", null, null, ALWAYS);
	}

	@Test
	public void aNormalStepFits() throws Exception
	{
		checkBoth("normal", view(normal()), "Route loaded: 3 stops, 10 things to do.", both());
	}

	@Test
	public void anExtremeStepFits() throws Exception
	{
		Tracker t = extreme();
		checkBoth("extreme", view(t), "Route loaded: 40 stops, " + t.route.lines.size() + " things to do.", both());
	}

	@Test
	public void aRefusedPasteFits() throws Exception
	{
		checkBoth("refused", null, refused(), ALWAYS);
		checkBoth("refused-with-route", view(normal()), refused(), both());
		checkBoth("pasted-page", view(extreme()), "<html><body><h1>Big</h1><img src=\"http://example.invalid/x.png\">" + repeat("line\n", 300) + WORD + repeat(" and more", 3000), both());
	}

	@Test
	public void aLongRouteOpensFast() throws Exception
	{
		Tracker t = longRoute(1500);
		t.jump(t.route.firstLine(900) + 1);
		long start = System.nanoTime();
		make(view(t), null, SMALL);
		picture("long-" + SMALL);
		long first = (System.nanoTime() - start) / 1_000_000;
		start = System.nanoTime();
		for (int i = 0; i < 20; i++)
		{
			View same = view(t);
			swing(() ->
			{
				panel.show(same);
				settle();
			});
		}
		long again = (System.nanoTime() - start) / 1_000_000 / 20;
		note("long route: " + t.route.stops() + " stops, " + t.route.lines.size() + " lines: opened and drawn in " + first + " ms, shown again in " + again + " ms");
		check("long", SMALL, both());
		assertTrue("opening took " + first + " ms", first < 5000);
		assertTrue("showing it again took " + again + " ms each time", again < 500);
		swing(() ->
		{
			JTextComponent now = current();
			assertNotNull("the current step is not in the list", now);
			assertEquals("the whole line of the current step is in sight", now.getHeight(), seen(now).height);
		});
	}

	/** After loading a route the list is at the current step. It follows the route while you look at that step, and stays where you scrolled to otherwise. */
	@Test
	public void theListStaysWhereYouLook() throws Exception
	{
		Tracker t = longRoute(80);
		t.jump(t.route.firstLine(40) + 2);
		make(view(t), "Route loaded.", SMALL);
		int[] y = {0};
		swing(() ->
		{
			JTextComponent now = current();
			assertNotNull("the current step is not in the list", now);
			assertEquals("after loading, the whole line of the current step is in sight", now.getHeight(), seen(now).height);
			assertTrue("the list is not at its end", list().getViewPosition().y + list().getHeight() < list().getView().getHeight());
			y[0] = list().getViewPosition().y;
		});
		// Game ticks in which nothing about the route changes.
		for (int i = 0; i < 5; i++)
		{
			View same = view(t);
			swing(() -> panel.show(same));
			swing(this::settle);
			swing(() -> assertEquals("the list moved though nothing changed", y[0], list().getViewPosition().y));
		}
		// The route goes on, to the next stop too: the list goes along.
		for (int i = 0; i < 6; i++)
		{
			t.done();
			View next = view(t);
			swing(() -> panel.show(next));
			swing(this::settle);
			int step = i;
			swing(() ->
			{
				JTextComponent now = current();
				assertNotNull(now);
				assertEquals("the list did not follow the route at step " + step + ": the line is at " + place(now) + ", the list shows " + place(list()) + " scrolled to " + list().getViewPosition().y, now.getHeight(), seen(now).height);
			});
		}
		// The player looks at something far below. The route goes on: what is in sight stays.
		String[] top = {null};
		swing(() ->
		{
			list().setViewPosition(new java.awt.Point(0, list().getView().getHeight() - list().getHeight() - 300));
			settle();
			y[0] = list().getViewPosition().y;
			top[0] = firstInSight();
		});
		for (int i = 0; i < 8; i++)
		{
			t.done();
			View next = view(t);
			swing(() -> panel.show(next));
			swing(this::settle);
			swing(() -> assertEquals("what the player scrolled to went away", top[0], firstInSight()));
		}
		// Another route: to its current step.
		Tracker other = longRoute(60);
		other.jump(other.route.firstLine(30));
		View loaded = view(other);
		swing(() -> panel.show(loaded));
		swing(this::settle);
		swing(() ->
		{
			JTextComponent now = current();
			assertNotNull(now);
			assertEquals("after loading another route, the current step is in sight", now.getHeight(), seen(now).height);
		});
	}

	/** The first words of the list that are in sight, with how far they are from its top edge. */
	private String firstInSight()
	{
		for (javax.swing.JLabel l : all(javax.swing.JLabel.class))
		{
			Rectangle r = place(l);
			Rectangle room = place(list());
			if (r != null && r.y >= room.y && r.y < room.y + room.height && SwingUtilities.isDescendingFrom(l, list()))
			{
				return l.getText().replaceAll("\\(.*", "") + "@" + (r.y - room.y);
			}
		}
		return null;
	}

	/** Words from the clipboard are plain text, also when they look like a page. */
	@Test
	public void neverReadAsAPage() throws Exception
	{
		make(view(normal()), "<html><h1>Big</h1><a href=\"http://example.invalid\">link</a>", SMALL);
		swing(() ->
		{
			for (JComponent c : all(JComponent.class))
			{
				assertNull("read as HTML: " + c, c.getClientProperty(BasicHTML.propertyKey));
				assertTrue("a tip with pasted words: " + c.getToolTipText(), c.getToolTipText() == null || !c.getToolTipText().contains("<"));
			}
			assertTrue("the message is not there as it was written", all(JTextComponent.class).stream().anyMatch(t -> t.getText().startsWith("<html><h1>Big</h1>") && place(t) != null));
		});
	}
}
