package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import net.runelite.api.Constants;
import net.runelite.client.ui.PluginPanel;
import org.junit.BeforeClass;
import org.junit.Test;
import static com.osrsquestplanner.StockTest.AMULET;
import static com.osrsquestplanner.StockTest.BOOTS;
import static com.osrsquestplanner.StockTest.BUCKET;
import static com.osrsquestplanner.StockTest.CHISEL;
import static com.osrsquestplanner.StockTest.FEATHER;
import static com.osrsquestplanner.StockTest.HAMMER;
import static com.osrsquestplanner.StockTest.KNIFE;
import static com.osrsquestplanner.StockTest.PLANK;
import static com.osrsquestplanner.StockTest.ROPE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The part "Items" of the side panel, without RuneLite's window and without a screen: what it lists, that its groups fold, that the search
 * field filters, and that the panel keeps the size the side bar gives it however long the list is. A picture goes to the build folder.
 */
public class ItemsTabTest
{
	private static final int WIDE = PluginPanel.PANEL_WIDTH + PluginPanel.SCROLLBAR_WIDTH;
	private static final int SMALL = Constants.GAME_FIXED_HEIGHT;
	private PlannerRoutePanel panel;

	@BeforeClass
	public static void look() throws Exception
	{
		SwingUtilities.invokeAndWait(net.runelite.client.ui.laf.RuneLiteLAF::setup);
	}

	private interface Work
	{
		void run() throws Exception;
	}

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

	/** At the first bank with something of every kind, and a bank that holds things for later. more: so many things of the player's own besides. */
	private static View view(int more)
	{
		Tracker t = new Tracker(StockTest.made(""));
		t.toggle(1);
		t.jump(0);
		java.util.Map<Integer, Integer> pack = StockTest.map(ROPE, 1, FEATHER, 40, HAMMER, 1, PLANK, 4, BUCKET, 1, CHISEL, 1);
		for (int i = 0; i < more; i++)
		{
			pack.put(20000 + i, 1);
		}
		Stock.Held h = new Stock.Held(pack, new HashMap<>(), StockTest.map(AMULET, 1, BOOTS, 1), StockTest.map(KNIFE, 1, StockTest.LOGS, 3, PLANK, 2), Math.max(0, Room.PLACES - StockTest.places(pack)));
		h.stacks = StockTest::stacks;
		h.names = id -> id == BUCKET ? "Bucket" : id >= 20000 && id < 20100 ? (id == 20003 ? "A thing of the player's own with a name that is far too long for one line of the list" : "Own thing " + (id - 20000)) : null;
		Shown s = Shown.of(t, new Bag(), null);
		s.stock = StockTest.stock(t, h, true, false);
		return new View(t, s, new HashMap<>(), true);
	}

	private void make(View v, int height) throws Exception
	{
		swing(() ->
		{
			panel = new PlannerRoutePanel(new PlannerRoutePlugin().new Actions());
			// No game in a test: a square in a colour of its own for each item, where RuneLite draws the item itself.
			panel.icons((id, n, stack) ->
			{
				BufferedImage image = new BufferedImage(36, 32, BufferedImage.TYPE_INT_ARGB);
				Graphics2D g = image.createGraphics();
				g.setColor(new Color(Color.HSBtoRGB((id % 97) / 97f, 0.6f, 0.9f)));
				g.fillRoundRect(6, 4, 24, 24, 6, 6);
				if (stack)
				{
					g.setColor(Color.YELLOW);
					g.drawString(String.valueOf(n), 1, 10);
				}
				g.dispose();
				return image;
			});
			panel.bank(null);
			panel.show(v);
			button("Items").doClick();
		});
		size(height);
	}

	private void size(int height) throws Exception
	{
		for (int i = 0; i < 3; i++)
		{
			swing(() ->
			{
				panel.setSize(WIDE, height);
				forget(panel);
				lay(panel);
			});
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

	private AbstractButton button(String name)
	{
		return all(panel, AbstractButton.class, new ArrayList<>()).stream().filter(b -> name.equals(b.getText())).findFirst().orElse(null);
	}

	private List<String> labels()
	{
		List<String> out = new ArrayList<>();
		JScrollPane list = all(panel, JScrollPane.class, new ArrayList<>()).get(0);
		all((Container) list.getViewport().getView(), JLabel.class, new ArrayList<>()).forEach(l -> out.add(l.getText()));
		return out;
	}

	private JLabel label(String start)
	{
		return all(panel, JLabel.class, new ArrayList<>()).stream().filter(l -> l.getText() != null && l.getText().startsWith(start)).findFirst().orElse(null);
	}

	private void click(JLabel l) throws Exception
	{
		swing(() ->
		{
			for (java.awt.event.MouseListener m : l.getMouseListeners())
			{
				m.mousePressed(new java.awt.event.MouseEvent(l, java.awt.event.MouseEvent.MOUSE_PRESSED, 0, 0, 1, 1, 1, false));
			}
		});
	}

	/** What the panel has to keep to, as in SideBarTest. */
	private void fits(String name) throws Exception
	{
		swing(() ->
		{
			Dimension least = panel.getMinimumSize();
			Dimension liked = panel.getPreferredSize();
			assertEquals(name + ": the width the side bar gives", WIDE, least.width);
			assertEquals(name, WIDE, liked.width);
			assertTrue(name + ": asks for a height of " + least.height + " and " + liked.height + ", so RuneLite's window would grow", least.height <= SMALL && liked.height <= SMALL);
			List<JScrollPane> scrolls = all(panel, JScrollPane.class, new ArrayList<>());
			assertEquals(name + ": one part that scrolls", 1, scrolls.size());
			JScrollPane s = scrolls.get(0);
			assertFalse(name + ": no bar to the side", s.getHorizontalScrollBar().isVisible());
			assertTrue(name + ": the list is as wide as its room: " + s.getViewport().getView().getWidth() + " in " + s.getViewport().getWidth(), s.getViewport().getView().getWidth() <= s.getViewport().getWidth());
			for (Component c : all((Container) s.getViewport().getView(), Component.class, new ArrayList<>()))
			{
				assertTrue(name + ": " + c.getClass().getSimpleName() + " sticks out to the side: " + c.getBounds() + " in " + c.getParent().getWidth(), c.getX() >= 0 && c.getX() + c.getWidth() <= c.getParent().getWidth());
			}
			for (String b : new String[]{"Stops", "Quests", "Items", "About"})
			{
				assertTrue(name + ": the button " + b + " is in sight", button(b) != null && button(b).getWidth() > 0 && button(b).getHeight() > 0);
			}
		});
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

	@Test
	public void itListsEverythingByWhenItIsNeeded() throws Exception
	{
		make(view(0), 900);
		fits("items");
		swing(() ->
		{
			List<String> all = labels();
			int now = all.indexOf("- Now (4)");
			int soon = all.indexOf("- Before the next bank (stop 3) (2)");
			int later = all.indexOf("- Can be banked (1)");
			int done = all.indexOf("- Done with (1)");
			int own = all.indexOf("+ Not in the route (1)");
			int banked = all.indexOf("+ In the bank for later (1)");
			assertTrue(all.toString(), now >= 0 && soon > now && later > soon && done > later && own > done && banked > own);
			assertTrue(all.contains("40 Feather") && all.contains("10 of 40 needed") && all.contains("Now (Alpha, used up)"));
			assertTrue(all.contains("Hammer") && all.contains("Next: in 3 steps (stop 2, Alpha)"));
			assertTrue(all.contains("Boots") && all.contains("wearing") && all.contains("next needed in 9 steps (stop 5, Gamma)"));
			assertTrue(all.contains("not needed again"));
			assertTrue("handed out by the quest before it is used: not called missing", all.contains("Key") && all.contains("from the quest") && all.contains("The quest hands it out at stop 1."));
			assertFalse("folded: the player's own things are not listed until asked for", all.contains("Bucket"));
		});
		picture("items");
		// Opened: the things are there. Folded again: gone.
		click(label("+ Not in the route"));
		size(900);
		swing(() -> assertTrue(labels().contains("Bucket") && labels().contains("- Not in the route (1)")));
		click(label("+ In the bank for later"));
		size(900);
		swing(() -> assertTrue(labels().toString(), labels().contains("3 Logs") && labels().contains("in bank")));
		picture("items-open");
		click(label("- Now"));
		size(900);
		swing(() -> assertFalse(labels().contains("40 Feather")));
		fits("folded");
	}

	@Test
	public void theSearchFieldFilters() throws Exception
	{
		make(view(0), 900);
		swing(() ->
		{
			javax.swing.JTextField search = all(panel, javax.swing.JTextField.class, new ArrayList<>()).get(0);
			search.setText("bucket");
		});
		size(900);
		swing(() ->
		{
			List<String> all = labels();
			assertTrue("found although its group is folded: " + all, all.contains("Bucket"));
			assertFalse(all.contains("40 Feather"));
		});
	}

	@Test
	public void aLongListKeepsThePanelsSize() throws Exception
	{
		for (int height : new int[]{SMALL, 900})
		{
			make(view(15), height);
			click(label("+ Not in the route"));
			size(height);
			fits("long list at " + height);
			swing(() ->
			{
				JScrollPane s = all(panel, JScrollPane.class, new ArrayList<>()).get(0);
				assertTrue("the list scrolls inside the panel", s.getViewport().getView().getHeight() > s.getViewport().getHeight());
				assertEquals(height, panel.getHeight());
			});
		}
		picture("items-long");
	}

	@Test
	public void itIsMadeAgainOnlyWhenSomethingChanged() throws Exception
	{
		View v = view(0);
		make(v, 900);
		JLabel[] first = new JLabel[1];
		swing(() -> first[0] = label("40 Feather"));
		swing(() -> panel.show(v));
		swing(() -> assertTrue("the same list", first[0] == label("40 Feather")));
		swing(() -> panel.show(view(1)));
		swing(() -> assertTrue("made again", first[0] != label("40 Feather")));
	}
}
