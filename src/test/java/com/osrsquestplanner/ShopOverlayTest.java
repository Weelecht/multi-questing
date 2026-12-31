package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import org.junit.Before;
import org.junit.Test;

/** The shop window with a stand-in for the game: what is read from it, and what is drawn on it. */
public class ShopOverlayTest
{
	private static final int FEATHER = GUIDE.itemIds("Feather")[0];
	private static final int ROPE = GUIDE.itemIds("Rope")[0];
	private static final Rectangle WINDOW = new Rectangle(100, 40, 300, 200);
	private static final Rectangle LIST = new Rectangle(110, 70, 280, 100);

	private final Client client = mock(Client.class);
	private final PlannerRoutePlugin plugin = mock(PlannerRoutePlugin.class);
	private final PlannerRouteConfig config = mock(PlannerRouteConfig.class, CALLS_REAL_METHODS);
	private final ItemManager items = mock(ItemManager.class);
	private final Bag bag = new Bag();
	private final Widget list = mock(Widget.class);
	private final Widget window = mock(Widget.class);
	private final int[] cycle = {0};
	private Tracker tracker;
	private ShopOverlay overlay;
	private Widget feathers;
	private Widget rope;

	@Before
	public void start()
	{
		tracker = new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"One\",\"at\":[3200,3200,0],\"pickups\":["
			+ "{\"item\":\"Feather\",\"quantity\":12,\"stock\":12,\"how\":\"shop\",\"price\":3},{\"item\":\"Rope\",\"quantity\":2,\"stock\":2,\"how\":\"shop\",\"price\":18}],"
			+ "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]}]}"), GUIDE));
		// Every look is a new tick of the game.
		when(client.getTickCount()).thenAnswer(i -> cycle[0]++);
		when(client.getCanvasWidth()).thenReturn(765);
		when(client.getCanvasHeight()).thenReturn(503);
		when(client.getWidget(InterfaceID.Shopmain.ITEMS)).thenReturn(list);
		when(client.getWidget(InterfaceID.Shopmain.FRAME)).thenReturn(window);
		when(window.getBounds()).thenReturn(WINDOW);
		when(list.getBounds()).thenReturn(LIST);
		when(list.getId()).thenReturn(InterfaceID.Shopmain.ITEMS);
		feathers = stock(1, FEATHER, 5);
		rope = stock(2, ROPE, 10);
		Widget empty = stock(0, -1, 0);
		Widget other = stock(3, 1, 10);
		when(list.getDynamicChildren()).thenReturn(new Widget[]{empty, feathers, rope, other, null});
		when(items.canonicalize(anyInt())).thenAnswer(i -> i.getArgument(0));
		ItemComposition name = mock(ItemComposition.class);
		when(name.getName()).thenReturn("Feather pack");
		when(client.getItemDefinition(anyInt())).thenReturn(name);
		when(plugin.tracker()).thenAnswer(i -> tracker);
		when(plugin.bag()).thenReturn(bag);
		when(plugin.shown()).thenAnswer(i -> tracker == null ? null : Shown.of(tracker, bag, null));
		overlay = new ShopOverlay(client, plugin, config, items);
	}

	private Widget stock(int index, int item, int quantity)
	{
		Widget w = mock(Widget.class);
		when(w.getIndex()).thenReturn(index);
		when(w.getItemId()).thenReturn(item);
		when(w.getItemQuantity()).thenReturn(quantity);
		when(w.getId()).thenReturn(InterfaceID.Shopmain.ITEMS);
		when(w.getParent()).thenReturn(list);
		return w;
	}

	private List<String> labels()
	{
		return overlay.plan().marks.stream().map(m -> m.slot + ": " + m.label).collect(Collectors.toList());
	}

	private static Map<Integer, Integer> of(int... pairs)
	{
		Map<Integer, Integer> out = new HashMap<>();
		for (int i = 0; i < pairs.length; i += 2)
		{
			out.put(pairs[i], pairs[i + 1]);
		}
		return out;
	}

	/** What the player carries, as notes, wears and has in the bank all count, and the number changes with the next look. */
	@Test
	public void readsTheShopAndTheBag()
	{
		assertEquals(Arrays.asList("1: 12, has 5", "2: 2 more"), labels());
		assertEquals(Arrays.asList("The shop has only 5 Feather: change world or wait.", "About 72 coins short."), overlay.plan().notes);
		bag.carried(of(FEATHER, 4, 995, 100));
		assertEquals(Arrays.asList("1: 8, has 5", "2: 2 more"), labels());
		assertEquals(Arrays.asList("The shop has only 5 Feather: change world or wait."), overlay.plan().notes);
		bag.noted(of(FEATHER, 3));
		assertEquals("bank notes count", Arrays.asList("1: 5 more", "2: 2 more"), labels());
		bag.worn(of(ROPE, 2));
		assertEquals(Arrays.asList("1: 5 more"), labels());
		bag.bank(of(FEATHER, 5));
		assertTrue("the bank as it was last seen", overlay.plan().isEmpty());
		bag.bank(Collections.emptyMap());
		assertEquals("gone from the bank: back again", Arrays.asList("1: 5 more"), labels());
		bag.carried(of(FEATHER, 9, 995, 100));
		assertTrue(overlay.plan().isEmpty());
		bag.carried(of(995, 100));
		bag.noted(Collections.emptyMap());
		assertEquals("dropped", Arrays.asList("1: 12, has 5"), labels());
	}

	/** The plan is worked out once a game tick, however many pictures are drawn in it; a window that opens does not wait. */
	@Test
	public void worksThePlanOutOnceATick()
	{
		when(client.getTickCount()).thenReturn(40);
		assertEquals(Arrays.asList("1: 12, has 5", "2: 2 more"), labels());
		int reads = overlay.reads;
		bag.carried(of(FEATHER, 4));
		for (int i = 0; i < 50; i++)
		{
			overlay.plan();
		}
		assertEquals("fifty pictures, one tick", reads, overlay.reads);
		assertEquals("the bag is looked at again with the next tick", Arrays.asList("1: 12, has 5", "2: 2 more"), labels());
		when(client.getTickCount()).thenReturn(41);
		assertEquals(Arrays.asList("1: 8, has 5", "2: 2 more"), labels());
		assertEquals(reads + 1, overlay.reads);
		// The window closes and opens again within one tick: the marks are there at once.
		when(list.isHidden()).thenReturn(true);
		assertTrue(overlay.plan().isEmpty());
		when(list.isHidden()).thenReturn(false);
		assertEquals(Arrays.asList("1: 8, has 5", "2: 2 more"), labels());
		assertEquals(reads + 3, overlay.reads);
	}

	@Test
	public void staysAwayWhenItShould()
	{
		assertFalse(overlay.plan().isEmpty());
		when(config.shop()).thenReturn(false);
		assertTrue("switched off", overlay.plan().isEmpty());
		when(config.shop()).thenReturn(true);
		when(list.isHidden()).thenReturn(true);
		assertTrue("no shop is open", overlay.plan().isEmpty());
		when(list.isHidden()).thenReturn(false);
		when(client.getWidget(InterfaceID.Shopmain.ITEMS)).thenReturn(null);
		assertTrue(overlay.plan().isEmpty());
		when(client.getWidget(InterfaceID.Shopmain.ITEMS)).thenReturn(list);
		Tracker route = tracker;
		tracker = null;
		assertTrue("no route", overlay.plan().isEmpty());
		tracker = route;
		when(plugin.shown()).thenAnswer(i -> Shown.of(tracker, bag, null, new Shown.Lead(false, null, true, "Cook's Assistant", false, null), null));
		assertTrue("the player does another quest in Quest Helper", overlay.plan().isEmpty());
		when(plugin.shown()).thenAnswer(i -> Shown.of(tracker, bag, null, new Shown.Lead(true, null, false, null, false, null), null));
		assertFalse("buying is ours also while Quest Helper leads", overlay.plan().isEmpty());
	}

	private static boolean has(BufferedImage image, Rectangle in, int colour)
	{
		for (int y = Math.max(0, in.y); y < Math.min(image.getHeight(), in.y + in.height); y++)
		{
			for (int x = Math.max(0, in.x); x < Math.min(image.getWidth(), in.x + in.width); x++)
			{
				if (image.getRGB(x, y) == colour)
				{
					return true;
				}
			}
		}
		return false;
	}

	/** A frame and a number on the wanted items only; of an item that is scrolled half out of the list, only the part inside. */
	@Test
	public void drawsOnTheShopAndNowhereElse() throws Exception
	{
		BufferedImage image = new BufferedImage(765, 503, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setColor(new Color(62, 53, 41));
		g.fillRect(0, 0, 765, 503);
		g.setColor(new Color(40, 34, 26));
		g.fill(WINDOW);
		g.setFont(net.runelite.client.ui.FontManager.getRunescapeFont());
		int green = config.exactColour().getRGB();
		int orange = config.aboutColour().getRGB();
		Rectangle first = new Rectangle(120, 80, 36, 32);
		Rectangle second = new Rectangle(167, 80, 36, 32);
		Rectangle third = new Rectangle(214, 80, 36, 32);
		Rectangle half = new Rectangle(261, 150, 36, 32); // its lower part is scrolled out of the list
		overlay.renderItemOverlay(g, FEATHER, new WidgetItem(FEATHER, 5, first, feathers, null));
		overlay.renderItemOverlay(g, ROPE, new WidgetItem(ROPE, 10, second, rope, null));
		Widget unwanted = stock(3, 1, 10);
		overlay.renderItemOverlay(g, 1, new WidgetItem(1, 10, third, unwanted, null));
		assertTrue("too few in the shop: the other colour, and words", has(image, new Rectangle(118, 78, 40, 36), orange));
		assertFalse(has(image, new Rectangle(118, 78, 40, 36), green));
		assertTrue(has(image, new Rectangle(165, 78, 40, 50), green));
		assertFalse("not wanted", has(image, new Rectangle(212, 78, 40, 50), green) || has(image, new Rectangle(212, 78, 40, 50), orange));
		// The player's own items beside the shop are not for sale.
		Widget own = stock(1, FEATHER, 5);
		when(own.getId()).thenReturn(InterfaceID.Shopside.ITEMS);
		overlay.renderItemOverlay(g, FEATHER, new WidgetItem(FEATHER, 5, new Rectangle(600, 300, 36, 32), own, null));
		assertFalse(has(image, new Rectangle(590, 290, 60, 60), orange));
		// The same item again, lower down.
		Widget low = stock(2, ROPE, 10);
		overlay.renderItemOverlay(g, ROPE, new WidgetItem(ROPE, 10, half, low, null));
		assertTrue(has(image, new Rectangle(259, 148, 40, 22), green));
		assertFalse("nothing under the list", has(image, new Rectangle(250, LIST.y + LIST.height, 60, 40), green));
		assertNull("the clip is given back", g.getClip());

		BufferedImage before = new BufferedImage(765, 503, BufferedImage.TYPE_INT_ARGB);
		before.createGraphics().drawImage(image, 0, 0, null);
		for (int i = 0; i < 3; i++) // in the game it is drawn all the time
		{
			assertNull(overlay.note.render(g));
		}
		assertTrue("the list is under this narrow window", has(image, new Rectangle(WINDOW.x, WINDOW.y + WINDOW.height, 300, 200), green));
		for (int y = WINDOW.y; y < WINDOW.y + WINDOW.height; y++)
		{
			for (int x = WINDOW.x; x < WINDOW.x + WINDOW.width; x++)
			{
				assertEquals("the list never lies on the shop, at " + x + "," + y, before.getRGB(x, y), image.getRGB(x, y));
			}
		}
		File out = new File(System.getProperty("pictures", "build/pictures"));
		out.mkdirs();
		ImageIO.write(image.getSubimage(0, 0, 520, 380), "png", new File(out, "shop.png"));
		g.dispose();
	}

	@Test
	public void theListFindsAFreePlace()
	{
		Dimension size = new Dimension(150, 80);
		assertEquals("left of the window", new Point(46, 40), ShopOverlay.place(new Rectangle(200, 40, 488, 300), size, 1200, 800));
		assertEquals("no room on the left: under it", new Point(12, 324), ShopOverlay.place(new Rectangle(12, 20, 488, 300), size, 765, 503));
		assertEquals("nor under it: above", new Point(12, 316), ShopOverlay.place(new Rectangle(12, 400, 488, 300), size, 765, 720));
		assertEquals("nowhere: in its corner", new Point(16, 24), ShopOverlay.place(new Rectangle(12, 20, 488, 300), size, 765, 340));
	}
}
