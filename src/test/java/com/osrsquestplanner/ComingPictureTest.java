package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.ItemLayer;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;
import org.junit.Test;

/**
 * A drawing of how the marks look, without the game: a made-up place seen through the game's own camera sums, with plain blocks for the
 * people and things. The plugin decides who gets which outline, as in the game; only the outlines themselves are drawn here by hand,
 * where in the game RuneLite draws them around the real models. The picture is in the build folder, under pictures.
 */
public class ComingPictureTest
{
	private static final int BASE = MarksTest.BASE;
	private static final int WIDE = 900;
	private static final int HIGH = 560;
	private static final Guide PLACE = Guide.read(GSON, new StringReader("{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"stamp\":\"t\",\"quests\":[{\"name\":\"A Made Up Quest\",\"varbit\":900,\"steps\":["
		+ "{\"n\":1,\"text\":\"Talk to Ann in her house.\",\"at\":[3193,3206,0],\"npcs\":[11],\"done\":1},"
		+ "{\"n\":2,\"text\":\"Open the chest.\",\"at\":[3191,3207,0],\"objects\":[21],\"done\":2},"
		+ "{\"n\":3,\"text\":\"Take the key.\",\"at\":[3202,3205,0],\"take\":[31],\"foes\":[{\"name\":\"Rat\",\"level\":3}],\"done\":3},"
		+ "{\"n\":4,\"text\":\"Stand on the mark.\",\"at\":[3205,3203,0],\"done\":4},"
		+ "{\"n\":5,\"text\":\"Talk to Carl upstairs.\",\"at\":[3208,3212,1],\"npc\":\"Carl\",\"done\":5},"
		+ "{\"n\":6,\"text\":\"Milk a cow.\",\"at\":[3209,3197,0],\"npcs\":[2790],\"done\":6,\"finish\":true}]}]}"));

	private final Client client = mock(Client.class);
	private final WorldView view = mock(WorldView.class);
	private final net.runelite.api.Scene area = mock(net.runelite.api.Scene.class);
	private final Tile[][][] tiles = new Tile[4][104][104];
	private final List<NPC> everybody = new ArrayList<>();
	private final Map<Object, Shape> shapes = new IdentityHashMap<>();
	/** What to paint, with how far north it is: the far things first. */
	private final List<Map.Entry<Double, Consumer<Graphics2D>>> paint = new ArrayList<>();
	private final BufferedImage image = new BufferedImage(WIDE, HIGH, BufferedImage.TYPE_INT_RGB);
	private final Graphics2D g = image.createGraphics();

	private void world()
	{
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getTopLevelWorldView()).thenReturn(view);
		when(client.getWorldView(anyInt())).thenReturn(view);
		when(view.getId()).thenReturn(WorldView.TOPLEVEL);
		when(view.isTopLevel()).thenReturn(true);
		when(view.getBaseX()).thenReturn(BASE);
		when(view.getBaseY()).thenReturn(BASE);
		when(view.getSizeX()).thenReturn(104);
		when(view.getSizeY()).thenReturn(104);
		when(view.contains(any(WorldPoint.class))).thenReturn(true);
		when(view.getScene()).thenReturn(area);
		when(view.getTileSettings()).thenReturn(new byte[4][104][104]);
		when(view.getTileHeights()).thenReturn(new int[4][105][105]);
		when(area.getTiles()).thenReturn(tiles);
		when(area.getExtendedTileSettings()).thenReturn(new byte[4][184][184]);
		@SuppressWarnings("unchecked")
		IndexedObjectSet<NPC> all = mock(IndexedObjectSet.class);
		when(all.iterator()).thenAnswer(i -> everybody.iterator());
		doAnswer(i -> all).when(view).npcs();
		// The camera: south of the player and above, looking north and down, as most people play.
		when(client.getCameraX()).thenReturn((3201 - BASE) * 128);
		when(client.getCameraY()).thenReturn((3203 - BASE) * 128 - 1141);
		when(client.getCameraZ()).thenReturn(-1500);
		when(client.getCameraPitch()).thenReturn(Perspective.SINE14.length * 300 / 2048);
		when(client.getCameraYaw()).thenReturn(0);
		when(client.getScale()).thenReturn(560);
		when(client.getViewportWidth()).thenReturn(WIDE);
		when(client.getViewportHeight()).thenReturn(HIGH);
	}

	private Point on(double x, double y, int height)
	{
		return Perspective.localToCanvas(client, new LocalPoint((int) Math.round((x - BASE) * 128), (int) Math.round((y - BASE) * 128), WorldView.TOPLEVEL), 0, height);
	}

	private static LocalPoint local(int x, int y)
	{
		return new LocalPoint((x - BASE) * 128 + 64, (y - BASE) * 128 + 64, WorldView.TOPLEVEL);
	}

	/** The outline of a block on the ground, as the camera sees it. */
	private Shape block(double x0, double y0, double x1, double y1, int height)
	{
		List<Point> corners = new ArrayList<>();
		for (double x : new double[]{x0, x1})
		{
			for (double y : new double[]{y0, y1})
			{
				for (int h : new int[]{0, height})
				{
					Point p = on(x, y, h);
					if (p != null)
					{
						corners.add(p);
					}
				}
			}
		}
		// The hull: lower half, then upper half.
		corners.sort(Comparator.comparingInt(Point::getX).thenComparingInt(Point::getY));
		List<Point> hull = new ArrayList<>();
		for (int pass = 0; pass < 2; pass++)
		{
			int start = hull.size();
			for (Point p : corners)
			{
				while (hull.size() >= start + 2 && turn(hull.get(hull.size() - 2), hull.get(hull.size() - 1), p) <= 0)
				{
					hull.remove(hull.size() - 1);
				}
				hull.add(p);
			}
			hull.remove(hull.size() - 1);
			Collections.reverse(corners);
		}
		Polygon out = new Polygon();
		hull.forEach(p -> out.addPoint(p.getX(), p.getY()));
		return out;
	}

	private static long turn(Point a, Point b, Point c)
	{
		return (long) (b.getX() - a.getX()) * (c.getY() - a.getY()) - (long) (b.getY() - a.getY()) * (c.getX() - a.getX());
	}

	private void put(Object thing, double north, Shape shape, Color fill)
	{
		shapes.put(thing, shape);
		paint.add(new java.util.AbstractMap.SimpleEntry<>(north, x ->
		{
			x.setColor(fill);
			x.fill(shape);
			x.setColor(new Color(0, 0, 0, 90));
			x.setStroke(new BasicStroke(1));
			x.draw(shape);
		}));
	}

	private Tile tile(int x, int y)
	{
		Tile t = tiles[0][x - BASE][y - BASE];
		if (t == null)
		{
			t = mock(Tile.class);
			when(t.getLocalLocation()).thenReturn(local(x, y));
			tiles[0][x - BASE][y - BASE] = t;
		}
		return t;
	}

	private NPC person(int id, String name, int x, int y, Color clothes, boolean animal)
	{
		NPC n = mock(NPC.class);
		when(n.getId()).thenReturn(id);
		when(n.getName()).thenReturn(name);
		when(n.getLocalLocation()).thenReturn(local(x, y));
		net.runelite.api.NPCComposition shape = mock(net.runelite.api.NPCComposition.class);
		when(n.getTransformedComposition()).thenReturn(shape);
		everybody.add(n);
		Area a = new Area(animal ? block(x - 0.3, y + 0.25, x + 1.2, y + 0.8, 95) : block(x + 0.3, y + 0.35, x + 0.7, y + 0.65, 150));
		Point head = animal ? on(x + 1.25, y + 0.5, 110) : on(x + 0.5, y + 0.5, 178);
		a.add(new Area(new Ellipse2D.Double(head.getX() - 7, head.getY() - 8, 14, 16)));
		put(n, y + 0.5, a, clothes);
		return n;
	}

	private GameObject thing(int id, int x, int y, Shape shape, Color fill)
	{
		GameObject o = mock(GameObject.class);
		when(o.getId()).thenReturn(id);
		when(o.getLocalLocation()).thenReturn(local(x, y));
		when(o.getSceneMinLocation()).thenReturn(new Point(x - BASE, y - BASE));
		when(o.getSceneMaxLocation()).thenReturn(new Point(x - BASE, y - BASE));
		when(tile(x, y).getGameObjects()).thenReturn(new GameObject[]{o});
		put(o, y + 0.5, shape, fill);
		return o;
	}

	private void wall(double x0, double y0, double x1, double y1)
	{
		put(new Object(), Math.max(y0, y1), block(x0, y0, x1, y1, 250), new Color(128, 122, 112));
	}

	private boolean has(Shape around, Color colour)
	{
		java.awt.Rectangle r = around.getBounds();
		for (int x = Math.max(0, r.x - 4); x < Math.min(WIDE, r.x + r.width + 4); x++)
		{
			for (int y = Math.max(0, r.y - 4); y < Math.min(HIGH, r.y + r.height + 4); y++)
			{
				Color c = new Color(image.getRGB(x, y));
				if (Math.abs(c.getRed() - colour.getRed()) + Math.abs(c.getGreen() - colour.getGreen()) + Math.abs(c.getBlue() - colour.getBlue()) < 30)
				{
					return true;
				}
			}
		}
		return false;
	}

	@Test
	public void drawsThePlace() throws Exception
	{
		world();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setColor(new Color(62, 92, 48));
		g.fillRect(0, 0, WIDE, HIGH);
		for (int x = 3184; x <= 3218; x++)
		{
			for (int y = 3192; y <= 3220; y++)
			{
				Polygon p = Perspective.getCanvasTilePoly(client, local(x, y));
				if (p != null)
				{
					boolean floor = x >= 3190 && x <= 3197 && y >= 3204 && y <= 3209;
					g.setColor(floor ? new Color(120, 96, 66) : (x + y) % 2 == 0 ? new Color(66, 98, 52) : new Color(62, 92, 48));
					g.fill(p);
				}
			}
		}
		// A house with a door, Ann and a chest in it. A key among rats, a mark on the floor, a ladder, cows, and people who have nothing to do with the route.
		wall(3190, 3209.8, 3198, 3210);
		wall(3190, 3203.9, 3190.2, 3210);
		wall(3197.8, 3203.9, 3198, 3210);
		wall(3190, 3203.9, 3194, 3204.1);
		wall(3195, 3203.9, 3198, 3204.1);
		WallObject door = mock(WallObject.class);
		when(door.getId()).thenReturn(1535);
		when(door.getLocalLocation()).thenReturn(local(3194, 3203));
		when(tile(3194, 3203).getWallObject()).thenReturn(door);
		put(door, 3203.95, block(3194, 3203.95, 3195, 3204.05, 215), new Color(122, 78, 40));
		NPC ann = person(11, "Ann", 3193, 3206, new Color(170, 70, 150), false);
		GameObject chest = thing(21, 3191, 3207, block(3191.1, 3207.2, 3191.9, 3207.8, 70), new Color(150, 104, 48));
		GameObject ladder = thing(17385, 3208, 3207, block(3208.2, 3207.4, 3208.8, 3207.6, 330), new Color(160, 124, 70));
		thing(1276, 3186, 3201, block(3186.3, 3201.3, 3186.7, 3201.7, 300), new Color(84, 62, 40));
		person(2854, "Rat", 3203, 3206, new Color(110, 100, 92), true);
		person(3010, "Guard", 3197, 3199, new Color(150, 150, 165), false);
		person(3011, "Man", 3204, 3210, new Color(90, 110, 160), false);
		List<NPC> cows = new ArrayList<>();
		int[][] field = {{3206, 3197}, {3208, 3199}, {3209, 3196}, {3211, 3198}, {3210, 3194}, {3212, 3200}};
		for (int[] at : field)
		{
			cows.add(person(2790, "Cow", at[0], at[1], new Color(104, 76, 56), true));
		}
		TileItem key = mock(TileItem.class);
		when(key.getId()).thenReturn(31);
		ItemLayer layer = mock(ItemLayer.class);
		when(tile(3202, 3205).getItemLayer()).thenReturn(layer);
		when(tile(3202, 3205).getGroundItems()).thenReturn(Collections.singletonList(key));
		put(key, 3205.5, block(3202.3, 3205.4, 3202.7, 3205.6, 8), new Color(220, 190, 60));
		// You.
		Area you = new Area(block(3200.3, 3200.35, 3200.7, 3200.65, 150));
		Point head = on(3200.5, 3200.5, 178);
		you.add(new Area(new Ellipse2D.Double(head.getX() - 7, head.getY() - 8, 14, 16)));
		put(new Object(), 3200.5, you, new Color(70, 120, 200));

		Tracker t = new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"One\",\"at\":[3200,3200,0],\"visits\":[{\"quest\":\"A Made Up Quest\",\"steps\":\"1-6\"}]}]}"), PLACE));
		TestData.Game game = new TestData.Game();
		game.here = new Spot(3200, 3200, 0);
		Scene scene = new Scene(client);
		scene.look(t.current(), Collections.emptyList());
		Marks marks = new Marks(client, new EventBus(), scene, new Starts(client));
		marks.start();
		Coming.Ask ask = new Coming.Ask();
		ask.steps = 5;
		List<Passage> way = Collections.singletonList(new Passage(1535, "Open Door", new Spot(3194, 3202, 0), new Spot(3194, 3204, 0), 3));
		Passage up = new Passage(17385, "Climb-up Ladder", new Spot(3208, 3206, 0), new Spot(3208, 3206, 1), 5);
		Coming.Plan plan = Coming.of(t, game, ask, way, l -> l.to.plane == 1 ? Collections.singletonList(up) : Collections.emptyList());
		marks.look(plan, game.here, 28);
		assertEquals("Ann is the present target", Collections.singletonList(ann), scene.people());
		assertEquals(Collections.singletonList(door), marks.now().stream().map(s -> s.object).collect(Collectors.toList()));
		assertEquals("the chest, the key, the mark on the floor, the ladder, and the three nearest cows", 7, marks.coming().size());
		assertEquals(Arrays.asList(cows.get(0), cows.get(1), cows.get(2)), marks.coming().stream().filter(s -> s.person != null).map(s -> s.person).collect(Collectors.toList()));

		paint.sort((a, b) -> Double.compare(b.getKey(), a.getKey()));
		paint.forEach(p -> p.getValue().accept(g));
		// In the game RuneLite draws the outline around the model. Here: around the block that stands for it, as wide as the plugin asks.
		ModelOutlineRenderer outlines = mock(ModelOutlineRenderer.class);
		doAnswer(i -> outline(i.getArgument(0), i.getArgument(1), i.getArgument(2))).when(outlines).drawOutline(any(Actor.class), anyInt(), any(Color.class), anyInt());
		doAnswer(i -> outline(i.getArgument(0), i.getArgument(1), i.getArgument(2))).when(outlines).drawOutline(any(TileObject.class), anyInt(), any(Color.class), anyInt());
		doAnswer(i -> outline(i.getArgument(1), i.getArgument(2), i.getArgument(3))).when(outlines).drawOutline(any(ItemLayer.class), any(TileItem.class), anyInt(), any(Color.class), anyInt());
		PlannerRoutePlugin plugin = mock(PlannerRoutePlugin.class);
		when(plugin.shown()).thenReturn(Shown.of(t, new Bag(), null));
		PlannerRouteConfig config = mock(PlannerRouteConfig.class, CALLS_REAL_METHODS);
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
		new SceneOverlay(client, plugin, config, outlines, scene, new Starts(client), marks).render(g);

		Color green = config.exactColour();
		Color grey = config.comingColour();
		assertTrue("the present target and the door on the way: the present colour", has(shapes.get(ann), green) && has(shapes.get(door), green));
		assertTrue("what comes later: light grey", has(shapes.get(chest), grey) && has(shapes.get(ladder), grey) && has(shapes.get(cows.get(0)), grey));
		assertTrue("where monsters are: the warning colour", has(shapes.get(key), Mark.WARNING));
		assertTrue("nothing on the cows further away", !has(shapes.get(cows.get(4)), grey));

		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
		g.setColor(new Color(0, 0, 0, 150));
		g.fillRect(0, HIGH - 78, 470, 78);
		String[] words = {"Green: to use now. The person of this step, and the door on the way to her.", "Light grey, thin: what the next steps are about. Chest, ladder (Up), the nearest cows, a tile.",
			"Orange, thin: comes later, with monsters around. Here the key among the rats."};
		Color[] colours = {green, grey, Mark.WARNING};
		for (int i = 0; i < words.length; i++)
		{
			g.setColor(colours[i]);
			g.setStroke(new BasicStroke(i == 0 ? 3 : 1.5f));
			g.drawRect(10, HIGH - 68 + i * 22, 16, 12);
			g.setColor(Color.WHITE);
			g.drawString(words[i], 34, HIGH - 57 + i * 22);
		}
		g.setColor(new Color(0, 0, 0, 150));
		g.fillRect(0, 0, 520, 24);
		g.setColor(Color.WHITE);
		g.drawString("Multi questing, coming targets. A drawing with blocks for people and things, not the game.", 8, 16);
		File out = new File(System.getProperty("pictures", "build/pictures"));
		out.mkdirs();
		ImageIO.write(image, "png", new File(out, "coming-targets.png"));
		g.dispose();
	}

	private Object outline(Object thing, int width, Color colour)
	{
		Shape s = shapes.get(thing);
		if (s != null)
		{
			g.setColor(new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), 70));
			g.setStroke(new BasicStroke(width * 2 + 2));
			g.draw(s);
			g.setColor(colour);
			g.setStroke(new BasicStroke(width == 1 ? 1.4f : width + 1));
			g.draw(s);
		}
		return null;
	}
}
