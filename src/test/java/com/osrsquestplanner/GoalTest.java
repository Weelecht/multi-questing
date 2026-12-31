package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.StringReader;
import java.util.HashMap;
import org.junit.Test;

/** Something to buy or pick up comes before the step it is for: where the player is led, and when the way to the next step shows. */
public class GoalTest
{
	private static final int FEATHER = 314;
	private static final int ROPE = 954;
	private static final Spot SHOP = new Spot(3014, 3224, 0);
	private static final Spot BANK = new Spot(3093, 3243, 0);
	/** A small guide of its own, with two shops: one with a keeper and an assistant, one that is a chest. */
	private static final Guide GUIDE = Guide.read(GSON, new StringReader("{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"stamp\":\"test\",\"items\":{\"Feather\":[314],\"Rope\":[954],\"Bow string\":[1777],\"Flax\":[1779],\"Knife\":[946],\"Lemon\":[2102],\"Lemon slices\":[2106],\"Oak logs\":[1521]},"
		+ "\"stations\":{\"Spinning wheel\":{\"objects\":[14889],\"option\":\"Spin\"},\"Aggie\":{\"npcs\":[120],\"option\":\"Talk-to\"},\"Oak tree\":{\"objects\":[10820],\"option\":\"Chop down\"},"
		+ "\"Furnace\":{\"objects\":[24009],\"option\":\"Smelt\",\"spots\":[[2976,3369,0],[3225,3240,0],[3190,3250,0]]},\"Lamp oil still\":{\"objects\":[5909],\"spots\":[[2933,3212,0]]}},"
		+ "\"makes\":{\"Lemon slices\":[{\"uses\":[{\"item\":\"Lemon\"}],\"tools\":[\"Knife\"]}],\"Rope\":[{\"uses\":[{\"item\":\"Flax\",\"quantity\":4}],\"at\":\"Cooking range\"}],"
		+ "\"Knife\":[{\"uses\":[{\"item\":\"Fire rune\"},{\"item\":\"Feather\"}]},{\"uses\":[{\"item\":\"Feather\"},{\"item\":\"Rope\"}]},{\"uses\":[{\"item\":\"Flax\"}],\"at\":\"Spinning wheel\"},{\"uses\":[{\"item\":\"Lemon\"}],\"at\":\"Furnace\"},null]},"
		+ "\"shops\":{\"Gerrant's Fishy Business.\":{\"npcs\":[2891,2892],\"option\":\"Trade\"},\"Culinaromancer's Chest\":{\"objects\":[12309],\"option\":\"Buy-food\"},\"Blue Moon Inn\":{\"npcs\":[1312]}},"
		+ "\"quests\":[{\"name\":\"Rune Mysteries\",\"steps\":[{\"n\":1,\"text\":\"Talk to Duke Horacio in Lumbridge Castle.\",\"at\":[3210,3222,1]},{\"n\":2,\"text\":\"Bring the talisman to Sedridor.\",\"at\":[3104,9571,0]}]},"
		+ "{\"name\":\"Sheep Shearer\",\"steps\":[{\"n\":1,\"text\":\"Talk to Fred the Farmer.\",\"at\":[3190,3273,0]},{\"n\":2,\"text\":\"Tie up the sheep.\",\"at\":[3093,3250,0],\"items\":[{\"name\":\"Rope\",\"quantity\":1,\"ids\":[954]}]}]}]}"));
	private static final String AT_SHOP = "\"from\":\"Gerrant's Fishy Business.\",\"at\":[3014,3224,0]";

	private final TestData.Game game = new TestData.Game();
	private Goal goal;
	/** What the game shows of the kind of thing a pickup without a place is made at, or null. */
	private Spot seen;

	private static String get(String item, int quantity, int stock, String how, String more)
	{
		return "{\"item\":\"" + item + "\",\"quantity\":" + quantity + (stock > 0 ? ",\"stock\":" + stock : "") + ",\"how\":\"" + how + "\"" + (more.isEmpty() ? "" : "," + more) + "}";
	}

	/** One stop in Lumbridge, reached by a teleport, with these things to get before step 1 of the quest. */
	private static Tracker route(String... pickups)
	{
		return new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3210,3222,0],\"travel\":\"Lumbridge teleport\",\"pickups\":["
			+ String.join(",", pickups) + "],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-2\"}]}]}"), GUIDE));
	}

	/** A game tick: the tracker looks and moves on, then the goal is worked out, as the plugin does it. */
	private Goal tick(Tracker t, boolean shopOpen, boolean bankOpen)
	{
		t.advance(game);
		t.look(game);
		Line get = t.toGetFirst();
		goal = Goal.of(t, game, goal, shopOpen, bankOpen, BANK, get == null || get.seller == null ? null : get.seller.option, seen);
		return goal;
	}

	private Goal tick(Tracker t)
	{
		return tick(t, false, false);
	}

	/** The way leads to the shop, also during the journey, and nothing of the quest step shows until the feathers are carried. */
	@Test
	public void theShopIsTheOnlyGoalUntilTheItemIsThere()
	{
		Tracker t = route(get("Feather", 10, 10, "shop", AT_SHOP));
		game.here = new Spot(3100, 3100, 0);
		Goal g = tick(t);
		assertEquals("still on the journey", Line.Kind.TRAVEL, t.current().kind);
		assertEquals(Goal.Kind.GET, g.kind);
		assertTrue(g.holds);
		assertTrue("the path goes to the shop, not to the quest", g.spot.same(SHOP));
		assertEquals("Feather", g.get.item);
		assertEquals(10, g.more);
		assertEquals("Then: Talk to Duke Horacio in Lumbridge Castle", g.then);
		assertEquals("Choose Trade there.", g.note);
		assertTrue("Quest Helper is not asked for the quest yet", t.helpers().isEmpty());
		// On the way, in sight of the shop: the journey is over, the purchase is the line.
		game.here = new Spot(3030, 3224, 0);
		tick(t);
		g = tick(t);
		assertEquals(Line.Kind.PICKUP, t.current().kind);
		assertTrue(g.holds && !g.there && g.spot.same(SHOP));
		// At the shop: no more way to show, only what to buy.
		game.here = new Spot(3016, 3226, 0);
		g = tick(t);
		assertTrue(g.there);
		assertNull("the path and the transport go away", g.spot);
		assertTrue("the seller is still marked there", g.place.same(SHOP));
		assertTrue(g.holds);
		assertEquals("Choose Trade.", g.note);
		// Some of them: not enough.
		game.bag.put(FEATHER, 4);
		g = tick(t);
		g = tick(t);
		assertTrue(g.holds);
		assertEquals(6, g.more);
		// All of them: the next step shows by itself, two ticks later at most.
		game.bag.put(FEATHER, 10);
		tick(t);
		g = tick(t);
		assertSame(Goal.STEP, g);
		assertFalse(g.holds);
		assertEquals(Line.Kind.STEP, t.current().kind);
		assertEquals(Tracker.Tick.DONE, t.tick(1));
	}

	/** With the items already carried there is no detour, and no word about a shop. */
	@Test
	public void passedOverWhenThePlayerHasItWithThem()
	{
		Tracker t = route(get("Feather", 10, 10, "shop", AT_SHOP));
		game.here = new Spot(3100, 3100, 0);
		game.bag.put(FEATHER, 10);
		Goal g = tick(t);
		assertSame("the journey goes straight to the quest", Goal.STEP, g);
		assertNull(t.toGetFirst());
		game.here = new Spot(3210, 3222, 0);
		tick(t);
		tick(t);
		assertEquals(Line.Kind.STEP, t.current().kind);
	}

	/** In the bank is not with you: the goal is the bank, never the shop. */
	@Test
	public void whatIsInTheBankIsTakenOutNotBought()
	{
		Tracker t = route(get("Feather", 10, 10, "shop", AT_SHOP));
		game.here = SHOP;
		game.bank = new HashMap<>();
		game.bank.put(FEATHER, 25);
		tick(t);
		Goal g = tick(t);
		assertEquals(Line.Kind.PICKUP, t.current().kind);
		assertEquals(Goal.Kind.BANK, g.kind);
		assertTrue(g.holds);
		assertTrue("the path goes to the bank", g.spot.same(BANK));
		assertEquals("Take 10 Feather out of the bank.", g.text());
		Tracker ahead = route(get("Rope", 1, 1, "spawn", "\"at\":[3020,3230,0]"), get("Feather", 10, 10, "shop", AT_SHOP));
		ahead.done();
		Bag bag = new Bag();
		bag.bank(java.util.Collections.singletonMap(FEATHER, 25));
		assertEquals("what comes next says so too", "Take 10 Feather out of the bank", Next.of(ahead, bag, false, null, java.util.Collections.emptyList()).action);
		assertEquals("You have this in the bank. Take 10 out: no need to get it again.", g.note);
		game.here = BANK;
		g = tick(t, false, true);
		assertTrue(g.there);
		assertNull(g.spot);
		assertEquals("Take 10 out of the bank: you have them there.", g.note);
		game.bank.put(FEATHER, 15);
		game.bag.put(FEATHER, 10);
		tick(t, false, true);
		g = tick(t, false, true);
		assertSame(Goal.STEP, g);
		assertEquals(Line.Kind.STEP, t.current().kind);
		// Only part of it is in the bank: the rest is still to buy.
		Tracker part = route(get("Feather", 10, 10, "shop", AT_SHOP));
		game.bag.clear();
		game.bank.put(FEATHER, 6);
		goal = null;
		game.here = new Spot(3100, 3100, 0);
		g = tick(part);
		assertEquals(Goal.Kind.GET, g.kind);
		assertEquals("six are in the bank: four more to buy", 4, g.more);
		assertEquals("Buy 4 Feather at Gerrant's Fishy Business. You have 6 already, in your bank.", g.text());
		// Without a known bank place the box still says it, and no path leads to the shop.
		game.bank.put(FEATHER, 10);
		Goal nowhere = Goal.of(part, game, null, false, false, null, null, null);
		assertEquals(Goal.Kind.BANK, nowhere.kind);
		assertNull(nowhere.spot);
		assertFalse("never held without a way to go", nowhere.holds);
		assertEquals("Feather is in your bank, and no bank is near. Take 10 out at the next bank you pass.", nowhere.note);
		assertEquals("the words are about the bank, never about the shop", nowhere.note, nowhere.text());
	}

	private static String stop(int n, String place, String at, boolean bank, String pickups, String quest, String steps)
	{
		return "{\"n\":" + n + ",\"place\":\"" + place + "\",\"at\":" + at + ",\"travel\":\"Walk\"" + (bank ? ",\"bank\":true" : "") + ",\"pickups\":[" + pickups + "],\"visits\":[{\"quest\":\"" + quest + "\",\"steps\":\"" + steps + "\"}]}";
	}

	private static Tracker stops(String... stops)
	{
		return new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[" + String.join(",", stops) + "]}"), GUIDE));
	}

	/** A rope bought in Port Sarim; the step that asks for it is in Draynor, where the route passes a bank first. */
	private static Tracker forLater()
	{
		return stops(stop(1, "Lumbridge", "[3210,3222,0]", false, get("Rope", 1, 1, "shop", AT_SHOP), "Sheep Shearer", "1"), stop(2, "Draynor", "[3093,3243,0]", true, "", "Sheep Shearer", "2"));
	}

	/** The same, but the next bank of the route comes only after the step that asks for the rope. */
	private static Tracker forNow()
	{
		return stops(stop(1, "Lumbridge", "[3210,3222,0]", false, get("Rope", 1, 1, "shop", AT_SHOP), "Sheep Shearer", "1"), stop(2, "Draynor", "[3093,3243,0]", false, "", "Sheep Shearer", "2"),
			stop(3, "Varrock", "[3185,3436,0]", true, "", "Rune Mysteries", "1"));
	}

	/** What lies in the bank holds the route only when it is needed before the route passes a bank, and never without a way to go. */
	@Test
	public void theBankHoldsOnlyWhenItIsNeededBeforeTheNextBank()
	{
		game.here = new Spot(3100, 3100, 0);
		game.bank = new HashMap<>();
		game.bank.put(ROPE, 1);
		// The route passes a bank before the rope is used: it is taken out there, and the purchase is passed over.
		Tracker later = forLater();
		assertFalse(later.neededBeforeBank(1));
		Goal asked = Goal.of(later, game, null, false, false, BANK, null, null);
		assertEquals(Goal.Kind.BANK, asked.kind);
		assertFalse(asked.holds);
		assertNull(asked.spot);
		assertEquals("Rope is in your bank. It is not needed before the next bank.", asked.note);
		assertSame(Goal.STEP, tick(later));
		later.done();
		tick(later);
		tick(later);
		assertSame(Goal.STEP, tick(later));
		assertEquals("the purchase is not asked for", Line.Kind.STEP, later.current().kind);
		// Needed before the next bank: the way leads to the bank now.
		Tracker now = forNow();
		assertTrue(now.neededBeforeBank(1));
		goal = null;
		Goal g = tick(now);
		assertEquals(Goal.Kind.BANK, g.kind);
		assertTrue(g.holds);
		assertTrue(g.spot.same(BANK));
		// No bank near: said, and nothing is held.
		Goal far = Goal.of(now, game, null, false, false, null, null, null);
		assertFalse(far.holds);
		assertNull(far.spot);
		assertEquals("Rope is in your bank, and no bank is near. Take it out at the next bank you pass.", far.note);
		// With the bank's window open it is the thing to do, wherever that bank is.
		assertTrue(Goal.of(now, game, null, false, true, null, null, null).there);
		// On the journey to a stop where the route passes a bank: taken out on arrival, not on a detour before it.
		Tracker there = stops(stop(1, "Draynor", "[3093,3243,0]", true, get("Rope", 1, 1, "shop", AT_SHOP), "Sheep Shearer", "2"));
		assertTrue("the step at its own stop asks for it", there.neededBeforeBank(1));
		goal = null;
		g = tick(there);
		assertEquals(Goal.Kind.BANK, g.kind);
		assertFalse(g.holds);
		assertNull(g.spot);
		assertEquals("Rope is in your bank. Take it out at the bank in Draynor.", g.note);
		assertEquals("in place of the line's own words, which say to buy it", g.note, g.text());
		there.done();
		g = tick(there);
		assertEquals(Line.Kind.PICKUP, there.current().kind);
		assertTrue("arrived: now the bank is the goal", g.holds && g.spot.same(BANK));
		assertEquals("Take Rope out of the bank.", g.text());
		// A route without marks: a bank beside the stop counts, once the tracker knows where the banks are.
		Tracker plain = route(get("Feather", 10, 10, "shop", AT_SHOP));
		assertFalse(plain.bankAt(0));
		plain.banks(Banks.load(GSON));
		assertTrue("Lumbridge castle has a bank", plain.bankAt(0));
	}

	/** Bought and put in the bank beside the shop: not lost while it is still owned, unless it is needed before the next bank. */
	@Test
	public void whatIsPutInTheBankIsNotLost()
	{
		for (boolean needed : new boolean[]{false, true})
		{
			Tracker t = needed ? forNow() : forLater();
			game.here = new Spot(3016, 3226, 0);
			game.bag.clear();
			game.bank = new HashMap<>();
			goal = null;
			t.done();
			assertEquals(Goal.Kind.GET, tick(t).kind);
			game.bag.put(ROPE, 1);
			tick(t);
			tick(t);
			assertEquals(Line.Kind.STEP, t.current().kind);
			// Into the bank, a few steps from the shop.
			game.bag.clear();
			game.bank.put(ROPE, 1);
			tick(t);
			tick(t);
			Goal g = tick(t);
			if (needed)
			{
				assertEquals("a step asks for it before the next bank: take it out again", Line.Kind.PICKUP, t.current().kind);
				assertEquals(Goal.Kind.BANK, g.kind);
				assertEquals("Take Rope out of the bank.", g.text());
			}
			else
			{
				assertEquals("still owned, and the route passes a bank before it is used", Line.Kind.STEP, t.current().kind);
				assertSame(Goal.STEP, g);
				// Sold back or dropped: that is lost.
				game.bank.clear();
				tick(t);
				tick(t);
				g = tick(t);
				assertEquals(Line.Kind.PICKUP, t.current().kind);
				assertEquals(Goal.Kind.GET, g.kind);
			}
		}
	}

	/** The whole test route with everything in the bank: no line holds the player without a way to go. */
	@Test
	public void theTestRouteNeverHoldsAtTheBankWithoutAWay() throws Exception
	{
		String text = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("demo/test-route.txt")), java.nio.charset.StandardCharsets.UTF_8);
		Route r = Route.of(RouteFile.parse(GSON, text.trim()), TestData.GUIDE);
		Banks banks = Banks.load(GSON);
		TestData.Game all = new TestData.Game()
		{
			@Override
			public int carried(int[] ids)
			{
				return 0;
			}

			@Override
			public int owned(int[] ids)
			{
				return ids.length > 0 ? 1000 : 0;
			}

			@Override
			public boolean bankSeen()
			{
				return true;
			}
		};
		Tracker t = new Tracker(r);
		t.banks(banks);
		java.util.Map<String, Integer> n = new java.util.TreeMap<>();
		for (int i = 0; i < r.lines.size(); i++)
		{
			Line l = r.lines.get(i);
			if (l.kind != Line.Kind.PICKUP || !l.banked(all))
			{
				continue;
			}
			n.merge("in the bank", 1, Integer::sum);
			if (!t.neededBeforeBank(i))
			{
				n.merge("passed over: a bank comes before it is used", 1, Integer::sum);
				continue;
			}
			for (int at : r.firstLine(l.stop) == i ? new int[]{i} : new int[]{r.firstLine(l.stop), i})
			{
				t.jump(at);
				all.here = r.lines.get(at).kind == Line.Kind.TRAVEL && at > 0 ? r.file.stops.get(Math.max(0, l.stop - 1)).spot() : r.stop(l).spot();
				Banks.Bank b = banks.nearest(all.here);
				Goal g = Goal.of(t, all, null, false, false, b == null ? null : b.at, null, null);
				if (g.get != l)
				{
					continue;
				}
				assertTrue(r.number(l) + " " + l.text, !g.holds || g.spot != null || g.there);
				n.merge((at == i ? "at the stop: " : "on the journey: ") + (g.holds ? "leads to the bank" : b == null ? "said only, no bank near" : "said only, taken out at the stop's bank"), 1, Integer::sum);
			}
		}
		System.out.println("TEST ROUTE, in the bank: " + n);
	}

	/** Dropped, sold back or banked again while still at the shop: it is to get again. Not after leaving, and not after Done. */
	@Test
	public void comesBackWhenTheAmountFallsShortBeforeLeaving()
	{
		Tracker t = route(get("Feather", 10, 10, "shop", AT_SHOP));
		game.here = new Spot(3016, 3226, 0);
		game.bag.put(FEATHER, 10);
		tick(t);
		tick(t);
		tick(t);
		assertEquals(Line.Kind.STEP, t.current().kind);
		game.bag.put(FEATHER, 3);
		assertSame("one tick is not enough: no flicker", Goal.STEP, tick(t));
		Goal g = tick(t);
		assertEquals(Line.Kind.PICKUP, t.current().kind);
		assertTrue(g.holds);
		assertEquals(7, g.more);
		game.bag.put(FEATHER, 10);
		tick(t);
		assertSame(Goal.STEP, tick(t));
		// A count that dips for one tick, such as while an item is swapped, changes nothing.
		game.bag.put(FEATHER, 9);
		tick(t);
		game.bag.put(FEATHER, 10);
		tick(t);
		tick(t);
		assertEquals(Line.Kind.STEP, t.current().kind);
		// Bought without the plugin knowing the bank, of which the route counted some: what is carried is enough to stay done.
		Tracker blind = route(get("Feather", 3, 10, "shop", AT_SHOP));
		TestData.Game other = new TestData.Game();
		other.here = new Spot(3016, 3226, 0);
		blind.advance(other);
		blind.advance(other);
		assertEquals(Line.Kind.PICKUP, blind.current().kind);
		blind.advance(other);
		other.bag.put(FEATHER, 3);
		blind.advance(other);
		blind.advance(other);
		assertEquals("three more than there were", Line.Kind.STEP, blind.current().kind);
		blind.advance(other);
		blind.advance(other);
		assertEquals(Line.Kind.STEP, blind.current().kind);
		// Gone from the shop: used or banked later is none of the shop's business.
		game.here = new Spot(3100, 3230, 0);
		tick(t);
		game.bag.clear();
		tick(t);
		tick(t);
		game.here = new Spot(3016, 3226, 0);
		tick(t);
		tick(t);
		assertEquals("left once, settled for good", Line.Kind.STEP, t.current().kind);

		// The player said Done without the items: never asked again.
		Tracker own = route(get("Feather", 10, 10, "shop", AT_SHOP));
		game.bag.clear();
		game.here = new Spot(3016, 3226, 0);
		goal = null;
		tick(own);
		tick(own);
		assertEquals(Line.Kind.PICKUP, own.current().kind);
		own.done();
		tick(own);
		tick(own);
		assertSame(Goal.STEP, tick(own));
		assertEquals(Line.Kind.STEP, own.current().kind);

		// The step that comes next is at this same place: it may use the item up, so the purchase stays done.
		Tracker used = route(get("Feather", 10, 10, "shop", "\"from\":\"Gerrant's Fishy Business.\",\"at\":[3212,3224,0]"));
		game.here = new Spot(3212, 3224, 0);
		game.bag.put(FEATHER, 10);
		goal = null;
		tick(used);
		tick(used);
		tick(used);
		assertEquals(Line.Kind.STEP, used.current().kind);
		game.bag.clear();
		tick(used);
		tick(used);
		assertEquals(Line.Kind.STEP, used.current().kind);
	}

	/** Standing at the edge of "there" does not switch the path on and off. */
	@Test
	public void noFlickerAtTheEdgeOfTheShop()
	{
		Tracker t = route(get("Feather", 10, 10, "shop", AT_SHOP));
		t.done();
		game.here = new Spot(SHOP.x + Goal.AT + 1, SHOP.y, 0);
		assertFalse(tick(t).there);
		game.here = new Spot(SHOP.x + Goal.AT, SHOP.y, 0);
		assertTrue(tick(t).there);
		game.here = new Spot(SHOP.x + Goal.STILL_AT, SHOP.y, 0);
		assertTrue("a few steps around the shop", tick(t).there);
		game.here = new Spot(SHOP.x + Goal.STILL_AT + 1, SHOP.y, 0);
		assertFalse(tick(t).there);
		game.here = new Spot(SHOP.x + Goal.STILL_AT, SHOP.y, 0);
		assertFalse(tick(t).there);
		// On another floor is not there, but an open shop window is, wherever the keeper walked to.
		game.here = new Spot(SHOP.x, SHOP.y, 1);
		assertFalse(tick(t).there);
		assertTrue(tick(t, true, false).there);
		game.here = null;
		assertFalse("where the player is, is not known for a moment", tick(t).there);
	}

	/** What the plugin cannot see or cannot place never holds the way back, and Done and Skip always go on. */
	@Test
	public void neverHoldsThePlayerForEver()
	{
		game.here = new Spot(3100, 3100, 0);
		Tracker unseen = route(get("A thing nobody knows", 1, 1, "shop", AT_SHOP));
		unseen.done();
		Goal g = tick(unseen);
		assertEquals(Goal.Kind.GET, g.kind);
		assertFalse(g.holds);
		assertEquals("The plugin cannot see this item. Press Done when you have it.", g.note);
		goal = null;
		Tracker nowhere = route(get("Feather", 2, 2, "drop", "\"from\":\"Chicken\""));
		assertSame("on the journey the quest's place is the goal", Goal.STEP, tick(nowhere));
		nowhere.done();
		g = tick(nowhere);
		assertEquals(Line.Kind.PICKUP, nowhere.current().kind);
		assertFalse(g.holds);
		assertEquals("Where to get this is not known. Press Done when you have it.", g.note);
		nowhere.skip();
		assertSame(Goal.STEP, tick(nowhere));
		assertEquals(Line.Kind.STEP, nowhere.current().kind);
		// Something that holds can always be left behind too.
		goal = null;
		Tracker held = route(get("Feather", 10, 10, "shop", AT_SHOP), get("Rope", 1, 1, "spawn", "\"at\":[3020,3230,0]"));
		assertTrue(tick(held).holds);
		held.done();
		assertTrue("the journey is ticked, the feathers are next", tick(held).holds);
		held.skip();
		g = tick(held);
		assertEquals("then the rope on the ground, which has no seller", "Rope", g.get.item);
		assertNull(g.get.seller);
		assertNull(g.note);
		held.done();
		assertSame(Goal.STEP, tick(held));
	}

	/** An older route says how many to get, not how many to own: what is carried counts, the bank never does. */
	@Test
	public void anOlderRouteLeadsToTheShopToo()
	{
		Tracker t = route(get("Feather", 5, 0, "shop", AT_SHOP));
		game.here = new Spot(3100, 3100, 0);
		game.bank = new HashMap<>();
		game.bank.put(FEATHER, 500);
		Goal g = tick(t);
		assertEquals("Buy 5 Feather at Gerrant's Fishy Business.", g.get.text);
		assertEquals(Goal.Kind.GET, g.kind);
		assertTrue(g.holds && g.spot.same(SHOP));
		assertEquals(5, g.more);
		game.here = SHOP;
		game.bag.put(FEATHER, 5);
		tick(t);
		tick(t);
		assertSame(Goal.STEP, tick(t));
	}

	/** Who to buy from: every keeper of the shop, or the chest; nothing for a shop the plugin does not know. */
	@Test
	public void theSellersOfAShop()
	{
		Tracker t = route(get("Feather", 10, 10, "shop", "\"from\":\"gerrant's fishy business\",\"at\":[3014,3224,0]"), get("Rope", 1, 1, "shop", "\"from\":\"Culinaromancer's Chest\",\"at\":[3219,9623,0]"),
			get("Feather", 1, 11, "shop", "\"from\":\"A shop nobody knows\",\"at\":[3000,3000,0]"), get("Rope", 1, 2, "shop", "\"from\":\"Blue Moon Inn\",\"at\":[3226,3399,0]"), get("Rope", 1, 3, "spawn", "\"at\":[3000,3000,0]"));
		assertArrayEquals("the keeper and the assistant", new int[]{2891, 2892}, t.route.lines.get(1).seller.npcs);
		assertEquals(0, t.route.lines.get(1).seller.objects.length);
		assertArrayEquals("a chest", new int[]{12309}, t.route.lines.get(2).seller.objects);
		assertEquals("Buy-food", t.route.lines.get(2).seller.option);
		assertNull(t.route.lines.get(3).seller);
		assertNotNull(t.route.lines.get(4).seller);
		assertNull("the wiki names no option", t.route.lines.get(4).seller.option);
		assertNull("picked up, not bought", t.route.lines.get(5).seller);
		assertNull(GUIDE.shop(null));
		assertNull(GUIDE.shop(""));
		// Only the seller of the present goal: the chest's turn comes when the feathers are there.
		game.here = new Spot(3100, 3100, 0);
		assertEquals("Feather", tick(t).get.item);
		assertEquals("Choose Trade there.", goal.note);
		game.bag.put(FEATHER, 10);
		Goal g = tick(t);
		assertEquals("Rope", g.get.item);
		assertEquals("Choose Buy-food there.", g.note);
		assertTrue(g.spot.same(new Spot(3219, 9623, 0)));
		game.bag.put(ROPE, 1);
		g = tick(t);
		assertEquals("a shop without a known seller still has a place to go to", "Feather", g.get.item);
		assertTrue(g.holds);
		assertNull(g.note);
	}

	/** Something to make is a goal like a purchase: the way leads to the wheel, which is marked, until the made thing is carried. */
	@Test
	public void aThingToMakeIsAGoalLikeAPurchase()
	{
		Tracker t = route("{\"item\":\"Bow string\",\"quantity\":2,\"stock\":2,\"how\":\"make\",\"from\":\"Spinning wheel\",\"at\":[3209,3213,1],\"uses\":[{\"item\":\"Flax\",\"quantity\":2}],\"tools\":[\"Knife\"]}",
			"{\"item\":\"Rope\",\"stock\":1,\"how\":\"make\",\"from\":\"Aggie\",\"at\":[3086,3258,0]}", "{\"item\":\"Feather\",\"stock\":1,\"how\":\"make\",\"from\":\"Tannery\",\"at\":[3275,3191,0]}");
		game.here = new Spot(3100, 3100, 0);
		Goal g = tick(t);
		assertEquals("still on the journey", Line.Kind.TRAVEL, t.current().kind);
		assertEquals(Goal.Kind.GET, g.kind);
		assertTrue(g.holds);
		assertTrue("the path goes to the wheel", g.spot.same(new Spot(3209, 3213, 1)));
		assertEquals("Make first", g.get.title);
		assertEquals("Use the Flax on the Spinning wheel to make 2 Bow string. You also need the Knife.", g.get.text);
		assertNull("the line says what to do at the wheel: no second line", g.note);
		assertArrayEquals("the wheel is what gets the mark", new int[]{14889}, g.get.seller.objects);
		assertEquals("Then: Talk to Duke Horacio in Lumbridge Castle", g.then);
		assertEquals(2, g.get.uses.size());
		assertEquals("Flax", g.get.uses.get(0).name);
		assertEquals(2, g.get.uses.get(0).quantity);
		assertArrayEquals(new int[]{1779}, g.get.uses.get(0).ids);
		assertTrue(g.get.uses.get(1).tool);
		// The box lists what it is made from and with, and what of that is missing.
		t.done();
		Bag bag = new Bag();
		bag.carried(java.util.Collections.singletonMap(946, 1));
		bag.bank(java.util.Collections.singletonMap(1779, 5));
		Shown s = Shown.of(t, bag, game.here);
		assertEquals("Make first", s.title);
		assertEquals(java.util.Arrays.asList("2 Bow string", "2 Flax", "Knife (tool)"), s.needs.stream().map(Shown.Need::label).collect(java.util.stream.Collectors.toList()));
		assertEquals(java.util.Arrays.asList(Bag.Have.MISSING, Bag.Have.BANK, Bag.Have.CARRIED), s.needs.stream().map(n -> n.have).collect(java.util.stream.Collectors.toList()));
		// Done when the made thing is with the player, by itself.
		game.here = new Spot(3209, 3214, 1);
		assertTrue(tick(t).there);
		game.bag.put(1777, 2);
		tick(t);
		g = tick(t);
		assertEquals("the next thing to make, with a person", "Rope", g.get.item);
		assertEquals("Talk to Aggie to make a Rope.", g.get.text);
		assertArrayEquals(new int[]{120}, g.get.seller.npcs);
		assertNull(g.note);
		t.skip();
		g = tick(t);
		assertEquals("a place the plugin has no numbers for still leads there", "Make a Feather at: Tannery.", g.get.text);
		assertNull(g.get.seller);
		assertTrue(g.holds && g.spot.same(new Spot(3275, 3191, 0)));
		assertNull(g.note);
	}

	/** Made on the spot, or at a thing of a kind that stands in many places: one line says how, and the nearest one in sight is the goal. */
	@Test
	public void aThingToMakeWithoutAPlaceSaysHowInOneLine()
	{
		game.here = new Spot(3100, 3100, 0);
		Tracker t = route("{\"item\":\"Feather\",\"stock\":1,\"how\":\"make\",\"uses\":[{\"item\":\"Weeds\"},{\"item\":\"Pot\"}]}");
		assertSame("on the journey the stop is the goal", Goal.STEP, tick(t));
		t.done();
		Goal g = tick(t);
		assertEquals(Line.Kind.PICKUP, t.current().kind);
		assertFalse("nothing is held back: the stop itself is where it is made", g.holds);
		assertNull(g.spot);
		assertEquals("Use the Weeds on the Pot to make a Feather.", g.get.text);
		assertNull("the line says it: no second line", g.note);
		// Made: the line is over by itself.
		game.bag.put(FEATHER, 1);
		tick(t);
		assertSame(Goal.STEP, tick(t));
		assertEquals(Line.Kind.STEP, t.current().kind);
		game.bag.clear();
		// An older route says neither: the item's one recipe does.
		assertEquals("Use the Knife on the Lemon to make Lemon slices.", note("{\"item\":\"Lemon slices\",\"stock\":1,\"how\":\"make\"}"));
		assertEquals("the recipe names the place", "Make 3 Rope at: Cooking range. You need: 12 Flax.", note("{\"item\":\"Rope\",\"quantity\":3,\"stock\":3,\"how\":\"make\"}"));
		assertEquals("4 for each of the 3", 12, route("{\"item\":\"Rope\",\"quantity\":3,\"stock\":3,\"how\":\"make\"}").route.lines.get(1).uses.get(0).quantity);
		assertEquals("Make a Feather at: Fire Altar. You need: Flax, Rope and Knife.", note("{\"item\":\"Feather\",\"how\":\"make\",\"from\":\"Fire Altar\",\"uses\":[{\"item\":\"Flax\"},{\"item\":\"Rope\"},{\"item\":\"Knife\"}]}"));
		assertEquals("Talk to Aggie to make a Feather.", note("{\"item\":\"Feather\",\"how\":\"make\",\"from\":\"Aggie\"}"));
		// Several ways to make it: the one at the place the route names, and without a place the plain one in the hand, as an example.
		assertEquals("Use the Flax on the Spinning wheel to make a Knife.", note("{\"item\":\"Knife\",\"how\":\"make\",\"from\":\"Spinning wheel\"}"));
		assertEquals("the spell with runes comes last", "For example: use the Feather on the Rope to make a Knife.", note("{\"item\":\"Knife\",\"how\":\"make\"}"));
		assertEquals("no way to make it there is known: nothing is made up", "Talk to Aggie to make a Knife.", note("{\"item\":\"Knife\",\"how\":\"make\",\"from\":\"Aggie\"}"));
		Tracker example = route("{\"item\":\"Knife\",\"how\":\"make\"}");
		example.done();
		assertTrue(example.current().guess);
		assertEquals("one way of several is not a list of what is missing", java.util.Collections.singletonList("Knife"), Shown.of(example, new Bag(), game.here).needs.stream().map(n -> n.name).collect(java.util.stream.Collectors.toList()));
		assertFalse(route("{\"item\":\"Knife\",\"how\":\"make\",\"from\":\"Spinning wheel\"}").route.lines.get(1).guess);
		assertEquals("Make a Feather. | Make it here. Press Done when you have it.", note("{\"item\":\"Feather\",\"how\":\"make\"}"));
		assertEquals("Make a Feather. You need: Knife.", note("{\"item\":\"Feather\",\"how\":\"make\",\"tools\":[\"Knife\"]}"));
		assertEquals("Chop down the Oak tree for 6 Oak logs.", note("{\"item\":\"Oak logs\",\"quantity\":6,\"how\":\"gather\",\"from\":\"Oak tree\"}"));
		assertEquals("Get Feather, dropped by Chicken. | Where to get this is not known. Press Done when you have it.", note("{\"item\":\"Feather\",\"how\":\"drop\",\"from\":\"Chicken\"}"));
		// A wheel of the right kind in sight: that is where the way leads, and it is marked.
		goal = null;
		Tracker wheel = route("{\"item\":\"Bow string\",\"stock\":1,\"how\":\"make\",\"from\":\"Spinning wheel\",\"uses\":[{\"item\":\"Flax\"}]}");
		wheel.done();
		assertNull(tick(wheel).note);
		assertEquals("Use the Flax on the Spinning wheel to make a Bow string.", wheel.current().text);
		seen = new Spot(3112, 3100, 0);
		g = tick(wheel);
		assertTrue(g.holds);
		assertTrue(g.spot.same(seen) && g.place.same(seen));
		assertNull(g.note);
		game.here = new Spot(3111, 3100, 0);
		g = tick(wheel);
		assertTrue(g.there);
		assertNull("at the wheel there is no more way to show", g.spot);
		assertNull(g.note);
		seen = null;
	}

	/** What is bought to make something of is used up in the making: the purchase does not come back when it is gone. */
	@Test
	public void whatGoesIntoTheMakingIsNotLost()
	{
		Tracker t = route(get("Flax", 1, 1, "shop", AT_SHOP), "{\"item\":\"Bow string\",\"stock\":1,\"how\":\"make\",\"uses\":[{\"item\":\"Flax\"}]}");
		game.here = SHOP;
		t.done();
		assertEquals("Flax", tick(t).get.item);
		game.bag.put(1779, 1);
		tick(t);
		tick(t);
		assertEquals("bought: now to make the string", "Bow string", t.current().item);
		assertNull(tick(t).note);
		assertEquals("Make a Bow string. You need: Flax.", t.current().text);
		// Spun: the flax is gone and the string is there.
		game.bag.clear();
		game.bag.put(1777, 1);
		tick(t);
		tick(t);
		tick(t);
		assertEquals(Line.Kind.STEP, t.current().kind);
		assertSame(Goal.STEP, tick(t));
		// While the string is still to make, the flax that went into a failed try does not come back either.
		goal = null;
		Tracker again = route(get("Flax", 1, 1, "shop", AT_SHOP), "{\"item\":\"Bow string\",\"stock\":1,\"how\":\"make\",\"uses\":[{\"item\":\"Flax\"}]}");
		game.bag.clear();
		again.done();
		tick(again);
		game.bag.put(1779, 1);
		tick(again);
		tick(again);
		game.bag.clear();
		tick(again);
		tick(again);
		assertEquals("Bow string", tick(again).get.item);
	}

	/** A route that names no place for a furnace: the one beside the stop, from the plugin's own list. */
	@Test
	public void theFurnaceBesideTheStopIsWhereItIsMade()
	{
		game.here = new Spot(3100, 3100, 0);
		Tracker t = route("{\"item\":\"Feather\",\"stock\":1,\"how\":\"make\",\"from\":\"Furnace\",\"uses\":[{\"item\":\"Rope\"}]}", "{\"item\":\"Rope\",\"stock\":1,\"how\":\"make\",\"from\":\"Lamp oil still\"}",
			"{\"item\":\"Knife\",\"stock\":1,\"how\":\"make\",\"from\":\"Furnace\"}", "{\"item\":\"Oak logs\",\"how\":\"gather\",\"from\":\"Oak tree\"}");
		Line furnace = t.route.lines.get(1);
		assertTrue("the nearest of the three, 18 tiles from the stop", furnace.spot.same(new Spot(3225, 3240, 0)));
		assertEquals("the line keeps the name it had without a place", "get|Feather|1|", furnace.key.substring(0, 14));
		assertFalse(furnace.key.contains("3225"));
		Goal g = tick(t);
		assertTrue(g.holds && g.spot.same(furnace.spot));
		assertEquals("Use the Rope on the Furnace to make a Feather.", g.get.text);
		assertNull(g.note);
		assertNull("the only one in the list, but far away: the list need not be whole", t.route.lines.get(2).spot);
		assertTrue(t.route.lines.get(3).spot.same(furnace.spot));
		assertEquals("the way that is made at the furnace", "Lemon", t.route.lines.get(3).uses.get(0).name);
		assertNull("a tree without a list of places: the one in sight is looked for", t.route.lines.get(4).spot);
		// No furnace within 30 tiles of the stop: none is made up.
		Guide.Shop far = new Guide.Shop();
		far.spots = new int[][]{{2976, 3369, 0}, {3300, 3300, 0}};
		assertNull(far.beside(new Spot(3210, 3222, 0)));
		assertNull(far.beside(null));
		assertNull(new Guide.Shop().beside(new Spot(3210, 3222, 0)));
	}

	/** What the box says for a pickup without a place, once it is the line in the box: its words, and after a bar the second line when there is one. */
	private String note(String pickup)
	{
		goal = null;
		Tracker t = route(pickup);
		t.done();
		Goal g = tick(t);
		assertFalse(g.holds);
		return g.note == null ? g.get.text : g.get.text + " | " + g.note;
	}

	/**
	 * The whole test route: each thing to get is a line of its own, and each either leads to a place or says in one line that it is made or
	 * gathered on the spot. The numbers are printed, since the route changes whenever the planner does.
	 */
	@Test
	public void everyThingToGetInTheTestRouteLeadsSomewhereOrIsDoneOnTheSpot() throws Exception
	{
		String text = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("demo/test-route.txt")), java.nio.charset.StandardCharsets.UTF_8);
		RouteFile file = RouteFile.parse(GSON, text.trim());
		Route r = Route.of(file, TestData.GUIDE);
		Tracker t = new Tracker(r);
		java.util.Map<String, Integer> n = new java.util.TreeMap<>();
		java.util.List<String> lost = new java.util.ArrayList<>();
		java.util.Set<String> placeless = new java.util.TreeSet<>();
		java.util.Set<String> found = new java.util.TreeSet<>();
		java.util.Set<String> open = new java.util.TreeSet<>();
		java.util.List<RouteFile.Pickup> asked = file.stops.stream().flatMap(s -> s.pickups.stream()).collect(java.util.stream.Collectors.toList());
		int lines = 0;
		for (int i = 0; i < r.lines.size(); i++)
		{
			Line l = r.lines.get(i);
			if (l.kind != Line.Kind.PICKUP)
			{
				continue;
			}
			// In the plan's order, except what is made in the player's own house: see Route.atHome.
			RouteFile.Pickup p = file.stops.get(l.stop).pickups.stream().filter(x -> asked.contains(x) && x.item.equals(l.item)).findFirst().orElse(null);
			assertNotNull(l.text, p);
			asked.remove(p);
			lines++;
			assertEquals(p.item, l.item);
			String kind = l.make ? "made" : l.gather ? "gathered" : l.title.equals("Buy first") ? "bought" : "picked up or other";
			n.merge(kind, 1, Integer::sum);
			t.jump(i);
			Goal g = Goal.of(t, game, null, false, false, null, l.seller == null ? null : l.seller.option, null);
			assertSame(l, g.get);
			if (l.spot != null)
			{
				n.merge(kind + ", leads to a place", 1, Integer::sum);
				if (p.at == null)
				{
					n.merge("place from the plugin's own list", 1, Integer::sum);
					Spot stop = file.stops.get(l.stop).spot();
					found.add(l.item + " (" + l.from + (stop == null ? "" : ", " + stop.distance(l.spot) + " tiles from the stop") + ")");
				}
				n.merge(l.seller != null ? "with something to mark there" : "place only", 1, Integer::sum);
				// A kind of thing that the route does not name exactly, such as "Pickaxe", is seen through the step that asks for it.
				assertTrue(l.text, l.has().length == 0 ? !g.holds : g.holds && g.spot.same(l.spot));
				continue;
			}
			assertFalse(g.holds);
			String says = Goal.onTheSpot(l);
			// Said by the line itself, or in one more line.
			if (l.text.endsWith("yourself: the route has no way planned for it."))
			{
				open.add(l.item); // the planner knows no way, and the line says so: see NotPlannedTest
				continue;
			}
			if (!l.says && (says == null || (!says.startsWith("Make ") && !says.startsWith("Get it here"))))
			{
				lost.add(r.number(l) + " " + l.text);
				continue;
			}
			n.merge(kind + ", on the spot", 1, Integer::sum);
			if (!l.from.isEmpty())
			{
				placeless.add(l.item + " (" + l.from + (l.seller != null ? ", marked and led to once in sight" : "") + ")");
			}
			n.merge(l.guess ? "says one way of several" : "says the way or nothing", 1, Integer::sum);
			n.merge(l.seller != null ? "on the spot, leads to the nearest one in sight" : !l.uses.isEmpty() ? "on the spot, says what from" : "on the spot, says only that", 1, Integer::sum);
		}
		System.out.println("TEST ROUTE, things to get: " + lines + " " + n);
		System.out.println("TEST ROUTE, at a named place without a place: " + placeless);
		System.out.println("TEST ROUTE, place from the plugin's own list: " + found);
		assertEquals("each thing to get is a line of its own", file.stops.stream().mapToInt(s -> s.pickups.size()).sum(), lines);
		assertTrue("neither a place nor a word on how: " + lost, lost.isEmpty());
		assertTrue("only a few things without a way: " + open, open.size() <= 6);
	}

	/** The test route in the demo folder: every purchase with a place leads there first. */
	@Test
	public void theTestRouteLeadsToItsShops() throws Exception
	{
		String text = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("demo/test-route.txt")), java.nio.charset.StandardCharsets.UTF_8);
		Route r = Route.of(RouteFile.parse(GSON, text.trim()), TestData.GUIDE);
		Tracker t = new Tracker(r);
		// The first purchase with a place, whatever the route of today buys first.
		int at = 0;
		while (!r.lines.get(at).title.equals("Buy first") || r.lines.get(at).spot == null || r.lines.get(at).has().length == 0)
		{
			at++;
		}
		Line buy = r.lines.get(at);
		t.jump(at);
		game.here = new Spot(buy.spot.x + 23, buy.spot.y + 26, buy.spot.plane);
		Goal g = tick(t);
		assertEquals(buy.item, g.get.item);
		assertTrue(g.holds);
		assertTrue(g.spot.same(buy.spot));
	}
}
