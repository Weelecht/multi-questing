package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

/** What comes after the present target, for the light grey outlines: a made-up quest, so that every number in here is plain to see. */
public class ComingTest
{
	private static final int NUMBER = 900;
	/** Ann, a chest, a fight, a key on the ground among rats, a mark on the floor, Carl. Quest Helper has two more people in it: Bob and Cid. */
	static final Guide MADE_UP = Guide.read(GSON, new StringReader("{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"stamp\":\"t\",\"items\":{\"Bucket\":[1925],\"Egg\":[1944]},\"quests\":["
		+ "{\"name\":\"Made Up Quest\",\"varbit\":" + NUMBER + ",\"helpers\":[\"Made Up Quest\"],\"things\":["
		+ "{\"a\":0,\"b\":0,\"at\":[3200,3200,0],\"n\":[11],\"k\":[\"k0\"]},"
		+ "{\"a\":1,\"b\":1,\"at\":[3205,3200,0],\"o\":[21],\"k\":[\"k1\"]},"
		+ "{\"a\":1,\"b\":2,\"at\":[3207,3200,0],\"n\":[12],\"k\":[\"k2\"]},"
		+ "{\"a\":2,\"b\":2,\"f\":true,\"k\":[\"k3\"]},"
		+ "{\"a\":3,\"b\":3,\"at\":[3210,3200,0],\"t\":[31]},"
		+ "{\"a\":4,\"b\":4,\"at\":[3212,3200,0]},"
		+ "{\"a\":5,\"b\":6,\"at\":[3220,3200,0],\"n\":[13]}],\"steps\":["
		+ "{\"n\":1,\"text\":\"Talk to Ann.\",\"at\":[3200,3200,0],\"npcs\":[11],\"done\":1},"
		+ "{\"n\":2,\"text\":\"Open the chest.\",\"at\":[3205,3200,0],\"objects\":[21],\"done\":2},"
		+ "{\"n\":3,\"text\":\"Kill the rat.\",\"at\":[3206,3200,0],\"fight\":true,\"done\":3},"
		+ "{\"n\":4,\"text\":\"Take the key.\",\"at\":[3210,3200,0],\"take\":[31],\"foes\":[{\"name\":\"Rat\",\"level\":3}],\"done\":4},"
		+ "{\"n\":5,\"text\":\"Stand on the mark.\",\"at\":[3212,3200,0],\"done\":5},"
		+ "{\"n\":6,\"text\":\"Talk to Carl.\",\"at\":[3220,3200,0],\"npc\":\"Carl\",\"done\":7,\"finish\":true}]},"
		+ "{\"name\":\"Other Quest\",\"varbit\":901,\"helpers\":[\"Other Quest\"],\"things\":[{\"a\":0,\"b\":0,\"at\":[3300,3200,0],\"n\":[41]},{\"a\":1,\"b\":1,\"at\":[3302,3200,0],\"o\":[42]}],\"steps\":["
		+ "{\"n\":1,\"text\":\"Talk to Dora.\",\"at\":[3300,3200,0],\"npcs\":[41],\"done\":1},"
		+ "{\"n\":2,\"text\":\"Pull the lever.\",\"at\":[3302,3200,0],\"objects\":[42],\"done\":2,\"finish\":true}]}]}"));

	static final String BOTH = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"One\",\"at\":[3200,3200,0],%s\"visits\":[{\"quest\":\"Made Up Quest\",\"steps\":\"%s\"}]},"
		+ "{\"n\":2,\"place\":\"Two\",\"at\":[3300,3200,0],\"visits\":[{\"quest\":\"Other Quest\",\"steps\":\"1-2\"}]}]}";

	private final TestData.Game game = new TestData.Game();
	private final Coming.Ask ask = new Coming.Ask();

	static Tracker route(String pickups, String steps)
	{
		return new Tracker(Route.of(RouteFile.parse(GSON, String.format(BOTH, pickups, steps)), MADE_UP));
	}

	private Coming.Plan plan(Tracker t)
	{
		return Coming.of(t, game, ask, Collections.emptyList(), l -> Collections.emptyList());
	}

	/** Each mark in a few words: the step it is for, what it is, and "!" where monsters are. */
	static List<String> words(List<Mark> marks)
	{
		return marks.stream().map(m -> m.step + " " + m.kind.name().toLowerCase() + (m.ids.length > 0 ? " " + Arrays.toString(m.ids) : "") + (m.name != null ? " " + m.name : "")
			+ (m.kind == Mark.Kind.PLACE ? " " + m.spot.x : "") + (m.warn ? " !" : "")).collect(Collectors.toList());
	}

	/** The transports of a way, as Shortest Path tells them. */
	static Map<String, Object> transport(WorldPoint from, WorldPoint to, String object)
	{
		Map<String, Object> t = new HashMap<>();
		t.put("origin", from);
		t.put("destination", to);
		t.put("objectInfo", object);
		t.put("displayInfo", "");
		return t;
	}

	/** Our own steps: the next ones in order, each kind of thing, nothing for a fight, and the warning where monsters are. Never the present one. */
	@Test
	public void theNextStepsOfOurOwnInOrder()
	{
		ask.steps = 5;
		Tracker t = route("", "1-6");
		Coming.Plan p = plan(t);
		assertTrue(p.now.isEmpty());
		assertEquals(Arrays.asList("1 object [21]", "3 item [31] !", "4 place 3212", "5 person Carl"), words(p.coming));
		assertTrue("nothing is ever marked for a fight, also not ahead of time", p.coming.stream().noneMatch(m -> m.step == 2));
		assertTrue("none of them is to use now", p.coming.stream().noneMatch(m -> m.now));
		assertEquals("only the objects are looked for in the loaded area", new TreeSet<>(Arrays.asList(21)), new TreeSet<>(p.objects()));
		assertTrue("nothing is Quest Helper's", p.theirPeople.isEmpty() && p.theirObjects.isEmpty());
		// Fewer steps, and none.
		ask.steps = 1;
		assertEquals(Arrays.asList("1 object [21]"), words(plan(t).coming));
		ask.steps = 0;
		assertTrue(plan(t).isEmpty());
		// A step that is done has no mark any more, and the one after it is not a coming one while it is the present one.
		ask.steps = 5;
		t.done();
		assertEquals(Arrays.asList("2 item [31] !", "3 place 3212", "4 person Carl", "5 person [41]"), words(plan(t).coming));
		// In a fight nothing is marked in the world, also not what comes after it. After the fight it is back.
		t.done();
		assertTrue(t.current().fight());
		assertTrue(plan(t).isEmpty());
		t.done();
		assertEquals(Arrays.asList("1 place 3212", "2 person Carl", "3 person [41]", "4 object [42]"), words(plan(t).coming));
	}

	/**
	 * Quest Helper guides and does not tell its step, as the one of the Plugin Hub: only what belongs to a higher progress number is sure
	 * to come later. What it can show at the present number may be its own mark right now, so that never gets one of ours.
	 */
	@Test
	public void insideAQuestOfQuestHelperOnlyWhatSurelyComesLater()
	{
		ask.steps = 5;
		ask.guided = true;
		ask.helper = true;
		Tracker t = route("", "1-6");
		game.numbers.put(-NUMBER, 1);
		Coming.Plan p = plan(t);
		assertEquals("the key, the mark, Cid, and then the next quest; the fight counts as a step and has no mark", Arrays.asList("2 item [31] !", "3 place 3212", "4 person [13]", "5 person [41]"), words(p.coming));
		assertEquals("the chest may be marked by Quest Helper now", Collections.singleton(21), p.theirObjects);
		assertEquals("and so may Bob", Collections.singleton(12), p.theirPeople);
		// Not started: Ann is Quest Helper's to mark, the rest comes later.
		game.numbers.put(-NUMBER, 0);
		p = plan(t);
		assertEquals(Collections.singleton(11), p.theirPeople);
		assertEquals(Arrays.asList("1 object [21]", "2 person [12]", "4 item [31] !", "5 place 3212"), words(p.coming));
	}

	/** With the bridge Quest Helper tells its step: everything after that one in its side panel comes later, also at the same number. */
	@Test
	public void afterTheStepThatQuestHelperTells()
	{
		ask.steps = 3;
		ask.guided = true;
		ask.helper = true;
		ask.theirs = "k1";
		Tracker t = route("", "1-6");
		game.numbers.put(-NUMBER, 1);
		Coming.Plan p = plan(t);
		assertEquals("Bob at the same number, then the fight without a mark, then the key", Arrays.asList("1 person [12]", "3 item [31] !"), words(p.coming));
		assertEquals("only the chest is Quest Helper's now", Collections.singleton(21), p.theirObjects);
		assertTrue(p.theirPeople.isEmpty());
		// A step that we do not find: as if it did not tell.
		ask.theirs = "nothing";
		assertEquals("only what has a higher number; the fight is the first of the three", Arrays.asList("2 item [31] !", "3 place 3212"), words(plan(t).coming));
		// It shows a fight: nothing of ours in the world then.
		ask.theirs = "k3";
		game.numbers.put(-NUMBER, 2);
		assertTrue(plan(t).isEmpty());
	}

	/** A quest that Quest Helper will guide later: its own steps from the number at which that part begins, not ours. */
	@Test
	public void aLaterQuestOfQuestHelper()
	{
		ask.steps = 4;
		ask.guided = true;
		Tracker t = route("", "5-6");
		// We guide this part ourselves, for instance because Quest Helper shows another quest: the rest of it is ours too.
		Coming.Plan p = plan(t);
		assertEquals(Arrays.asList("1 person Carl", "2 person [41]", "3 object [42]"), words(p.coming));
		assertTrue(p.theirPeople.isEmpty());
		// The second half of a quest that is half done: nothing of the first half.
		ask.helper = true;
		game.numbers.put(-NUMBER, 3);
		t = route("", "4-6");
		assertEquals("from the progress number on, not from the start", Arrays.asList("1 place 3212", "2 person [13]", "3 person [41]", "4 object [42]"), words(plan(t).coming));
	}

	/**
	 * Something to buy comes first. It is the present goal, so it is not a coming one. What comes after it keeps its light grey
	 * outlines, as decided: only the path, the transport, the arrow and the signs on the maps wait until the player has it.
	 */
	@Test
	public void whileSomethingIsStillToBuy()
	{
		ask.steps = 5;
		Tracker t = route("\"pickups\":[{\"item\":\"Bucket\",\"quantity\":1,\"stock\":1,\"how\":\"shop\",\"from\":\"A shop\",\"at\":[3190,3200,0]},"
			+ "{\"item\":\"Egg\",\"quantity\":1,\"stock\":1,\"how\":\"spawn\",\"at\":[3195,3200,0]},"
			+ "{\"item\":\"Bucket\",\"quantity\":2,\"stock\":3,\"how\":\"shop\",\"from\":\"Another shop\",\"at\":[3197,3200,0]}],", "1-2");
		Line bucket = t.current();
		assertEquals(Line.Kind.PICKUP, bucket.kind);
		Guide.Shop shop = new Guide.Shop();
		shop.npcs = new int[]{7001};
		shop.objects = new int[]{7002};
		t.route.lines.get(2).seller = shop;
		ask.get = bucket;
		Coming.Plan p = plan(t);
		assertEquals("the egg on the ground, who sells the next thing and the stall, then the quest", Arrays.asList("1 item [1944]", "2 person [7001]", "2 object [7002]", "3 person [11]", "4 object [21]", "5 person [41]"), words(p.coming));
		Mark seller = p.coming.get(1);
		assertTrue("a seller only around the shop: the same person can be in two towns", seller.around > 0 && seller.spot.same(new Spot(3197, 3200, 0)));
		assertEquals("walks to work out for the doors on them, none of them drawn: to the egg, to the chest, to the next quest", 3, p.legs.size());
		assertFalse("the thing to buy now is not a coming one", p.coming.stream().anyMatch(m -> m.has(1925)));
	}

	/** The way to the present goal: its next door or ladder is to use now, the ones after it come later, and a teleport is nothing to click in the world. */
	@Test
	public void theNextDoorOnTheWayIsToUseNow()
	{
		ask.steps = 5;
		Tracker t = route("", "1-2");
		WorldPoint a = new WorldPoint(3190, 3200, 0);
		WorldPoint b = new WorldPoint(3191, 3200, 0);
		WorldPoint c = new WorldPoint(3195, 3200, 0);
		WorldPoint up = new WorldPoint(3195, 3200, 1);
		WorldPoint far = new WorldPoint(3000, 3000, 0);
		List<Passage> way = Passage.of(Arrays.asList(transport(far, a, ""), transport(a, b, "Open Door 1535"), transport(c, up, "Climb-up Staircase 16671")), Arrays.asList(far, a, b, c, up));
		assertEquals("the teleport is left out", 2, way.size());
		assertEquals(1535, way.get(0).id);
		assertEquals("Open Door", way.get(0).words);
		assertEquals(2, way.get(0).at);
		assertEquals(4, way.get(1).at);
		game.here = new Spot(3188, 3200, 0);
		Coming.Plan p = Coming.of(t, game, ask, way, l -> Collections.emptyList());
		assertEquals(Arrays.asList("0 passage [1535] Open Door"), words(p.now));
		assertTrue(p.now.get(0).now);
		assertNull("a door goes neither up nor down", p.now.get(0).label);
		assertEquals("the stairs first, then the steps", "0 passage [16671] Climb-up Staircase", words(p.coming).get(0));
		assertEquals("Up", p.coming.get(0).label);
		assertEquals(new TreeSet<>(Arrays.asList(21, 42, 1535, 16671)), new TreeSet<>(p.objects()));
		// Through the door: the stairs are next. The way itself forgets what lies behind (Trip).
		p = Coming.of(t, game, ask, way.subList(1, 2), l -> Collections.emptyList());
		assertEquals(Arrays.asList("0 passage [16671] Climb-up Staircase"), words(p.now));
		// Up the stairs: both ends are one square on the map, so the floor tells that they are behind.
		game.here = new Spot(3195, 3201, 1);
		p = Coming.of(t, game, ask, way.subList(1, 2), l -> Collections.emptyList());
		assertTrue(p.now.isEmpty());
		// Without coming targets the door on the way is still marked: it is to use now.
		ask.steps = 0;
		game.here = new Spot(3188, 3200, 0);
		p = Coming.of(t, game, ask, way, l -> Collections.emptyList());
		assertEquals(1, p.now.size());
		assertTrue(p.coming.isEmpty());
	}

	/** Between two coming steps: what there is to click on that walk comes before the things of the step it leads to. */
	@Test
	public void doorsOnTheWalksBetweenTheNextSteps()
	{
		ask.steps = 5;
		Tracker t = route("", "1-2");
		List<String> asked = new ArrayList<>();
		Passage ladder = new Passage(17385, "Climb-down Ladder", new Spot(3250, 3200, 0), new Spot(3250, 9600, 0), 5);
		Coming.Plan p = Coming.of(t, game, ask, Collections.emptyList(), l ->
		{
			asked.add(l.key());
			return l.to.x == 3300 ? Collections.singletonList(ladder) : Collections.emptyList();
		});
		assertEquals("one walk to the chest, one to the next quest", Arrays.asList("3200,3200,0>3205,3200,0", "3205,3200,0>3300,3200,0"), asked);
		assertEquals(Arrays.asList("1 object [21]", "2 passage [17385] Climb-down Ladder", "2 person [41]", "3 object [42]"), words(p.coming));
		assertEquals("a cave lies far to the north on the map: that is down", "Down", p.coming.get(1).label);
		assertEquals(asked, p.legs.stream().map(Ahead.Leg::key).collect(Collectors.toList()));
	}

	private static final String BY_SHIP = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Port Sarim\",\"at\":[3027,3217,0],\"visits\":[{\"quest\":\"Made Up Quest\",\"steps\":\"1\"}]},"
		+ "{\"n\":2,\"place\":\"Musa Point\",\"at\":[2952,3150,0],\"travel\":\"Ship: Port Sarim - Musa Point\",\"visits\":[{\"quest\":\"Other Quest\",\"steps\":\"1\"}]},"
		+ "{\"n\":3,\"place\":\"Mudskipper Point\",\"at\":[2996,3114,0],\"travel\":\"Fairy ring: AIQ\",\"visits\":[{\"quest\":\"Other Quest\",\"steps\":\"2\"}]}]}";

	/**
	 * Who to travel with, by the route's own words, where Shortest Path has not told the way: thin and grey while the journey comes
	 * later, the present colour once it is the journey to make, and nothing of it on the other side.
	 */
	@Test
	public void theRoutesOwnWordsSayWhoToTravelWith()
	{
		Tracker t = new Tracker(Route.of(RouteFile.parse(GSON, BY_SHIP), MADE_UP));
		ask.steps = 5;
		ask.rides = Rides.load(GSON);
		game.here = new Spot(3027, 3217, 0);
		// The step in Port Sarim is the present one, and Shortest Path has not told the walk to the next: the captain is grey.
		Coming.Plan p = Coming.of(t, game, ask, Collections.emptyList(), l -> null);
		assertTrue(p.now.isEmpty());
		assertEquals("1 passage [14979] Musa Point Captain Tobias", words(p.coming).get(0));
		assertEquals("Captain Tobias: Musa Point", p.coming.get(0).ride);
		assertEquals("where to stand", 3029, p.coming.get(0).spot.x);
		// It has told that walk: only its own words count, also when it goes another way.
		p = Coming.of(t, game, ask, Collections.emptyList(), l -> Collections.emptyList());
		assertTrue(p.coming.stream().noneMatch(m -> m.kind == Mark.Kind.PASSAGE));
		// On the journey, with no word from Shortest Path: the captain is the one to use now.
		t.done();
		assertEquals(Line.Kind.TRAVEL, t.current().kind);
		ask.own = true;
		p = Coming.of(t, game, ask, Collections.emptyList(), l -> null);
		assertEquals(Arrays.asList("0 passage [14979] Musa Point Captain Tobias"), words(p.now));
		assertTrue(p.now.get(0).now);
		assertEquals("Captain Tobias: Musa Point", p.now.get(0).ride);
		// With its word, the way that it tells: here a door first, then the ship in grey.
		ask.own = false;
		Passage door = new Passage(1535, "Open Door", new Spot(3027, 3217, 0), new Spot(3028, 3217, 0), 1);
		Passage ship = new Passage(14979, "Musa Point Captain Tobias", new Spot(3029, 3217, 0), new Spot(2956, 3146, 0), 3, "Musa Point");
		p = Coming.of(t, game, ask, Arrays.asList(door, ship), l -> null);
		assertEquals(Arrays.asList("0 passage [1535] Open Door"), words(p.now));
		assertNull(p.now.get(0).ride);
		assertEquals("0 passage [14979] Musa Point Captain Tobias", words(p.coming).get(0));
		assertEquals("Captain Tobias: Musa Point", p.coming.get(0).ride);
		assertEquals("the ship is marked once", 1, p.coming.stream().filter(m -> m.has(14979)).count());
		// Without the list nobody is made up.
		ask.rides = null;
		ask.own = true;
		assertTrue(Coming.of(t, game, ask, Collections.emptyList(), l -> null).now.isEmpty());
		// On the other side the ship is behind. The next journey is by fairy ring: the ring near here in grey, never the one to arrive at.
		ask.rides = Rides.load(GSON);
		t.done();
		game.here = new Spot(2952, 3150, 0);
		p = Coming.of(t, game, ask, Collections.emptyList(), l -> null);
		assertTrue(p.now.isEmpty());
		assertTrue("nobody of the ship", p.coming.stream().noneMatch(m -> m.has(14979) || m.has(14985)));
		List<Mark> rings = p.coming.stream().filter(m -> m.kind == Mark.Kind.PASSAGE).collect(Collectors.toList());
		assertEquals("the one ring within reach", 1, rings.size());
		assertEquals("Configure Fairy ring: AIQ", rings.get(0).ride);
		assertEquals(2900, rings.get(0).spot.x);
	}

	/** What Shortest Path tells of a ride: the menu option with the name, its number, and what to choose there. */
	@Test
	public void aRideOnTheWayOfShortestPath()
	{
		WorldPoint here = new WorldPoint(3027, 3217, 0);
		WorldPoint quay = new WorldPoint(3029, 3217, 0);
		WorldPoint deck = new WorldPoint(2956, 3146, 0);
		Map<String, Object> ship = transport(quay, deck, "Musa Point Captain Tobias 14979");
		ship.put("displayInfo", "Musa Point");
		Map<String, Object> charter = transport(quay, deck, "Charter Trader Crewmember 1330");
		charter.put("displayInfo", "1: Brimhaven");
		List<Passage> way = Passage.of(Arrays.asList(ship), Arrays.asList(here, quay, deck));
		assertEquals("Captain Tobias: Musa Point", way.get(0).ride());
		assertEquals("Captain Tobias: Musa Point", Mark.passage(way.get(0)).present().ride);
		assertNull(Mark.passage(way.get(0)).label);
		assertEquals("Charter Trader Crewmember: Brimhaven", Passage.of(Arrays.asList(charter), Arrays.asList(here, quay, deck)).get(0).ride());
	}

	/** The start of a coming quest that the game lists as not begun is blue among the grey: the mark says so. */
	@Test
	public void theStartOfAComingQuestIsBlue()
	{
		ask.steps = 5;
		Tracker t = new Tracker(TestData.route(TestData.visit("Cook's Assistant", "1"), TestData.visit("Rune Mysteries", "1-2")));
		Coming.Plan p = plan(t);
		List<Mark> starts = p.coming.stream().filter(m -> m.start != null).collect(Collectors.toList());
		assertFalse(starts.isEmpty());
		int first = starts.get(0).step;
		assertTrue(starts.stream().allMatch(m -> m.step == first && "Start: Rune Mysteries".equals(m.start)));
		assertTrue("the step after the start is grey", p.coming.stream().filter(m -> m.step > first).allMatch(m -> m.start == null));
		// Begun: grey like everything else.
		game.started.add("RUNE_MYSTERIES");
		assertTrue(plan(t).coming.stream().allMatch(m -> m.start == null));
		game.started.clear();
		// Quest Helper guides that quest: the start is blue all the same.
		ask.guided = true;
		p = plan(t);
		assertTrue(p.coming.stream().anyMatch(m -> "Start: Rune Mysteries".equals(m.start)));
	}

	/** Up or down by the two ends, not by the name: one staircase has both in its menu. */
	@Test
	public void whichWayAPassageGoes()
	{
		assertEquals("Up", new Passage(1, "Climb Staircase", new Spot(3200, 3200, 0), new Spot(3200, 3201, 1), 0).way());
		assertEquals("Down", new Passage(1, "Climb Staircase", new Spot(3200, 3200, 2), new Spot(3200, 3200, 1), 0).way());
		assertEquals("Down", new Passage(1, "Enter Cave", new Spot(3200, 3200, 0), new Spot(3201, 9603, 0), 0).way());
		assertEquals("Up", new Passage(1, "Climb Rope", new Spot(3201, 9603, 0), new Spot(3200, 3200, 0), 0).way());
		assertEquals("the menu says it where the ends do not", "Down", new Passage(1, "Climb-down Trapdoor", new Spot(3200, 3200, 0), new Spot(2000, 5000, 0), 0).way());
		assertNull(new Passage(1, "Open Door", new Spot(3200, 3200, 0), new Spot(3201, 3200, 0), 0).way());
		assertNull(new Passage(1, "Travel Captain Tobias", new Spot(3029, 3217, 0), new Spot(2956, 3146, 0), 0).way());
		assertNull("another floor far away is a ship or a teleport, not stairs", new Passage(1, "Board Ship", new Spot(3029, 3217, 0), new Spot(2956, 3146, 1), 0).way());
	}

	/** The real quests: Quest Helper's steps are in the plugin, in a form that makes sense, and no route through them breaks the plan. */
	@Test
	public void theRealQuestsHaveQuestHelpersSteps()
	{
		int with = 0;
		int things = 0;
		for (Guide.Quest q : GUIDE.quests())
		{
			with += q.things.isEmpty() ? 0 : 1;
			for (Guide.Thing x : q.things)
			{
				things++;
				assertTrue(q.name, x.a <= x.b && x.a >= 0);
				assertTrue(q.name + ": a fight has nobody to mark", !x.f || x.n.length + x.o.length + x.t.length == 0);
				assertTrue(q.name, x.at == null || x.at.length == 3);
			}
			if (q.helpers.isEmpty() || q.steps() == 0)
			{
				continue;
			}
			Tracker t = new Tracker(TestData.route(TestData.visit(q.name.replace("\"", ""), "1-" + q.steps())));
			for (boolean helper : new boolean[]{false, true})
			{
				Coming.Ask a = new Coming.Ask();
				a.steps = Coming.MOST_STEPS;
				a.guided = true;
				a.helper = helper;
				Coming.Plan p = Coming.of(t, game, a, Collections.emptyList(), l -> Collections.emptyList());
				assertTrue(q.name, p.coming.stream().allMatch(m -> m.step >= 1 && m.step <= Coming.MOST_STEPS && !m.now));
			}
		}
		// guide.json gets them when it is made: npm run plugin:build, or node runelite/scripts/plugin-guide.mjs alone.
		assertTrue("guide.json is older than this code, make it again (npm run plugin:build). Quests with Quest Helper's steps: " + with, with >= 200);
		assertTrue("steps: " + things, things >= 8000);
	}
}
