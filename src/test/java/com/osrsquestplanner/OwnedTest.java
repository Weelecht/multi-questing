package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.StringReader;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Test;

/**
 * What the player has is never asked for again. The bank as the game last showed it counts, whatever the route says: nothing sends
 * anyone to buy, make, kill for or pick up a thing that lies there in the amount needed. Every account and bank here is made up.
 */
public class OwnedTest
{
	private static final int FEATHER = 314;
	private static final int ROPE = 954;
	private static final int FLAX = 1779;
	private static final int PINEAPPLE = 2114;
	private static final int LEMON = 2102;
	private static final int BRONZE = 1265;
	private static final int RUNE = 1275;
	private static final Spot SHOP = new Spot(3014, 3224, 0);
	private static final Spot BANK = new Spot(3093, 3243, 0);
	private static final Spot FUNCH = new Spot(2490, 3488, 0);
	private static final String AT_SHOP = "\"from\":\"Gerrant's Fishy Business\",\"at\":[3014,3224,0]";
	private static final String AT_FUNCH = "\"from\":\"Funch's Fine Groceries\",\"at\":[2490,3488,0]";
	private static final String LUMBRIDGE = "[3210,3222,0]";
	/** A small guide of its own: steps that ask for a rope, for any pickaxe, for a bronze one, and for a kind of thing by its name. */
	private static final Guide GUIDE = Guide.read(GSON, new StringReader("{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"stamp\":\"test\","
		+ "\"items\":{\"Feather\":[314],\"Rope\":[954],\"Flax\":[1779],\"Pineapple\":[2114],\"Lemon\":[2102],\"Bronze pickaxe\":[1265],\"Rune pickaxe\":[1275],\"Antipoison\":[2446,175,177,179]},"
		+ "\"stations\":{},\"makes\":{},\"shops\":{\"Gerrant's Fishy Business\":{\"npcs\":[2891],\"option\":\"Trade\"}},"
		+ "\"quests\":[{\"name\":\"Rune Mysteries\",\"steps\":[{\"n\":1,\"text\":\"Talk to Duke Horacio in Lumbridge Castle.\",\"at\":[3210,3222,1]},{\"n\":2,\"text\":\"Bring the talisman to Sedridor.\",\"at\":[3104,9571,0]}]},"
		+ "{\"name\":\"Sheep Shearer\",\"steps\":[{\"n\":1,\"text\":\"Talk to Fred the Farmer.\",\"at\":[3190,3273,0]},{\"n\":2,\"text\":\"Tie up the sheep.\",\"at\":[3093,3250,0],\"items\":[{\"name\":\"Rope\",\"quantity\":1,\"ids\":[954]}]}]},"
		+ "{\"name\":\"Doric's Quest\",\"steps\":[{\"n\":1,\"text\":\"Mine the ore for Doric.\",\"at\":[2952,3452,0],\"items\":[{\"name\":\"Any pickaxe\",\"quantity\":1,\"ids\":[1265,1275]}]}]},"
		+ "{\"name\":\"Imp Catcher\",\"steps\":[{\"n\":1,\"text\":\"Mine a bead.\",\"at\":[3104,3164,0],\"items\":[{\"name\":\"Any pickaxe\",\"quantity\":1,\"ids\":[1265,1275]}]},"
		+ "{\"n\":2,\"text\":\"Give Mizgog the bronze pickaxe.\",\"at\":[3104,3164,0],\"items\":[{\"name\":\"Bronze pickaxe\",\"quantity\":1,\"ids\":[1265]}]}]},"
		+ "{\"name\":\"Dwarf Cannon\",\"steps\":[{\"n\":1,\"text\":\"Mine the rock.\",\"at\":[2570,3460,0],\"items\":[{\"name\":\"Pickaxe\",\"quantity\":1,\"ids\":[1265,1275]}]}]}]}"));

	/** The game as the plugin's own Bag has it: what is carried, worn and held as notes, and the bank as it was last seen. */
	private static final class Has implements Facts
	{
		final Bag bag = new Bag();
		Spot here;

		@Override
		public int varbit(int id)
		{
			return 0;
		}

		@Override
		public int varp(int id)
		{
			return 0;
		}

		@Override
		public boolean finished(String id)
		{
			return false;
		}

		@Override
		public boolean started(String id)
		{
			return false;
		}

		@Override
		public boolean untouched(String id)
		{
			return false;
		}

		@Override
		public boolean diary(String id)
		{
			return false;
		}

		@Override
		public int carried(int[] ids)
		{
			return bag.carried(ids);
		}

		@Override
		public int owned(int[] ids)
		{
			return bag.owned(ids);
		}

		@Override
		public boolean bankSeen()
		{
			return bag.bankSeen();
		}

		@Override
		public int level(String skill)
		{
			return 1;
		}

		@Override
		public Spot here()
		{
			return here;
		}
	}

	private final Has has = new Has();
	private Goal goal;
	/** Where the nearest bank is, or null for none within reach. */
	private Spot near = BANK;

	private static Map<Integer, Integer> map(int... pairs)
	{
		Map<Integer, Integer> m = new HashMap<>();
		for (int i = 0; i + 1 < pairs.length; i += 2)
		{
			m.put(pairs[i], pairs[i + 1]);
		}
		return m;
	}

	private void with(int... pairs)
	{
		has.bag.carried(map(pairs));
	}

	/** The bank was opened and holds this. */
	private void bank(int... pairs)
	{
		has.bag.bank(map(pairs));
	}

	private static String get(String item, int quantity, int stock, String how, String more)
	{
		return "{\"item\":\"" + item + "\",\"quantity\":" + quantity + (stock > 0 ? ",\"stock\":" + stock : "") + ",\"how\":\"" + how + "\"" + (more.isEmpty() ? "" : "," + more) + "}";
	}

	private static String quest(String name, String steps)
	{
		return "{\"quest\":\"" + name + "\",\"steps\":\"" + steps + "\"}";
	}

	private static String stop(int n, String place, String at, String more, String pickups, String visits)
	{
		return "{\"n\":" + n + ",\"place\":\"" + place + "\",\"at\":" + at + ",\"travel\":\"Walk\"," + more + "\"pickups\":[" + pickups + "],\"visits\":[" + visits + "]}";
	}

	private static Tracker tracker(String... stops)
	{
		return new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":[" + String.join(",", stops) + "]}"), GUIDE));
	}

	/** A game tick: the tracker moves on and looks, then the goal is worked out, as the plugin does it. */
	private Goal tick(Tracker t)
	{
		t.advance(has);
		t.look(has);
		Line get = t.toGetFirst();
		goal = Goal.of(t, has, goal, false, false, near, get == null || get.seller == null ? null : get.seller.option, null);
		return goal;
	}

	private Goal ticks(Tracker t, int n)
	{
		for (int i = 0; i < n; i++)
		{
			tick(t);
		}
		return goal;
	}

	/** The box, as the plugin fills it. */
	private Shown shown(Tracker t)
	{
		Shown s = Shown.of(t, has.bag, has.here);
		s.goal = goal;
		return s;
	}

	/** The place in the route of the n-th line that gets this item. */
	private static int line(Tracker t, String item, int nth)
	{
		for (int i = 0; i < t.route.lines.size(); i++)
		{
			Line l = t.route.lines.get(i);
			if (l.kind == Line.Kind.PICKUP && l.item.equals(item) && --nth == 0)
			{
				return i;
			}
		}
		throw new AssertionError("no line gets " + item);
	}

	private static int line(Tracker t, String item)
	{
		return line(t, item, 1);
	}

	/**
	 * 1. In the bank in the amount needed: the way leads to the bank and the words are to take it out. No mark at the shop, no sign on
	 * the maps, no path there, and the list in the side panel does not say to buy it either.
	 */
	@Test
	public void whatLiesInTheBankIsTakenOutAndNothingAsksToBuyIt()
	{
		Tracker t = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", get("Feather", 10, 10, "shop", AT_SHOP), quest("Rune Mysteries", "1-2")));
		int feather = line(t, "Feather");
		has.here = new Spot(3100, 3100, 0);
		bank(FEATHER, 25);
		Goal g = tick(t);
		assertEquals(Line.Kind.TRAVEL, t.current().kind);
		assertEquals(Goal.Kind.BANK, g.kind);
		assertTrue("the way leads to the bank, not to the shop", g.holds && g.spot.same(BANK));
		assertTrue(t.inBank(feather));
		assertTrue("nothing is marked at the shop or on the ground", t.toGet().isEmpty());
		assertTrue("no sign on the maps at the shop, and no journey is planned to it", t.ahead(t.position(), 5).stream().noneMatch(l -> l.kind == Line.Kind.PICKUP));
		assertFalse(shown(t).words(), shown(t).words().contains("Buy"));
		// In sight of the shop: the purchase is the line, and its words are about the bank.
		has.here = new Spot(3030, 3224, 0);
		g = ticks(t, 2);
		assertEquals(Line.Kind.PICKUP, t.current().kind);
		assertEquals("Take 10 Feather out of the bank.", shown(t).words());
		assertEquals("10 Feather" + View.IN_BANK, new View(t, shown(t), new HashMap<>(), true).words(feather));
		// No bank within reach: it is said, nothing holds the player, and still no mark or path leads to the shop.
		near = null;
		goal = null;
		g = tick(t);
		assertEquals(Goal.Kind.BANK, g.kind);
		assertFalse(g.holds);
		assertTrue("no mark at the shop and no path to it", g.waits(t.current()));
		assertEquals("Feather is in your bank, and no bank is near. Take 10 out at the next bank you pass.", shown(t).words());
		assertNull("not said twice", shown(t).note());
		// Taken out: the route goes on by itself.
		with(FEATHER, 10);
		bank(FEATHER, 15);
		near = BANK;
		ticks(t, 3);
		assertEquals(Line.Kind.STEP, t.current().kind);
		assertSame(Goal.STEP, goal);
	}

	private static String trip(boolean named)
	{
		return "{\"quest\":\"Shopping\",\"kind\":\"prep\"," + (named ? "\"trip\":[\"Pineapple\",\"Lemon\"]," : "")
			+ "\"extra\":[{\"text\":\"Buy Pineapple and 3 x Lemon at Funch's Fine Groceries, Grand Tree, about 21 coins. For Rune Mysteries (stop 2): the route does not pass a place that has these before then.\",\"at\":[2490,3488,0]}]}";
	}

	private static final String TRAINING = "{\"quest\":\"Training\",\"kind\":\"prep\",\"extra\":[{\"text\":\"Train Cooking here with Lemon, to level 10. For Rune Mysteries (stop 2), where the route wants Cooking 10.\",\"at\":[2490,3488,0]}]}";

	/** Stop 1: a pineapple and three lemons at a shop far from everything, as a trip of the planner. Stop 2: the quest, beside a bank. */
	private static Tracker shopping(String visit)
	{
		return tracker(stop(1, "Funch's Fine Groceries, Grand Tree", "[2490,3488,0]", "", get("Pineapple", 1, 1, "shop", AT_FUNCH) + "," + get("Lemon", 3, 3, "shop", AT_FUNCH), visit),
			stop(2, "Lumbridge", LUMBRIDGE, "\"bank\":true,", "", quest("Rune Mysteries", "1-2")));
	}

	/** 1. A trip that the planner put in for things that are all owned: nobody is sent on it, neither by a route text that names its things nor by an older one. */
	@Test
	public void aTripForThingsThatAreAllOwnedIsPassedOver()
	{
		for (boolean named : new boolean[]{true, false})
		{
			Tracker t = shopping(trip(named));
			assertArrayEquals("the trip is for the two things of its stop", new int[]{1, 2}, t.route.lines.get(3).trip);
			has.here = new Spot(3100, 3100, 0);
			bank(PINEAPPLE, 1, LEMON, 3);
			goal = null;
			ticks(t, 3);
			assertEquals("the journey to the shop, the two things and the trip are passed over", 4, t.position());
			assertEquals("Go to Lumbridge: Walk.", t.current().text);
			for (int i = 0; i < 4; i++)
			{
				assertEquals("left unticked: it comes back when the bank changes", Tracker.Tick.OPEN, t.tick(i));
			}
			assertTrue(t.idle(0) && t.idle(3));
			View v = new View(t, shown(t), new HashMap<>(), true);
			assertTrue(v.words(3), v.words(3).endsWith(View.IDLE));
			assertTrue(v.words(0), v.words(0).endsWith(View.IDLE));
			assertEquals("Pineapple" + View.IN_BANK, v.words(1));
		}
	}

	/** Only a part of the trip's things is owned: the trip stays, and only what is missing is asked for and marked. Training in one place is no such trip. */
	@Test
	public void aTripStaysForWhatIsStillMissing()
	{
		Tracker t = shopping(trip(true));
		has.here = new Spot(3100, 3100, 0);
		bank(PINEAPPLE, 1);
		Goal g = ticks(t, 3);
		assertEquals(0, t.position());
		assertFalse(t.idle(0));
		assertEquals(Goal.Kind.GET, g.kind);
		assertEquals("Lemon", g.get.item);
		assertEquals("only the lemons are marked", "Lemon", t.toGet().stream().map(l -> l.item).collect(Collectors.joining(",")));
		// Training at a place is not a trip for things: with its materials owned the player still goes there.
		Tracker train = shopping(TRAINING);
		assertNull(train.route.lines.get(3).trip);
		bank(PINEAPPLE, 1, LEMON, 3);
		goal = null;
		ticks(train, 3);
		assertEquals(0, train.position());
		assertFalse(train.idle(0));
	}

	/** A trip whose things were bought is over by itself: no Next to press at its line. */
	@Test
	public void aTripIsOverWhenItsThingsAreBought()
	{
		Tracker t = shopping(trip(true));
		has.here = FUNCH;
		bank();
		ticks(t, 3);
		assertEquals("at the shop: the pineapple is the line", 1, t.position());
		with(PINEAPPLE, 1);
		ticks(t, 3);
		assertEquals(2, t.position());
		with(PINEAPPLE, 1, LEMON, 3);
		ticks(t, 5);
		assertEquals(Tracker.Tick.DONE, t.tick(1));
		assertEquals(Tracker.Tick.DONE, t.tick(2));
		assertEquals("the trip itself is ticked", Tracker.Tick.DONE, t.tick(3));
		assertEquals(4, t.position());
	}

	/** 1. The thing is owned already: its materials are not asked for, not at their own lines and not in the list of a bank visit. */
	@Test
	public void theMaterialsOfAnOwnedThingAreNotAskedFor()
	{
		String flax = get("Flax", 4, 4, "spawn", "\"at\":[3212,3225,0],\"parts\":[{\"item\":\"Rope\",\"stock\":1}]");
		String rope = get("Rope", 1, 1, "make", "\"uses\":[{\"item\":\"Flax\",\"quantity\":4}]");
		String visit = "\"bank\":true,\"banks\":[{\"name\":\"Lumbridge bank\",\"at\":[3208,3220,2],\"when\":\"way\",\"take\":[{\"item\":\"Flax\",\"quantity\":4,\"stop\":1,\"make\":\"Rope\"}]}],";
		for (String bankVisit : new String[]{"", visit})
		{
			Tracker t = tracker(stop(1, "Lumbridge", LUMBRIDGE, bankVisit, flax + "," + rope, quest("Sheep Shearer", "1-2")));
			has.here = new Spot(3100, 3100, 0);
			bank(ROPE, 1);
			goal = null;
			tick(t);
			assertTrue("neither the flax nor the rope is marked to get", t.toGet().isEmpty());
			assertTrue(t.inBank(line(t, "Rope")));
			boolean takeRope = false;
			for (int i = 0; i < t.route.lines.size(); i++)
			{
				Needs n = Needs.of(t, Needs.have(has.bag), i, null);
				assertTrue("line " + i + " asks for flax: " + n.rows.stream().map(r -> r.name).collect(Collectors.toList()), n.rows.stream().noneMatch(r -> r.name.equals("Flax")));
				takeRope |= n.rows.stream().anyMatch(r -> r.name.equals("Rope"));
			}
			assertTrue("the rope itself is to take out", takeRope);
			// Taken out: still no flax, from any line.
			with(ROPE, 1);
			bank();
			for (int i = 0; i < t.route.lines.size(); i++)
			{
				assertTrue("line " + i, Needs.of(t, Needs.have(has.bag), i, null).rows.stream().noneMatch(r -> r.name.equals("Flax")));
			}
			with();
			// Without the rope the flax is asked for as before.
			bank();
			t.look(has);
			assertEquals("Flax,Rope", t.toGet().stream().map(l -> l.item).collect(Collectors.joining(",")));
		}
	}

	/** 2. Three of five in the bank: two are to get, and the line, what comes next and the count all say so. */
	@Test
	public void aPartInTheBankLeavesOnlyTheRestToGet()
	{
		Tracker t = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", get("Rope", 5, 5, "shop", AT_SHOP), quest("Sheep Shearer", "1-2")));
		has.here = new Spot(3100, 3100, 0);
		bank(ROPE, 3);
		Goal g = tick(t);
		assertEquals(Goal.Kind.GET, g.kind);
		assertEquals(2, g.more);
		assertEquals("what comes next names the rest only", "Buy 2 Rope", shown(t).next.action);
		has.here = new Spot(3030, 3224, 0);
		g = ticks(t, 2);
		assertEquals(Line.Kind.PICKUP, t.current().kind);
		assertEquals(2, t.current().toGet(has));
		assertEquals("Buy 2 Rope at Gerrant's Fishy Business. You have 3 already, in your bank.", shown(t).words());
		with(ROPE, 1);
		bank(ROPE, 2);
		tick(t);
		assertEquals("Buy 2 Rope at Gerrant's Fishy Business. You have 3 already, 2 of them in your bank.", shown(t).words());
		// The two are bought: nothing more to buy, and the three in the bank are to take out.
		with(ROPE, 2);
		bank(ROPE, 3);
		g = ticks(t, 2);
		assertEquals(Goal.Kind.BANK, g.kind);
		assertEquals("Take 3 Rope out of the bank.", shown(t).words());
		// An amount that the line itself names needs no other words.
		Tracker whole = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", get("Rope", 5, 5, "shop", AT_SHOP), quest("Sheep Shearer", "1-2")));
		with();
		bank();
		has.here = new Spot(3030, 3224, 0);
		goal = null;
		ticks(whole, 3);
		assertEquals("Buy 5 Rope at Gerrant's Fishy Business.", shown(whole).words());
		assertEquals("Buy 3 Rope at Gerrant's Fishy Business.", whole.current().say(3));
	}

	private Goal pickaxe(String item, String quests, String quest)
	{
		Tracker t = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", get(item, 1, 1, "shop", AT_SHOP + quests), quest(quest, "1")));
		has.here = new Spot(3100, 3100, 0);
		goal = null;
		return tick(t);
	}

	/** 3. Every form of the thing counts: another id of it, notes, what is worn, and what the quest takes in its place. */
	@Test
	public void everyFormOfTheThingCounts()
	{
		// Another dose of the same potion.
		Tracker potion = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", get("Antipoison", 1, 1, "shop", AT_SHOP), quest("Rune Mysteries", "1")));
		has.here = new Spot(3100, 3100, 0);
		bank(175, 1);
		assertEquals(Goal.Kind.BANK, tick(potion).kind);
		// Carried as notes, with a bank that was never seen: swapped at a bank, not bought.
		Tracker notes = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", get("Rope", 5, 5, "shop", AT_SHOP), quest("Sheep Shearer", "1-2")));
		has.bag.bank(null);
		has.bag.noted(map(ROPE, 5));
		goal = null;
		Goal g = tick(notes);
		assertEquals(Goal.Kind.BANK, g.kind);
		assertEquals("You carry this as bank notes. Swap 5 at a bank.", g.note);
		has.bag.noted(map());
		// Worn or held in the hand: it is with the player.
		has.bag.worn(map(BRONZE, 1));
		assertSame(Goal.STEP, pickaxe("Bronze pickaxe", "", "Doric's Quest"));
		has.bag.worn(map());
		// The step takes any pickaxe: the rune one in the bank serves, and the words say that it is not the very item.
		bank(RUNE, 1);
		g = pickaxe("Bronze pickaxe", ",\"quests\":[\"Doric's Quest\"]", "Doric's Quest");
		assertEquals(Goal.Kind.BANK, g.kind);
		assertArrayEquals(new int[]{BRONZE, RUNE}, g.get.has());
		assertEquals("Take Bronze pickaxe or what serves as one out of the bank.", g.text());
		// Another step of the quest wants the bronze one itself: then only that counts.
		g = pickaxe("Bronze pickaxe", ",\"quests\":[\"Imp Catcher\"]", "Imp Catcher");
		assertEquals(Goal.Kind.GET, g.kind);
		assertArrayEquals(new int[]{BRONZE}, g.get.has());
		// A kind of thing that the route names without saying which: the step of that name says what it means.
		g = pickaxe("Pickaxe", ",\"quests\":[\"Dwarf Cannon\"]", "Dwarf Cannon");
		assertEquals(0, g.get.ids.length);
		assertEquals(Goal.Kind.BANK, g.kind);
		assertEquals("Take Pickaxe out of the bank.", g.text());
		// Also in a route that does not say which quests a thing is for.
		assertEquals(Goal.Kind.BANK, pickaxe("Pickaxe", "", "Dwarf Cannon").kind);
		bank();
		g = pickaxe("Pickaxe", "", "Dwarf Cannon");
		assertEquals(Goal.Kind.GET, g.kind);
		assertTrue("seen now, so the way leads to its shop", g.holds && g.spot.same(SHOP));
	}

	/** 5. One rope in the bank and two quests that each need one: the first is taken out, the second is still to buy. */
	@Test
	public void whatIsInTheBankIsNotCountedTwice()
	{
		Tracker t = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", get("Rope", 1, 1, "shop", AT_SHOP + ",\"quests\":[\"Sheep Shearer\"]"), quest("Sheep Shearer", "1-2")),
			stop(2, "Doric's hut", "[2952,3452,0]", "", get("Rope", 1, 2, "shop", "\"from\":\"Gerrant's Fishy Business\",\"at\":[2950,3450,0],\"quests\":[\"Doric's Quest\"]"), quest("Doric's Quest", "1")));
		int first = line(t, "Rope", 1);
		int second = line(t, "Rope", 2);
		bank(ROPE, 1);
		has.here = new Spot(3100, 3100, 0);
		t.look(has);
		assertTrue("the one in the bank serves the first quest", t.inBank(first));
		assertFalse("and is not counted again for the second", t.inBank(second));
		assertFalse(t.route.lines.get(second).banked(has));
		assertEquals(1, t.route.lines.get(second).toGet(has));
		// Two of them in the bank: neither is bought.
		bank(ROPE, 2);
		t.look(has);
		assertTrue(t.inBank(first) && t.inBank(second));
		// One line for both quests: with one in the bank, one more is to buy.
		Tracker both = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", get("Rope", 2, 2, "shop", AT_SHOP), quest("Sheep Shearer", "1-2")));
		bank(ROPE, 1);
		has.here = new Spot(3030, 3224, 0);
		goal = null;
		ticks(both, 3);
		assertEquals("Buy Rope at Gerrant's Fishy Business. You have 1 already, in your bank.", shown(both).words());
	}

	/** 1. Under a thing to make that lies in the bank the box does not list what it is made from: nothing of it is missing. */
	@Test
	public void theBoxListsNoMaterialsUnderAnOwnedThing()
	{
		String make = "{\"item\":\"Rope\",\"quantity\":1,\"stock\":1,\"how\":\"make\",\"from\":\"\",\"at\":[3210,3210,0],\"uses\":[{\"item\":\"Feather\",\"quantity\":4}],\"quests\":[\"Rune Mysteries\"]}";
		Tracker t = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", make, quest("Rune Mysteries", "1-2")));
		int rope = line(t, "Rope");
		has.here = new Spot(3205, 3205, 0);
		ticks(t, 2);
		assertEquals(rope, t.position());
		Shown s = shown(t);
		assertTrue("without the rope, what it is made from is listed", s.needs.stream().anyMatch(n -> n.label().contains("Feather")));
		bank(ROPE, 1);
		ticks(t, 2);
		assertEquals(rope, t.position());
		s = shown(t);
		assertEquals("only the rope itself, which is in the bank", 1, s.needs.size());
		assertTrue(s.needs.get(0).label().contains("Rope"));
	}

	/** 1. What comes later has a thin grey outline in the world (Coming): not the place of a thing that lies in the bank. */
	@Test
	public void noGreyOutlineForWhatLiesInTheBank()
	{
		Tracker t = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", "", quest("Rune Mysteries", "1")),
			stop(2, "Port Sarim", "[3014,3224,0]", "", get("Feather", 10, 10, "spawn", AT_SHOP), quest("Rune Mysteries", "2")));
		int feather = line(t, "Feather");
		has.here = new Spot(3210, 3222, 0);
		ticks(t, 2);
		assertTrue("the feathers come later", t.position() < feather);
		assertTrue("to pick up later: outlined in grey", grey(t));
		bank(FEATHER, 25);
		ticks(t, 2);
		assertTrue(t.position() < feather);
		assertFalse("in the bank: nothing at its place", grey(t));
	}

	private boolean grey(Tracker t)
	{
		Coming.Ask ask = new Coming.Ask();
		ask.steps = 5;
		return Coming.of(t, has, ask, java.util.Collections.emptyList(), l -> java.util.Collections.emptyList()).coming.stream()
			.anyMatch(m -> m.kind == Mark.Kind.ITEM && m.ids.length > 0 && m.ids[0] == FEATHER);
	}

	/** With no bank within reach the player is not kept at a line without a way to go: it is passed over, and asked for again near a bank. */
	@Test
	public void farFromEveryBankTheLineIsPassedOver()
	{
		Tracker t = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", get("Feather", 10, 10, "shop", AT_SHOP), quest("Rune Mysteries", "1-2")));
		t.banks(Banks.load(GSON));
		int feather = line(t, "Feather");
		bank(FEATHER, 25);
		// Far out at sea: the plugin knows of no bank within reach.
		has.here = new Spot(6000, 6000, 0);
		near = null;
		Goal g = ticks(t, 2);
		assertSame("the journey leads on to the stop", Goal.STEP, g);
		assertNull(t.toGetFirst());
		assertTrue(t.inBank(feather));
		assertTrue("still not marked at the shop", t.toGet().isEmpty());
		// Back where banks are: it is asked for again, at the bank that the route passes at this stop.
		has.here = new Spot(3100, 3100, 0);
		near = BANK;
		g = ticks(t, 2);
		assertEquals(Goal.Kind.BANK, g.kind);
		assertEquals("Feather is in your bank. Take 10 out at the bank in Lumbridge.", g.note);
	}

	/** 4. A bank that was never seen holds nothing that counts: the thing is to get, as the route says. */
	@Test
	public void anUnseenBankCountsForNothing()
	{
		Tracker t = tracker(stop(1, "Lumbridge", LUMBRIDGE, "", get("Feather", 10, 10, "shop", AT_SHOP), quest("Rune Mysteries", "1-2")));
		has.here = new Spot(3100, 3100, 0);
		assertFalse(has.bankSeen());
		Goal g = tick(t);
		assertEquals(Goal.Kind.GET, g.kind);
		assertEquals(10, g.more);
		assertFalse(t.inBank(line(t, "Feather")));
	}
}
