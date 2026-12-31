package com.osrsquestplanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.ItemLayer;
import net.runelite.api.NPC;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Point;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.WallObjectDespawned;
import net.runelite.api.events.WallObjectSpawned;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;
import org.junit.Before;
import org.junit.Test;

/** The marks in the world with a made-up area around the player: who and what gets an outline, in which colour, and how long finding it takes. */
public class MarksTest
{
	/** Where the loaded area begins on the map. The player stands in the middle of it. */
	static final int BASE = 3136;
	private static final Color GREEN = new Color(64, 224, 128);
	private static final Color GREY = new Color(205, 205, 205);

	private final Client client = mock(Client.class);
	private final WorldView view = mock(WorldView.class);
	private final net.runelite.api.Scene area = mock(net.runelite.api.Scene.class);
	private final Tile[][][] tiles = new Tile[4][104][104];
	private final EventBus bus = new EventBus();
	private final Scene scene = mock(Scene.class);
	private final PlannerRoutePlugin plugin = mock(PlannerRoutePlugin.class);
	private final PlannerRouteConfig config = mock(PlannerRouteConfig.class, CALLS_REAL_METHODS);
	private final ModelOutlineRenderer outlines = mock(ModelOutlineRenderer.class);
	private final Map<Integer, ObjectComposition> shapes = new HashMap<>();
	private final Set<Integer> theirPeople = new HashSet<>();
	private final Set<Integer> theirObjects = new HashSet<>();
	private final Graphics2D g = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB).createGraphics();
	private Spot here = new Spot(3200, 3200, 0);
	private int reach = 28;
	private Marks marks;
	private SceneOverlay overlay;

	@Before
	public void start()
	{
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getTopLevelWorldView()).thenReturn(view);
		when(client.getWorldView(anyInt())).thenReturn(view);
		when(view.getId()).thenReturn(WorldView.TOPLEVEL);
		when(view.getBaseX()).thenReturn(BASE);
		when(view.getBaseY()).thenReturn(BASE);
		when(view.getSizeX()).thenReturn(104);
		when(view.getSizeY()).thenReturn(104);
		when(view.contains(any(WorldPoint.class))).thenReturn(true);
		when(view.getScene()).thenReturn(area);
		when(area.getTiles()).thenReturn(tiles);
		when(client.getObjectDefinition(anyInt())).thenAnswer(i -> shapes.get((int) i.getArgument(0)));
		marks = new Marks(client, bus, scene, new Starts(client));
		marks.start();
		overlay = new SceneOverlay(client, plugin, config, outlines, scene, new Starts(client), marks);
		when(plugin.shown()).thenReturn(Shown.of(ComingTest.route("", "1-2"), new Bag(), null));
		// The tile of a place is drawn with the game's own camera, which is not here.
		doReturn(false).when(config).tile();
	}

	private static LocalPoint local(int x, int y)
	{
		return new LocalPoint((x - BASE) * 128 + 64, (y - BASE) * 128 + 64, WorldView.TOPLEVEL);
	}

	private Tile tile(int x, int y, int plane)
	{
		Tile t = tiles[plane][x - BASE][y - BASE];
		if (t == null)
		{
			t = mock(Tile.class);
			when(t.getPlane()).thenReturn(plane);
			when(t.getLocalLocation()).thenReturn(local(x, y));
			tiles[plane][x - BASE][y - BASE] = t;
		}
		return t;
	}

	/** Somebody walks into the loaded area. */
	private NPC person(int id, String name, int x, int y)
	{
		NPC n = mock(NPC.class);
		when(n.getId()).thenReturn(id);
		when(n.getName()).thenReturn(name);
		when(n.getLocalLocation()).thenReturn(local(x, y));
		net.runelite.api.NPCComposition shape = mock(net.runelite.api.NPCComposition.class);
		when(n.getTransformedComposition()).thenReturn(shape);
		bus.post(new NpcSpawned(n));
		return n;
	}

	/** An object on one tile, such as a chest, a ladder or a rock. */
	private GameObject thing(int id, int x, int y, int plane)
	{
		GameObject o = mock(GameObject.class);
		when(o.getId()).thenReturn(id);
		when(o.getPlane()).thenReturn(plane);
		when(o.getLocalLocation()).thenReturn(local(x, y));
		when(o.getSceneMinLocation()).thenReturn(new Point(x - BASE, y - BASE));
		when(o.getSceneMaxLocation()).thenReturn(new Point(x - BASE, y - BASE));
		Tile t = tile(x, y, plane);
		GameObject[] before = t.getGameObjects();
		GameObject[] all = before == null ? new GameObject[1] : Arrays.copyOf(before, before.length + 1);
		all[all.length - 1] = o;
		when(t.getGameObjects()).thenReturn(all);
		GameObjectSpawned e = new GameObjectSpawned();
		e.setTile(t);
		e.setGameObject(o);
		bus.post(e);
		return o;
	}

	/** A door or a gate. */
	private WallObject wall(int id, int x, int y, int plane)
	{
		WallObject w = mock(WallObject.class);
		when(w.getId()).thenReturn(id);
		when(w.getPlane()).thenReturn(plane);
		when(w.getLocalLocation()).thenReturn(local(x, y));
		Tile t = tile(x, y, plane);
		when(t.getWallObject()).thenReturn(w);
		WallObjectSpawned e = new WallObjectSpawned();
		e.setTile(t);
		e.setWallObject(w);
		bus.post(e);
		return w;
	}

	private void takeAway(WallObject w, int x, int y, int plane)
	{
		Tile t = tile(x, y, plane);
		when(t.getWallObject()).thenReturn(null);
		WallObjectDespawned e = new WallObjectDespawned();
		e.setTile(t);
		e.setWallObject(w);
		bus.post(e);
	}

	/** Something on the ground. */
	private TileItem item(int id, int x, int y, int plane)
	{
		TileItem i = mock(TileItem.class);
		when(i.getId()).thenReturn(id);
		Tile t = tile(x, y, plane);
		if (t.getItemLayer() == null)
		{
			when(t.getItemLayer()).thenReturn(mock(ItemLayer.class));
		}
		bus.post(new ItemSpawned(t, i));
		return i;
	}

	private void look(List<Mark> now, List<Mark> coming)
	{
		marks.look(new Coming.Plan(now, coming, Collections.emptyList(), theirPeople, theirObjects), here, reach);
	}

	private static Mark person(int step, int... ids)
	{
		return Mark.person(ids, null, null).later(step, false);
	}

	private static List<Mark> none()
	{
		return Collections.emptyList();
	}

	private static List<Object> things(List<Marks.Seen> seen)
	{
		return seen.stream().map(s -> s.person != null ? s.person : s.object != null ? s.object : s.item != null ? s.item : s.place).collect(Collectors.toList());
	}

	/** The door on the way in the present colour, as wide as the present target; what comes later thin and light grey, each kind with its own switch. */
	@Test
	public void greenForNowAndThinGreyForLater()
	{
		WallObject door = wall(1535, 3203, 3200, 0);
		NPC ann = person(11, "Ann", 3210, 3200);
		GameObject chest = thing(21, 3215, 3201, 0);
		TileItem key = item(31, 3212, 3205, 0);
		ItemLayer layer = tile(3212, 3205, 0).getItemLayer();
		List<Mark> now = Arrays.asList(Mark.passage(new Passage(1535, "Open Door", new Spot(3202, 3200, 0), new Spot(3204, 3200, 0), 3)).present());
		List<Mark> later = Arrays.asList(person(1, 11), Mark.object(new int[]{21}, new Spot(3215, 3200, 0)).later(2, false), Mark.item(new int[]{31}).later(3, true), Mark.place(new Spot(3220, 3200, 0)).later(4, false));
		look(now, later);
		assertEquals(Arrays.asList(door), things(marks.now()));
		assertEquals("in the order in which the player comes to them", Arrays.asList(ann, chest, key, local(3220, 3200)), things(marks.coming()));
		assertNull(overlay.render(g));
		verify(outlines).drawOutline(door, 2, GREEN, 2);
		verify(outlines).drawOutline(ann, 1, GREY, 1);
		verify(outlines).drawOutline(chest, 1, GREY, 1);
		// Monsters are around the key: the warning colour of the box, not the grey.
		verify(outlines).drawOutline(layer, key, 1, Mark.WARNING, 1);
		verifyNoMoreInteractions(outlines);
		// The colours are the player's own.
		clearInvocations(outlines);
		doReturn(Color.BLUE).when(config).exactColour();
		doReturn(Color.PINK).when(config).comingColour();
		overlay.render(g);
		verify(outlines).drawOutline(door, 2, Color.BLUE, 2);
		verify(outlines).drawOutline(ann, 1, Color.PINK, 1);
		// Without coming targets the door on the way stays: it is to use now.
		clearInvocations(outlines);
		doReturn(false).when(config).coming();
		overlay.render(g);
		verify(outlines).drawOutline(door, 2, Color.BLUE, 2);
		verifyNoMoreInteractions(outlines);
		// Each kind of thing has its switch, for now and for later alike.
		clearInvocations(outlines);
		doReturn(true).when(config).coming();
		doReturn(false).when(config).objects();
		doReturn(false).when(config).people();
		overlay.render(g);
		verify(outlines).drawOutline(layer, key, 1, Mark.WARNING, 1);
		verifyNoMoreInteractions(outlines);
		// No route, nothing drawn.
		clearInvocations(outlines);
		when(plugin.shown()).thenReturn(null);
		overlay.render(g);
		verifyNoMoreInteractions(outlines);
	}

	/** A monster that has just died is in our lists until the next look. Drawing it is an error in the client, as the log of 31 December 2026 had it. */
	@Test
	public void nobodyWhoIsGoneIsDrawn()
	{
		NPC ann = person(11, "Ann", 3210, 3200);
		NPC bob = person(12, "Bob", 3211, 3200);
		NPC rat = person(13, "Rat", 3212, 3200);
		when(scene.people()).thenReturn(Collections.singletonList(ann));
		when(scene.prey()).thenReturn(Collections.singletonList(rat));
		look(none(), Arrays.asList(person(1, 12)));
		for (NPC n : Arrays.asList(ann, bob, rat))
		{
			when(n.getTransformedComposition()).thenReturn(null);
		}
		overlay.render(g);
		verifyNoMoreInteractions(outlines);
	}

	/** One person is needed now and again later: only the present colour. A grey one turns green in the tick in which its step comes up, and what is done has no mark. */
	@Test
	public void whatIsNeededNowIsNotGreyAndTurnsGreenAtOnce()
	{
		NPC ann = person(11, "Ann", 3210, 3200);
		NPC bob = person(12, "Bob", 3211, 3200);
		List<Mark> later = Arrays.asList(person(1, 11), person(2, 12));
		look(none(), later);
		assertEquals(Arrays.asList(ann, bob), things(marks.coming()));
		// Her step comes up: Scene finds her for it, and in that same look she is no coming one any more.
		when(scene.people()).thenReturn(Collections.singletonList(ann));
		look(none(), later);
		assertEquals(Arrays.asList(bob), things(marks.coming()));
		overlay.render(g);
		verify(outlines).drawOutline(ann, 2, GREEN, 2);
		verify(outlines).drawOutline(bob, 1, GREY, 1);
		verify(outlines, never()).drawOutline(ann, 1, GREY, 1);
		// Done, and Bob's step is the present one: nothing is left for either as a coming one.
		when(scene.people()).thenReturn(Collections.singletonList(bob));
		look(none(), none());
		assertTrue(marks.coming().isEmpty());
		// Somebody who leaves loses the outline at once, not at the next look.
		when(scene.people()).thenReturn(Collections.emptyList());
		look(none(), later);
		assertEquals(Arrays.asList(ann, bob), things(marks.coming()));
		bus.post(new NpcDespawned(ann));
		assertEquals(Arrays.asList(bob), things(marks.coming()));
	}

	/** Two ladders with the same number side by side: the one where the way goes. Stairs that go both ways say which way. Never by the number alone. */
	@Test
	public void ofTwoLaddersTheOneOnTheWay()
	{
		GameObject west = thing(17385, 3205, 3200, 0);
		GameObject east = thing(17385, 3207, 3200, 0);
		thing(17385, 3220, 3210, 0);
		GameObject stairs = thing(16671, 3205, 3204, 0);
		Passage down = new Passage(17385, "Climb-down Ladder", new Spot(3208, 3200, 0), new Spot(3208, 9600, 0), 4);
		look(Arrays.asList(Mark.passage(down).present()), none());
		assertEquals(Arrays.asList(east), things(marks.now()));
		assertEquals("Down", marks.now().get(0).mark.label);
		Passage other = new Passage(17385, "Climb-down Ladder", new Spot(3204, 3200, 0), new Spot(3204, 9600, 0), 4);
		look(Arrays.asList(Mark.passage(other).present()), none());
		assertEquals(Arrays.asList(west), things(marks.now()));
		Passage up = new Passage(16671, "Climb Staircase", new Spot(3205, 3203, 0), new Spot(3205, 3203, 1), 2);
		look(Arrays.asList(Mark.passage(up).present()), Arrays.asList(Mark.passage(down).later(1, false)));
		assertEquals(Arrays.asList(stairs), things(marks.now()));
		assertEquals("Up", marks.now().get(0).mark.label);
		assertEquals(Arrays.asList(east), things(marks.coming()));
		// The way goes through a ladder somewhere else: none of these is it, whatever their number.
		Passage elsewhere = new Passage(17385, "Climb-down Ladder", new Spot(3190, 3190, 0), new Spot(3190, 9590, 0), 4);
		look(Arrays.asList(Mark.passage(elsewhere).present()), none());
		assertTrue(marks.now().isEmpty());
	}

	/** A door has two shapes. Marked while it is the one to open; not when it stands open, in both ways the game has for that. */
	@Test
	public void aDoorOpenAndClosed()
	{
		// One object that changes its shape: 99 looks like 100 when it is closed, and like 101 when it is open.
		ObjectComposition closed = mock(ObjectComposition.class);
		when(closed.getId()).thenReturn(100);
		ObjectComposition open = mock(ObjectComposition.class);
		when(open.getId()).thenReturn(101);
		ObjectComposition both = mock(ObjectComposition.class);
		when(both.getImpostorIds()).thenReturn(new int[]{100, 101});
		when(both.getImpostor()).thenReturn(closed);
		shapes.put(99, both);
		WallObject door = wall(99, 3203, 3200, 0);
		List<Mark> through = Arrays.asList(Mark.passage(new Passage(100, "Open Door", new Spot(3202, 3200, 0), new Spot(3204, 3200, 0), 3)).present());
		look(through, none());
		assertEquals(Arrays.asList(door), things(marks.now()));
		when(both.getImpostor()).thenReturn(open);
		look(through, none());
		assertTrue("it stands open: nothing to click", marks.now().isEmpty());
		when(both.getImpostor()).thenReturn(closed);
		look(through, none());
		assertEquals(Arrays.asList(door), things(marks.now()));
		// The other way: the game takes the closed door away and puts an open one in its place.
		WallObject shut = wall(1535, 3203, 3202, 0);
		List<Mark> second = Arrays.asList(Mark.passage(new Passage(1535, "Open Door", new Spot(3202, 3202, 0), new Spot(3204, 3202, 0), 3)).present());
		look(second, none());
		assertEquals(Arrays.asList(shut), things(marks.now()));
		takeAway(shut, 3203, 3202, 0);
		assertTrue("gone at once", marks.now().isEmpty());
		wall(1536, 3203, 3202, 0);
		look(second, none());
		assertTrue(marks.now().isEmpty());
	}

	/** Twenty cows and twenty rocks: the nearest three of each. And never more than eight grey outlines, however much there is around. */
	@Test
	public void ofTwentyCowsTheNearestFew()
	{
		List<NPC> cows = new ArrayList<>();
		List<GameObject> rocks = new ArrayList<>();
		for (int i = 0; i < 20; i++)
		{
			cows.add(person(2790, "Cow", 3221 - i, 3200));
			rocks.add(thing(11364, 3190 + i % 5, 3190 + i / 5, 0));
		}
		List<Mark> later = new ArrayList<>(Arrays.asList(person(1, 2790), Mark.object(new int[]{11364}, new Spot(3192, 3192, 0)).later(2, false)));
		look(none(), later);
		assertEquals("the nearest cows first", Arrays.asList(cows.get(19), cows.get(18), cows.get(17)), things(marks.coming()).subList(0, 3));
		assertEquals(Marks.FEW + Marks.FEW, marks.coming().size());
		assertTrue("the rocks nearest to the player", marks.coming().subList(3, 6).stream().allMatch(s -> rocks.contains(s.object) && Math.max(10 - rocks.indexOf(s.object) % 5, 10 - rocks.indexOf(s.object) / 5) <= 8));
		for (int kind = 0; kind < 4; kind++)
		{
			for (int i = 0; i < 5; i++)
			{
				person(3001 + kind, "Guard", 3195 + i, 3210 + kind);
			}
			later.add(person(3 + kind, 3001 + kind));
		}
		look(none(), later);
		assertEquals(Marks.MOST, marks.coming().size());
		assertEquals("in the order of the route: the last kinds are left out", 2, marks.coming().stream().filter(s -> s.mark.step == 3).count());
	}

	/** While Quest Helper guides, what it may be marking itself never gets an outline of ours, also not when the same thing is needed again later. */
	@Test
	public void neverOnWhatQuestHelperMarks()
	{
		person(11, "Ann", 3210, 3200);
		NPC bob = person(12, "Bob", 3211, 3200);
		thing(21, 3215, 3201, 0);
		GameObject lever = thing(22, 3216, 3201, 0);
		theirPeople.add(11);
		theirObjects.add(21);
		look(Arrays.asList(Mark.passage(new Passage(21, "Open Chest", new Spot(3215, 3200, 0), new Spot(3215, 3200, 1), 3)).present()),
			Arrays.asList(person(1, 11), person(2, 12), Mark.object(new int[]{21, 22}, new Spot(3215, 3200, 0)).later(3, false)));
		assertTrue(marks.now().isEmpty());
		assertEquals(Arrays.asList(bob, lever), things(marks.coming()));
	}

	/** Only what the player can see: within the distance of the setting, on this floor, and in the world itself. */
	@Test
	public void onlyNearAndOnThisFloor()
	{
		NPC far = person(11, "Ann", 3238, 3200);
		thing(21, 3205, 3200, 1);
		item(31, 3206, 3200, 1);
		NPC aboard = mock(NPC.class);
		when(aboard.getId()).thenReturn(11);
		when(aboard.getLocalLocation()).thenReturn(new LocalPoint(64, 64, 5));
		bus.post(new NpcSpawned(aboard));
		List<Mark> later = Arrays.asList(person(1, 11), Mark.object(new int[]{21}, new Spot(3205, 3200, 1)).later(2, false), Mark.item(new int[]{31}).later(3, false), Mark.place(new Spot(3238, 3200, 0)).later(4, false),
			Mark.place(new Spot(3201, 3200, 1)).later(5, false));
		look(none(), later);
		assertTrue(marks.coming().isEmpty());
		reach = 45;
		look(none(), later);
		assertEquals(Arrays.asList(far, local(3238, 3200)), things(marks.coming()));
		// Upstairs.
		here = new Spot(3200, 3200, 1);
		when(view.getPlane()).thenReturn(1);
		look(none(), later);
		assertEquals(4, marks.coming().size());
		assertTrue(marks.coming().stream().anyMatch(s -> s.object != null) && marks.coming().stream().anyMatch(s -> s.item != null));
	}

	/** Who sells something only around the shop, because the same keeper stands in two towns. A boat by the one who sails it. A person by name only near the place. */
	@Test
	public void aSellerOnlyAroundTheShopAndABoatByItsCrew()
	{
		NPC keeper = person(7001, "Shop keeper", 3212, 3200);
		look(none(), Arrays.asList(Mark.personAt(new int[]{7001}, new Spot(3210, 3200, 0), Mark.AROUND_PERSON).later(1, false)));
		assertEquals(Arrays.asList(keeper), things(marks.coming()));
		look(none(), Arrays.asList(Mark.personAt(new int[]{7001}, new Spot(3160, 3200, 0), Mark.AROUND_PERSON).later(1, false)));
		assertTrue("that shop is in another town", marks.coming().isEmpty());
		NPC holgart = person(7789, "Holgart", 3206, 3202);
		person(7789, "Somebody else", 3206, 3203);
		// The game has more than one number for a person: everybody of that name at that place counts.
		NPC later = person(7790, "Holgart", 3206, 3204);
		person(7791, "Holgart", 3180, 3180);
		person(7792, "Mrs Holgart", 3206, 3201);
		Mark boat = Mark.passage(new Passage(7789, "Travel Holgart", new Spot(3205, 3200, 0), new Spot(2700, 3100, 0), 9)).present();
		look(Arrays.asList(boat), none());
		assertEquals(Arrays.asList(holgart, later), things(marks.now()));
		assertEquals("what to click stands beside the one to use now", "Travel Holgart", boat.ride);
		// A later ride is thin and grey, and only the nearest of the crew.
		look(none(), Arrays.asList(boat.later(1, false)));
		assertEquals(Arrays.asList(holgart), things(marks.coming()));
		overlay.render(g);
		verify(outlines).drawOutline(holgart, 1, GREY, 1);
		// Somebody that Quest Helper marks right now is left to it.
		theirPeople.add(7789);
		look(Arrays.asList(boat), none());
		assertEquals(Arrays.asList(later), things(marks.now()));
		theirPeople.clear();
		NPC carl = person(500, "Carl", 3215, 3215);
		person(501, "Carl", 3175, 3200);
		look(none(), Arrays.asList(Mark.person(new int[0], "Carl", new Spot(3220, 3220, 0)).later(1, false)));
		assertEquals(Arrays.asList(carl), things(marks.coming()));
	}

	/** Who drops the thing to get keeps the mark that Scene gives, also while that is thin: never a grey one on top of it. */
	@Test
	public void whoIsHuntedIsNotGrey()
	{
		NPC goblin = person(3029, "Goblin", 3205, 3205);
		NPC other = person(3030, "Goblin", 3206, 3205);
		when(scene.prey()).thenReturn(Arrays.asList(goblin));
		look(none(), Arrays.asList(person(1, 3029, 3030)));
		assertEquals(Arrays.asList(other), things(marks.coming()));
	}

	/** The loaded area is read once when something new is asked for. After that the game tells what comes and goes, also when it loads another area. */
	@Test
	public void anotherAreaIsToldAgainNotSearched()
	{
		GameObject chest = thing(21, 3205, 3200, 0);
		NPC ann = person(11, "Ann", 3210, 3200);
		TileItem key = item(31, 3212, 3205, 0);
		List<Mark> later = Arrays.asList(Mark.object(new int[]{21}, new Spot(3205, 3200, 0)).later(1, false), person(2, 11), Mark.item(new int[]{31}).later(3, false));
		look(none(), later);
		assertEquals(Arrays.asList(chest, ann, key), things(marks.coming()));
		verify(area, times(2)).getTiles();
		look(none(), later);
		// The way grows shorter, and longer again: nothing new to look for.
		look(none(), later.subList(1, 2));
		assertEquals(Arrays.asList(ann), things(marks.coming()));
		look(none(), later);
		assertEquals(3, marks.coming().size());
		verify(area, times(2)).getTiles();
		GameStateChanged loading = new GameStateChanged();
		loading.setGameState(GameState.LOADING);
		bus.post(loading);
		assertTrue(marks.coming().isEmpty());
		assertEquals(0, marks.kept());
		// The game tells anew what stands and lies there. People stay until it says that they left.
		GameObject again = thing(21, 3206, 3200, 0);
		thing(55, 3207, 3200, 0);
		TileItem keyAgain = item(31, 3212, 3206, 0);
		assertEquals("only what is asked for is kept", 1, marks.kept());
		look(none(), later);
		assertEquals(Arrays.asList(again, ann, keyAgain), things(marks.coming()));
		verify(area, times(2)).getTiles();
		// Taken away by the game, such as a tree that is cut.
		GameObjectDespawned gone = new GameObjectDespawned();
		gone.setTile(tile(3206, 3200, 0));
		gone.setGameObject(again);
		bus.post(gone);
		assertEquals(Arrays.asList(ann, keyAgain), things(marks.coming()));
		// Switched off: nothing is kept, and nothing is heard any more.
		marks.stop();
		person(11, "Ann", 3211, 3200);
		look(none(), later.subList(1, 2));
		assertTrue(marks.coming().isEmpty());
	}

	@SuppressWarnings("unchecked")
	private static <T> T standIn(Class<T> type, Map<String, Object> answers)
	{
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, m, a) ->
		{
			switch (m.getName())
			{
				case "hashCode":
					return System.identityHashCode(p);
				case "equals":
					return p == a[0];
				case "toString":
					return type.getSimpleName();
				default:
					Object v = answers.get(m.getName());
					return v != null || !m.getReturnType().isPrimitive() ? v : m.getReturnType() == boolean.class ? (Object) false : (Object) 0;
			}
		});
	}

	private static Map<String, Object> answers(Object... pairs)
	{
		Map<String, Object> out = new HashMap<>();
		for (int i = 0; i < pairs.length; i += 2)
		{
			out.put((String) pairs[i], pairs[i + 1]);
		}
		return out;
	}

	/**
	 * A place as full as the game gets: 400 people, something on every tile of all four floors, 300 items on the ground, and a route that
	 * asks for 14 kinds of things. Reading the whole area happens once when the route moves on, the look once a game tick of 600 ms.
	 * The stand-ins here are slower than the game's own objects, so the game takes less.
	 */
	@Test
	public void howLongItTakes() throws Exception
	{
		// Stand-ins without a memory of what was asked of them, so that the time is the plugin's own.
		Tile[][][] full = new Tile[4][104][104];
		net.runelite.api.Scene loaded = standIn(net.runelite.api.Scene.class, answers("getTiles", full));
		WorldView world = standIn(WorldView.class, answers("getId", WorldView.TOPLEVEL, "getBaseX", BASE, "getBaseY", BASE, "getSizeX", 104, "getSizeY", 104, "getScene", loaded, "contains", true));
		Client game = standIn(Client.class, answers("getGameState", GameState.LOGGED_IN, "getTopLevelWorldView", world, "getWorldView", world));
		EventBus events = new EventBus();
		List<Tile> kinds = new ArrayList<>();
		for (int i = 0; i < 208; i++)
		{
			int x = 3140 + i % 96;
			int y = 3140 + i * 7 % 96;
			GameObject o = standIn(GameObject.class, answers("getId", 20000 + i % 52, "getLocalLocation", local(x, y), "getSceneMinLocation", new Point(x - BASE, y - BASE), "getSceneMaxLocation", new Point(x - BASE, y - BASE)));
			WallObject w = standIn(WallObject.class, answers("getId", 30000 + i % 52, "getLocalLocation", local(x, y)));
			kinds.add(standIn(Tile.class, answers("getGameObjects", new GameObject[]{o, null, null, null, null}, "getWallObject", w, "getLocalLocation", local(x, y), "getItemLayer", standIn(ItemLayer.class, answers()))));
		}
		for (int p = 0; p < 4; p++)
		{
			for (int x = 0; x < 104; x++)
			{
				for (int y = 0; y < 104; y++)
				{
					full[p][x][y] = kinds.get((x * 31 + y * 17 + p) % kinds.size());
				}
			}
		}
		Marks busy = new Marks(game, events, new Scene(game), new Starts(game));
		busy.start();
		for (int i = 0; i < 400; i++)
		{
			events.post(new NpcSpawned(standIn(NPC.class, answers("getId", 5000 + i % 40, "getName", "Guard " + i % 40, "getLocalLocation", local(3160 + i % 80, 3160 + i / 5)))));
		}
		for (int i = 0; i < 300; i++)
		{
			events.post(new ItemSpawned(kinds.get(i % kinds.size()), standIn(TileItem.class, answers("getId", 40000 + i % 30))));
		}
		List<Mark> now = Arrays.asList(Mark.passage(new Passage(30001, "Open Door", new Spot(3200, 3201, 0), new Spot(3200, 3203, 0), 3)).present());
		List<Mark> later = new ArrayList<>();
		for (int i = 0; i < 4; i++)
		{
			later.add(Mark.passage(new Passage(20010 + i, "Climb-up Ladder", new Spot(3190 + 5 * i, 3190, 0), new Spot(3190 + 5 * i, 3190, 1), 3)).later(i, false));
			later.add(person(i + 1, 5001 + i, 5020 + i));
			later.add(Mark.object(new int[]{20020 + i, 30020 + i}, new Spot(3180 + 10 * i, 3210, 0)).later(i + 1, false));
		}
		later.add(Mark.item(new int[]{40001, 40002}).later(5, false));
		Coming.Plan plan = new Coming.Plan(now, later, Collections.emptyList(), theirPeople, theirObjects);
		busy.look(plan, here, reach);
		long read = busy.lastRead();
		int kept = busy.kept();
		assertTrue("something was found: " + busy.coming().size(), busy.coming().size() >= 4);
		int rounds = 3000;
		for (int i = 0; i < rounds; i++)
		{
			busy.look(plan, here, reach);
		}
		long began = System.nanoTime();
		for (int i = 0; i < rounds; i++)
		{
			busy.look(plan, here, reach);
		}
		long each = (System.nanoTime() - began) / rounds;
		// The other 599 ms of a game tick, and every frame: the overlay only walks through the short list that was found.
		PlannerRoutePlugin quiet = mock(PlannerRoutePlugin.class, withSettings().stubOnly());
		when(quiet.shown()).thenReturn(Shown.of(ComingTest.route("", "1-2"), new Bag(), null));
		PlannerRouteConfig settings = mock(PlannerRouteConfig.class, withSettings().stubOnly().defaultAnswer(CALLS_REAL_METHODS));
		doReturn(false).when(settings).tile();
		SceneOverlay drawing = new SceneOverlay(game, quiet, settings, mock(ModelOutlineRenderer.class, withSettings().stubOnly()), new Scene(game), new Starts(game), busy);
		for (int i = 0; i < rounds; i++)
		{
			drawing.render(g);
		}
		// The best of five runs: the laptop does other things too, and those are not the plugin's time.
		long frame = Long.MAX_VALUE;
		for (int run = 0; run < 5; run++)
		{
			long draw = System.nanoTime();
			for (int i = 0; i < rounds / 5; i++)
			{
				drawing.render(g);
			}
			frame = Math.min(frame, (System.nanoTime() - draw) / (rounds / 5));
		}
		String said = String.format(java.util.Locale.ENGLISH, "Reading the loaded area once, when the route moves on (4 x 104 x 104 tiles, %d objects kept): %.1f ms.%nOne look, once a game tick (400 people, 300 items on the ground, 14 kinds of things asked for, %d outlines found): %.3f ms.%nOne frame (walking through what was found; the outlines themselves are RuneLite's): %.4f ms.%n",
			kept, read / 1e6, busy.coming().size() + busy.now().size(), each / 1e6, frame / 1e6);
		File out = new File(System.getProperty("pictures", "build/pictures"));
		out.mkdirs();
		Files.write(new File(out, "coming-speed.txt").toPath(), said.getBytes(StandardCharsets.UTF_8));
		assertTrue("a look takes " + each + " ns", each < 5_000_000);
		assertTrue("reading the area takes " + read + " ns", read < 2_000_000_000L);
		// Far below what reading the area would cost: a frame must never do that. Wide enough for a laptop that is busy with other things.
		assertTrue("a frame takes " + frame + " ns", frame < 5_000_000 && frame * 4 < read);
	}
}
