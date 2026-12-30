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
	private static final Guide GUIDE = Guide.read(GSON, new StringReader("{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"stamp\":\"test\",\"items\":{\"Feather\":[314],\"Rope\":[954]},"
		+ "\"shops\":{\"Gerrant's Fishy Business.\":{\"npcs\":[2891,2892],\"option\":\"Trade\"},\"Culinaromancer's Chest\":{\"objects\":[12309],\"option\":\"Buy-food\"},\"Blue Moon Inn\":{\"npcs\":[1312]}},"
		+ "\"quests\":[{\"name\":\"Rune Mysteries\",\"steps\":[{\"n\":1,\"text\":\"Talk to Duke Horacio in Lumbridge Castle.\",\"at\":[3210,3222,1]},{\"n\":2,\"text\":\"Bring the talisman to Sedridor.\",\"at\":[3104,9571,0]}]}]}"));
	private static final String AT_SHOP = "\"from\":\"Gerrant's Fishy Business.\",\"at\":[3014,3224,0]";

	private final TestData.Game game = new TestData.Game();
	private Goal goal;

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
		goal = Goal.of(t, game, goal, shopOpen, bankOpen, BANK, get == null || get.seller == null ? null : get.seller.option);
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
		assertEquals("ten to carry", 10, g.more);
		// Without a known bank place the box still says it, and no path leads to the shop.
		game.bank.put(FEATHER, 10);
		Goal nowhere = Goal.of(part, game, null, false, false, null, null);
		assertEquals(Goal.Kind.BANK, nowhere.kind);
		assertNull(nowhere.spot);
		assertTrue(nowhere.holds);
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
		assertEquals("Buy 5 Feather at Gerrant's Fishy Business..", g.get.text);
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

	/** The test route in the demo folder: every purchase with a place leads there first. */
	@Test
	public void theTestRouteLeadsToItsShops() throws Exception
	{
		String text = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("demo/test-route.txt")), java.nio.charset.StandardCharsets.UTF_8);
		Route r = Route.of(RouteFile.parse(GSON, text.trim()), TestData.GUIDE);
		Tracker t = new Tracker(r);
		int stop = 0;
		while (r.file.stops.get(stop).n != 4)
		{
			stop++;
		}
		t.jump(r.firstLine(stop));
		game.here = new Spot(1700, 3140, 0);
		Goal g = tick(t);
		assertEquals("Needle", g.get.item);
		assertTrue(g.holds);
		assertTrue(g.spot.same(new Spot(1677, 3114, 0)));
		assertEquals(4, g.more);
	}
}
