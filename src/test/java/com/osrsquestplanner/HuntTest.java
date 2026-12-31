package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Test;

/** Something a monster drops: who gets a mark, what the box says, and what happens once the thing lies on the floor. */
public class HuntTest
{
	private static final int MAIL = 288;
	private static final int FEATHER = 314;
	private static final int SELF = 1;
	private static final String QUESTS = "\"quests\":[{\"name\":\"Rune Mysteries\",\"steps\":[{\"n\":1,\"text\":\"Talk to Duke Horacio in Lumbridge Castle.\",\"at\":[3210,3222,1]}]}]}";
	private static final String ITEMS = "{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"stamp\":\"test\",\"items\":{\"Goblin mail\":[288],\"Feather\":[314],\"Cowhide\":[1739],\"Bones\":[526],\"Monkey bones\":[3183]},";
	/** A small guide of its own. Goblins of level 13 do not drop the mail here, and a monkey has another name on the wiki than in the game. */
	private static final Guide GUIDE = Guide.read(GSON, new StringReader(ITEMS
		+ "\"monsters\":{\"Goblin\":{\"npcs\":[3028,3029,3030],\"levels\":[2,5,13]},\"Hobgoblin\":{\"npcs\":[3049],\"levels\":[28,42]},\"Monkey (monster)\":{\"name\":\"Monkey\",\"npcs\":[5237],\"levels\":[3]},"
		+ "\"Cow\":{\"npcs\":[2790],\"levels\":[2]},\"Cow calf\":{\"npcs\":[2792],\"levels\":[2]},\"Chicken\":{\"levels\":[1]}},"
		+ "\"drops\":{\"Goblin mail\":[{\"by\":\"Goblin\",\"levels\":[2,5]},{\"by\":\"Hobgoblin\"}],\"Cowhide\":[{\"by\":\"Cow\"},{\"by\":\"Cow calf\"}],\"Feather\":[{\"by\":\"Chicken\"}]},"
		+ QUESTS));
	/** Steps made before the plugin knew the monsters. */
	private static final Guide OLD = Guide.read(GSON, new StringReader(ITEMS + QUESTS));
	private static final String FIELD = "\"at\":[3250,3240,0]";

	private final TestData.Game game = new TestData.Game();
	private final List<Hunt.Beast> around = new ArrayList<>();
	private final List<Hunt.Lying> floor = new ArrayList<>();
	private int room = 20;
	private boolean stacks;
	private Hunt hunt;

	private static String get(String item, int quantity, String how, String from)
	{
		return "{\"item\":\"" + item + "\",\"quantity\":" + quantity + ",\"stock\":" + quantity + ",\"how\":\"" + how + "\"" + (from == null ? "" : ",\"from\":\"" + from + "\"") + "," + FIELD + "}";
	}

	private static Tracker route(Guide guide, String... pickups)
	{
		return new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3210,3222,0],\"pickups\":["
			+ String.join(",", pickups) + "],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]}]}"), guide));
	}

	private static Tracker route(String... pickups)
	{
		return route(GUIDE, pickups);
	}

	/** A game tick, as the plugin does it: the tracker looks and moves on, then the hunt is worked out for the thing to get. */
	private Hunt tick(Tracker t)
	{
		t.advance(game);
		t.look(game);
		hunt = Hunt.of(t.toGetFirst(), game, around, floor, room, stacks, hunt);
		return hunt;
	}

	/** A monster of the game: its kind is found as the plugin finds it, by number or by name. */
	private Hunt.Beast beast(Tracker t, int id, String name, int level, int distance)
	{
		Hunt.Prey kind = Hunt.kind(t.toGetFirst().prey, id, -1, name, true);
		assertNotNull(name + " is one of those to kill", kind);
		Hunt.Beast b = new Hunt.Beast(name + " " + distance + " tiles away", kind, level, distance, false, false);
		around.add(b);
		return b;
	}

	private List<Integer> distances()
	{
		return hunt.marked.stream().map(b -> b.distance).collect(Collectors.toList());
	}

	/** A new character: combat level 3. */
	private void grown()
	{
		game.levels.put("Hitpoints", 10);
	}

	/** The box names the monster and counts what is carried; the level is on a quiet line. */
	@Test
	public void saysWhoToKillAndHowManyAreThere()
	{
		Tracker t = route(get("Goblin mail", 6, "drop", "Goblin"));
		grown();
		game.here = new Spot(3250, 3240, 0);
		Hunt h = tick(t);
		assertEquals("Kill Goblin for Goblin mail: 0 of 6", h.text);
		assertEquals("only the levels that drop it", "Goblin: level 2 or 5.", h.note);
		assertFalse(h.danger);
		assertTrue(h.foes.isEmpty());
		assertNull(h.warn);
		assertTrue("nobody in sight, nobody marked", h.marked.isEmpty());
		game.bag.put(MAIL, 2);
		assertEquals("Kill Goblin for Goblin mail: 2 of 6", tick(t).text);
		assertEquals(2, hunt.have);
		assertEquals(6, hunt.need);
		// One alone needs no count.
		Tracker one = route(get("Cowhide", 1, "drop", "Cow"));
		hunt = null;
		assertEquals("Kill Cow for Cowhide.", tick(one).text);
		// The box of the plugin says it in place of the route's own words.
		Shown s = Shown.of(one, new Bag(), game.here);
		assertEquals("Get Cowhide, dropped by Cow.", s.words());
		s.hunt = hunt;
		assertEquals("Kill Cow for Cowhide.", s.words());
	}

	/** One kind: only that one. Several kinds drop it: each of them gets a mark, and the box names those that are there. */
	@Test
	public void oneKindAndSeveral()
	{
		Tracker t = route(get("Cowhide", 2, "drop", "Cow"));
		grown();
		assertEquals(Arrays.asList("Cow", "Cow calf"), t.toGetFirst().prey.stream().map(p -> p.name).collect(Collectors.toList()));
		Hunt.Beast cow = beast(t, 2790, "Cow", 2, 4);
		assertEquals(Arrays.asList(cow), tick(t).marked);
		assertEquals("Cow: level 2.", hunt.note);
		Hunt.Beast calf = beast(t, 2792, "Cow calf", 2, 2);
		assertEquals("the nearest first", Arrays.asList(calf, cow), tick(t).marked);
		assertEquals("Kill Cow for Cowhide: 0 of 2", hunt.text);
		assertEquals("Cow: level 2; Cow calf: level 2.", hunt.note);
		// A goblin drops no hide, and a farmer who shares no number with a cow is nobody to kill.
		assertNull(Hunt.kind(t.toGetFirst().prey, 3028, -1, "Goblin", true));
		assertNull(Hunt.kind(t.toGetFirst().prey, 9999, -1, "Farmer", false));
		// A monster in another shape, such as during a quest, counts by the number it was made with.
		assertSame(cow.kind, Hunt.kind(t.toGetFirst().prey, 9999, 2790, null, false));
	}

	/** A whole field of them: the nearest few, none far away, and the marks do not jump from one to the next with every step. */
	@Test
	public void theNearestFewOfTwentyGoblins()
	{
		Tracker t = route(get("Goblin mail", 6, "drop", "Goblin"));
		grown();
		for (int i = 20; i >= 1; i--)
		{
			beast(t, 3028 + i % 3, "Goblin", 2, i * 2);
		}
		tick(t);
		assertEquals(Hunt.MOST, hunt.marked.size());
		assertEquals(Arrays.asList(2, 4, 6, 8, 10), distances());
		// One comes a little nearer than the last of the marked: the mark stays where it is.
		Hunt.Beast had = hunt.marked.get(4);
		beast(t, 3028, "Goblin", 2, 9);
		tick(t);
		assertTrue("still the same five", hunt.marked.contains(had));
		// Clearly nearer: now it gets the mark.
		beast(t, 3028, "Goblin", 2, 5);
		tick(t);
		assertEquals(Arrays.asList(2, 4, 5, 6, 8), distances());
		// Far away: none.
		around.clear();
		beast(t, 3028, "Goblin", 2, Hunt.NEAR + 1);
		assertTrue(tick(t).marked.isEmpty());
		beast(t, 3028, "Goblin", 2, Hunt.NEAR);
		assertEquals(1, tick(t).marked.size());
	}

	/** A dead one drops nothing more, and one that another player fights gives an ironman nothing. */
	@Test
	public void notTheDeadAndNotSomebodyElsesFight()
	{
		Tracker t = route(get("Goblin mail", 6, "drop", "Goblin"));
		Hunt.Prey goblin = t.toGetFirst().prey.get(0);
		Hunt.Beast alive = new Hunt.Beast("alive", goblin, 2, 9, false, false);
		around.add(new Hunt.Beast("dead", goblin, 2, 1, true, false));
		around.add(new Hunt.Beast("fought by another player", goblin, 2, 2, false, true));
		around.add(alive);
		assertEquals(Arrays.asList(alive), tick(t).marked);
	}

	/** Where the data says which levels drop the thing, only those are marked. When none of them is around, the others are: the data may be old. */
	@Test
	public void onlyTheLevelsThatDropIt()
	{
		Tracker t = route(get("Goblin mail", 6, "drop", "Goblin"));
		Hunt.Beast strong = beast(t, 3030, "Goblin", 13, 1);
		Hunt.Beast weak = beast(t, 3028, "Goblin", 5, 8);
		Hunt.Beast unknown = beast(t, 3028, "Goblin", 0, 9);
		assertEquals(Arrays.asList(weak, unknown), tick(t).marked);
		around.remove(weak);
		around.remove(unknown);
		assertEquals("better this one than no mark at all", Arrays.asList(strong), tick(t).marked);
	}

	/**
	 * The thing drops: it is the first target, the monsters go thin, and the box says to pick it up. Taken: back to the monsters, with the
	 * count one higher. With the whole amount carried the line is over and nothing is marked.
	 */
	@Test
	public void theDropAppearsAndIsPickedUp()
	{
		Tracker t = route(get("Goblin mail", 2, "drop", "Goblin"));
		grown();
		Hunt.Beast goblin = beast(t, 3028, "Goblin", 2, 3);
		assertFalse(tick(t).thin);
		floor.add(new Hunt.Lying(1, SELF));
		tick(t);
		assertTrue(hunt.thin);
		assertEquals(1, hunt.lying);
		assertEquals("Pick up Goblin mail: 0 of 2", hunt.text);
		assertEquals("still marked, but thin", Arrays.asList(goblin), hunt.marked);
		floor.clear();
		game.bag.put(MAIL, 1);
		tick(t);
		assertFalse(hunt.thin);
		assertEquals("Kill Goblin for Goblin mail: 1 of 2", hunt.text);
		floor.add(new Hunt.Lying(1, SELF));
		assertEquals("Pick up Goblin mail: 1 of 2", tick(t).text);
		floor.clear();
		game.bag.put(MAIL, 2);
		tick(t);
		assertNull("done: nothing more to kill", tick(t));
		assertEquals(Line.Kind.STEP, t.current().kind);
		assertEquals(Tracker.Tick.DONE, t.tick(0));
	}

	/** What another player dropped or killed for is not ours: no word of it, and the monsters keep their full mark. */
	@Test
	public void somebodyElsesDropIsNotOurs()
	{
		Tracker t = route(get("Goblin mail", 2, "drop", "Goblin"));
		beast(t, 3028, "Goblin", 2, 3);
		floor.add(new Hunt.Lying(1, Hunt.OTHERS));
		tick(t);
		assertEquals(0, hunt.lying);
		assertFalse(hunt.thin);
		assertEquals("Kill Goblin for Goblin mail: 0 of 2", hunt.text);
		// One that lies there by itself is nobody's, and may be taken.
		floor.add(new Hunt.Lying(1, 0));
		assertEquals("Pick up Goblin mail: 0 of 2", tick(t).text);
	}

	/** It lies there and then it is gone, taken by nobody: back to the monster, and nothing counted. */
	@Test
	public void theDropGoesAwayAgain()
	{
		Tracker t = route(get("Goblin mail", 2, "drop", "Goblin"));
		beast(t, 3028, "Goblin", 2, 3);
		floor.add(new Hunt.Lying(1, SELF));
		assertTrue(tick(t).thin);
		floor.clear();
		tick(t);
		assertFalse(hunt.thin);
		assertEquals("Kill Goblin for Goblin mail: 0 of 2", hunt.text);
		assertEquals(1, hunt.marked.size());
	}

	/** A heap counts for as many as are in it, on the floor and in the inventory. */
	@Test
	public void aHeapCountsForAllOfIt()
	{
		Tracker t = route(get("Feather", 50, "drop", "Chicken"));
		stacks = true;
		floor.add(new Hunt.Lying(15, SELF));
		floor.add(new Hunt.Lying(5, SELF));
		floor.add(new Hunt.Lying(40, Hunt.OTHERS));
		tick(t);
		assertEquals(20, hunt.lying);
		assertEquals("Pick up Feather: 0 of 50", hunt.text);
		floor.clear();
		game.bag.put(FEATHER, 20);
		assertEquals("Kill Chicken for Feather: 20 of 50", tick(t).text);
		game.bag.put(FEATHER, 50);
		tick(t);
		assertNull(tick(t));
	}

	/** A full inventory: the box asks for room, unless the thing goes onto a heap that is carried already. */
	@Test
	public void aFullInventory()
	{
		Tracker t = route(get("Goblin mail", 2, "drop", "Goblin"));
		room = 0;
		assertNull("nothing to pick up yet", tick(t).warn);
		floor.add(new Hunt.Lying(1, SELF));
		assertEquals("Your inventory is full: make room to pick it up.", tick(t).warn);
		room = 1;
		assertNull(tick(t).warn);
		room = -1;
		assertNull("not known: no word", tick(t).warn);
		Tracker feathers = route(get("Feather", 50, "drop", "Chicken"));
		hunt = null;
		room = 0;
		stacks = true;
		assertNotNull("a heap needs a place too when none is carried", tick(feathers).warn);
		game.bag.put(FEATHER, 3);
		assertNull("onto the heap", tick(feathers).warn);
	}

	/** Out of sight nothing is marked and the box stays; back there the marks come again. */
	@Test
	public void leavesAndComesBack()
	{
		Tracker t = route(get("Goblin mail", 2, "drop", "Goblin"));
		Hunt.Beast goblin = beast(t, 3028, "Goblin", 2, 3);
		assertEquals(1, tick(t).marked.size());
		around.clear();
		tick(t);
		assertTrue(hunt.marked.isEmpty());
		assertEquals("Kill Goblin for Goblin mail: 0 of 2", hunt.text);
		around.add(goblin);
		assertEquals(Arrays.asList(goblin), tick(t).marked);
	}

	/** A crate, a bush or a cupboard is nothing to kill, and neither is a shop or a place on the ground. */
	@Test
	public void namesThatAreNoMonster()
	{
		Tracker t = route(get("Goblin mail", 6, "drop", "Crate (Goblin Temple)"), get("Feather", 5, "shop", "Chicken"), get("Cowhide", 1, "spawn", "Cow"), get("Monkey bones", 1, "drop", "Monkey (monster)"),
			get("Bones", 1, "drop", null));
		List<Line> lines = t.route.lines;
		assertTrue("a crate", lines.get(0).prey.isEmpty());
		assertNull(Hunt.of(lines.get(0), game, around, floor, room, stacks, null));
		assertTrue("bought, whatever the shop is called", lines.get(1).prey.isEmpty());
		assertTrue("lies on the ground", lines.get(2).prey.isEmpty());
		assertEquals("the game's name, not the wiki's", "Monkey", lines.get(3).prey.get(0).name);
		assertEquals("Kill Monkey for Monkey bones.", Hunt.of(lines.get(3), game, around, floor, room, stacks, null).text);
		assertTrue("no name, and nobody known to drop it", lines.get(4).prey.isEmpty());
		assertEquals("Get 6 Goblin mail, dropped by Crate (Goblin Temple).", lines.get(0).text);
	}

	/** With no number for it the monster is found by its exact name, and only when it can be attacked. */
	@Test
	public void byNameWhereThereIsNoNumber()
	{
		Tracker t = route(get("Feather", 5, "drop", "Chicken"));
		List<Hunt.Prey> prey = t.toGetFirst().prey;
		assertEquals(0, prey.get(0).npcs.length);
		assertNotNull(Hunt.kind(prey, 1173, -1, "chicken", true));
		assertNull("a pet of that name", Hunt.kind(prey, 1173, -1, "Chicken", false));
		assertNull(Hunt.kind(prey, 1173, -1, "Undead chicken", true));
		assertNull(Hunt.kind(prey, 1173, -1, null, true));
		// Steps made before the plugin knew the monsters: marked by name all the same, but the words stay the route's, since a crate has a name too.
		Tracker old = route(OLD, get("Monkey bones", 1, "drop", "Monkey (monster)"), get("Goblin mail", 6, "drop", "Crate (Goblin Temple)"));
		Hunt.Prey monkey = old.toGetFirst().prey.get(0);
		assertEquals("Monkey", monkey.name);
		assertFalse(monkey.sure);
		assertNotNull(Hunt.kind(old.toGetFirst().prey, 5237, -1, "Monkey", true));
		Hunt h = Hunt.of(old.toGetFirst(), game, around, floor, room, stacks, null);
		assertNull("the route's own words", h.text);
		floor.add(new Hunt.Lying(1, SELF));
		assertEquals("Pick up Monkey bones.", Hunt.of(old.toGetFirst(), game, around, floor, room, stacks, null).text);
	}

	/** A monster above the player's own combat level: the red part of the box, with name and level. Never a word on how to fight. */
	@Test
	public void warnsWhenItIsAboveTheOwnLevel()
	{
		Tracker t = route(get("Goblin mail", 6, "drop", "Hobgoblin"));
		grown();
		assertEquals(3, Hunt.combat(game));
		Hunt h = tick(t);
		assertTrue(h.danger);
		assertEquals("Above your combat level of 3.", h.note);
		assertEquals(1, h.foes.size());
		assertEquals("Hobgoblin", h.foes.get(0).name);
		assertEquals(28, h.foes.get(0).level);
		assertTrue(h.foes.get(0).must);
		Shown s = Shown.of(t, new Bag(), null);
		assertTrue(s.danger().isEmpty());
		assertFalse(s.dangerNow());
		s.hunt = h;
		assertEquals(h.foes, s.danger());
		assertTrue("the folded box as well", s.dangerNow());
		// Strong enough: only the level, quietly.
		for (String skill : new String[]{"Attack", "Strength", "Defence", "Hitpoints"})
		{
			game.levels.put(skill, 40);
		}
		assertEquals(46, Hunt.combat(game));
		h = tick(t);
		assertFalse(h.danger);
		assertTrue(h.foes.isEmpty());
		assertEquals("Hobgoblin: level 28 or 42.", h.note);
		// The highest levels of all.
		for (String skill : new String[]{"Attack", "Strength", "Defence", "Hitpoints", "Prayer", "Ranged", "Magic"})
		{
			game.levels.put(skill, 99);
		}
		assertEquals(126, Hunt.combat(game));
		game.levels.put("Hitpoints", 0);
		assertEquals("not known", 0, Hunt.combat(game));
	}

	/**
	 * The whole test route with the monsters the plugin really has: every line that gets a drop from a monster has somebody to mark, with
	 * a number of the game, and what comes out of a crate, a cupboard or a bush has nobody.
	 */
	@Test
	public void theTestRoute() throws Exception
	{
		String text = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("demo/test-route.txt")), java.nio.charset.StandardCharsets.UTF_8);
		RouteFile file = RouteFile.parse(GSON, text);
		Route route = Route.of(file, TestData.GUIDE);
		int drops = (int) file.stops.stream().flatMap(s -> s.pickups.stream()).filter(p -> "drop".equals(p.how)).count();
		List<Line> hunted = route.lines.stream().filter(l -> !l.prey.isEmpty()).collect(Collectors.toList());
		// The route changes with the planner, so no exact numbers.
		assertTrue("drops: " + drops, drops >= 20);
		assertTrue("those that a monster drops: " + hunted.size(), hunted.size() >= 15 && hunted.size() <= drops);
		for (Line l : hunted)
		{
			Hunt.Prey first = l.prey.get(0);
			assertEquals(l.text, Line.Kind.PICKUP, l.kind);
			assertTrue(l.text, first.sure && first.npcs.length > 0 && first.level() > 0);
			assertTrue(l.text + ": the route's own monster first", l.text.contains("dropped by " + first.name));
			assertTrue(l.text, Hunt.of(l, game, around, floor, room, stacks, null).text.startsWith("Kill " + first.name + " for " + l.item));
		}
		assertTrue(hunted.stream().map(l -> l.prey.get(0).name).distinct().count() >= 10);
		assertTrue("several kinds for one thing", hunted.stream().anyMatch(l -> l.prey.size() > 1));
		assertTrue(route.lines.stream().filter(l -> l.text.contains("dropped by Crate")).allMatch(l -> l.prey.isEmpty()));
		assertTrue("nothing but drops", route.lines.stream().filter(l -> !l.text.contains("dropped by")).allMatch(l -> l.prey.isEmpty()));
	}

	/** The words on the floor: the amount where more than one lies there. */
	@Test
	public void theTileSaysHowMany()
	{
		Map<String, Integer> lying = new LinkedHashMap<>();
		lying.put("Bones", 3);
		lying.put("Feather", 1);
		assertEquals("Take 3 Bones, Feather", SceneOverlay.take(lying));
		assertEquals("Take Feather", SceneOverlay.take(Collections.singletonMap("Feather", 1)));
	}
}
