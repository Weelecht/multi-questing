package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Test;

/** What to buy in a shop: the counting, without the game. */
public class ShopListTest
{
	private static final int FEATHER = GUIDE.itemIds("Feather")[0];
	private static final int FEATHER_PACK = 11881;
	private static final int JUG = GUIDE.itemIds("Jug")[0];
	private static final int JUG_OF_WATER = GUIDE.itemIds("Jug of water")[0];
	private static final int JUG_OF_WINE = 1993;
	private static final int NEEDLE = GUIDE.itemIds("Needle")[0];
	private static final int SILK = GUIDE.itemIds("Silk")[0];
	private static final int ROPE = GUIDE.itemIds("Rope")[0];
	private static final int COINS = 995;
	private static final int TOKKUL = 6529;
	private static final String STALL = "\"from\":\"Fortis Silk Stall\",\"at\":[1677,3114,0]";
	private static final Spot AT_STALL = new Spot(1678, 3115, 0);

	private final TestData.Game game = new TestData.Game();
	/** The same things as the game says, the way the shop window asks for them. */
	private final ShopList.Have have = new ShopList.Have()
	{
		@Override
		public int owned(int[] ids)
		{
			return game.owned(ids);
		}

		@Override
		public int withYou(int[] ids)
		{
			return game.carried(ids);
		}
	};
	private final Map<Integer, String> names = new HashMap<>();
	private Spot here;
	private String title;

	private static String buy(String item, int quantity, int stock, String more)
	{
		return "{\"item\":\"" + item + "\",\"quantity\":" + quantity + (stock > 0 ? ",\"stock\":" + stock : "") + ",\"how\":\"shop\"" + (more.isEmpty() ? "" : "," + more) + "}";
	}

	private static String stop(int n, String... pickups)
	{
		return "{\"n\":" + n + ",\"place\":\"Place " + n + "\",\"at\":[3200,3200,0],\"pickups\":[" + String.join(",", pickups) + "],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"" + n + "\"}]}";
	}

	private static Tracker route(String... stops)
	{
		return new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[" + String.join(",", stops) + "]}"), GUIDE));
	}

	private static ShopList.Slot slot(int index, int item, int stock)
	{
		return new ShopList.Slot(index, item, stock);
	}

	private ShopList.Plan plan(Tracker t, ShopList.Slot... slots)
	{
		return ShopList.plan(ShopList.wants(t, have, here, title, Packs.ALL), Arrays.asList(slots), Packs.ALL, have, Packs.COINS, names::get);
	}

	private static List<String> labels(ShopList.Plan p)
	{
		return p.marks.stream().map(m -> m.slot + ": " + m.label).collect(Collectors.toList());
	}

	private static List<String> rows(ShopList.Plan p)
	{
		return p.rows.stream().map(r -> r.left + " | " + r.right).collect(Collectors.toList());
	}

	@Test
	public void theNumberFollowsWhatYouHave()
	{
		Tracker t = route(stop(1, buy("Feather", 10, 10, ""), buy("Rope", 1, 1, "")));
		ShopList.Slot feathers = slot(3, FEATHER, 1000);
		assertEquals(Arrays.asList("3: 10 more"), labels(plan(t, feathers)));
		assertEquals(Arrays.asList("Feather | 10 more"), rows(plan(t, feathers)));
		game.bag.put(FEATHER, 4);
		assertEquals("too few", Arrays.asList("3: 6 more"), labels(plan(t, feathers)));
		game.bag.put(FEATHER, 10);
		assertTrue("enough: the mark is gone", plan(t, feathers).isEmpty());
		game.bag.put(FEATHER, 12);
		assertTrue(plan(t, feathers).isEmpty());
		game.bag.put(FEATHER, 7);
		assertEquals("three were dropped before the line was ticked", Arrays.asList("3: 3 more"), labels(plan(t, feathers)));
		assertNull("another place in the shop", plan(t, feathers).mark(4, FEATHER));
		assertNotNull(plan(t, feathers).mark(3, FEATHER));
	}

	/** Bought, the route moved on, and then the items were used: the shop stays quiet. */
	@Test
	public void doesNotAskAgainForWhatWasUsedLater()
	{
		Tracker t = route(stop(1, buy("Feather", 5, 5, "")), stop(2));
		ShopList.Slot feathers = slot(0, FEATHER, 1000);
		assertEquals(1, plan(t, feathers).marks.size());
		game.bag.put(FEATHER, 5);
		t.advance(game);
		assertTrue("the game saw it twice: the purchase is done", t.advance(game));
		assertEquals(Line.Kind.STEP, t.current().kind);
		game.bag.clear();
		assertTrue(plan(t, feathers).isEmpty());
		// The same when the player ticks it without having the items.
		Tracker own = route(stop(1, buy("Feather", 5, 5, "")));
		own.done();
		assertTrue(plan(own, feathers).isEmpty());
		Tracker skipped = route(stop(1, buy("Feather", 5, 5, "")));
		skipped.skip();
		assertTrue(plan(skipped, feathers).isEmpty());
	}

	/** A route of now says how many to own, bank and all. An older one only says how many to get: the planner took the bank off already. */
	@Test
	public void theBankCountsWhenTheRouteMeansIt()
	{
		Tracker now = route(stop(1, buy("Feather", 2, 10, "")));
		Tracker older = route(stop(1, buy("Feather", 2, 0, "")));
		ShopList.Slot feathers = slot(0, FEATHER, 1000);
		game.bank = new HashMap<>();
		game.bank.put(FEATHER, 7);
		assertEquals(Arrays.asList("0: 3 more"), labels(plan(now, feathers)));
		assertEquals("an older route", Arrays.asList("0: 2 more"), labels(plan(older, feathers)));
		game.bag.put(FEATHER, 2);
		assertEquals(Arrays.asList("0: 1 more"), labels(plan(now, feathers)));
		assertTrue(plan(older, feathers).isEmpty());
		game.bank.put(FEATHER, 8);
		assertTrue(plan(now, feathers).isEmpty());
	}

	@Test
	public void anOlderRouteStillLoadsAndCounts()
	{
		Tracker t = route(stop(1, buy("Feather", 3, 0, ""), buy("Feather", 2, 0, "")), stop(2, buy("Feather", 9, 0, STALL)));
		here = AT_STALL;
		assertEquals("both purchases of this stop, and none of a later one", Arrays.asList("0: 5 more"), labels(plan(t, slot(0, FEATHER, 1000))));
		assertEquals(0, t.route.file.stops.get(0).pickups.get(0).price);
		assertNull(t.route.file.stops.get(0).pickups.get(0).coin);
	}

	/** Only the item's number counts. */
	@Test
	public void aJugIsNotAJugOfWaterOrWine()
	{
		Tracker t = route(stop(1, buy("Jug", 2, 2, "")));
		assertTrue(plan(t, slot(0, JUG_OF_WATER, 10), slot(1, JUG_OF_WINE, 10)).isEmpty());
		assertEquals(Arrays.asList("2: 2 more"), labels(plan(t, slot(0, JUG_OF_WATER, 10), slot(1, JUG_OF_WINE, 10), slot(2, JUG, 10))));
		game.bag.put(JUG_OF_WATER, 5);
		game.bag.put(JUG_OF_WINE, 5);
		assertEquals("full jugs are not jugs", Arrays.asList("2: 2 more"), labels(plan(t, slot(2, JUG, 10))));
		Tracker water = route(stop(1, buy("Jug of water", 1, 1, "")));
		game.bag.clear();
		game.bag.put(JUG, 3);
		assertEquals(Arrays.asList("0: 1 more"), labels(plan(water, slot(0, JUG_OF_WATER, 10), slot(2, JUG, 10))));
	}

	@Test
	public void aShopWithoutTheItemShowsNothing()
	{
		Tracker t = route(stop(1, buy("Feather", 5, 5, "")));
		assertTrue(plan(t).isEmpty());
		assertTrue(plan(t, slot(0, ROPE, 5), slot(1, NEEDLE, 5)).isEmpty());
		assertTrue("what is not bought is not marked in a shop", plan(route(stop(1, "{\"item\":\"Feather\",\"quantity\":5,\"stock\":5,\"how\":\"spawn\"}")), slot(0, FEATHER, 9)).isEmpty());
	}

	/** The route sends the player to this very shop for it, and it is not on the shelf: that is said, not passed over in silence. */
	@Test
	public void saysWhenTheShopDoesNotSellIt()
	{
		Tracker t = route(stop(1, buy("Silk", 2, 2, STALL), buy("Rope", 1, 1, "\"from\":\"Other Shop\"")), stop(2, buy("Needle", 1, 3, STALL)));
		title = "Fortis Silk Stall";
		ShopList.Plan p = plan(t, slot(0, FEATHER, 10));
		assertTrue(p.marks.isEmpty());
		assertEquals("what another shop sells is not named, what a later stop buys here is", Arrays.asList("This shop does not sell Silk.", "This shop does not sell Needle."), p.notes);
		assertEquals("by its place as well as by its name", 2, ShopList.wants(t, have, AT_STALL, null, Packs.ALL).stream().filter(w -> w.here).count());
		game.bag.put(SILK, 2);
		game.bag.put(NEEDLE, 3);
		assertTrue("nothing to buy: nothing to say", plan(t, slot(0, FEATHER, 10)).isEmpty());
		game.bag.clear();
		assertEquals("on the shelf: no such sentence", Arrays.asList("This shop does not sell Needle."), plan(t, slot(0, SILK, 10)).notes.stream().filter(n -> n.startsWith("This shop")).collect(Collectors.toList()));
		title = "General Store";
		assertTrue("a shop that the route does not name stays quiet", plan(t, slot(0, FEATHER, 10)).isEmpty());
	}

	@Test
	public void packsCountAsWhatIsInThem()
	{
		names.put(FEATHER_PACK, "Feather pack");
		Tracker t = route(stop(1, buy("Feather", 60, 60, "")));
		ShopList.Slot loose = slot(0, FEATHER, 1000);
		ShopList.Slot packs = slot(1, FEATHER_PACK, 10);
		assertEquals("loose ones are for sale and are enough", Arrays.asList("0: 60 more"), labels(plan(t, loose, packs)));
		ShopList.Plan only = plan(t, packs);
		assertEquals("no loose ones here", Arrays.asList("1: 1 pack"), labels(only));
		assertEquals(Arrays.asList("Feather pack | 1 pack"), rows(only));
		assertEquals(Arrays.asList("A pack holds 100 Feather. You need 60."), only.notes);
		ShopList.Plan few = plan(t, slot(0, FEATHER, 30), packs);
		assertEquals("the loose ones run out", Arrays.asList("1: 1 pack"), labels(few));
		assertEquals(Arrays.asList("A pack holds 100 Feather. You need 60, and the shop has only 30 loose."), few.notes);
		assertEquals("sold out", Arrays.asList("1: 1 pack"), labels(plan(t, slot(0, FEATHER, 0), packs)));

		Tracker many = route(stop(1, buy("Feather", 250, 250, "")));
		assertEquals("whole packs, and the rest loose", Arrays.asList("1: 2 packs", "0: 50 more"), labels(plan(many, loose, packs)));
		assertEquals(Arrays.asList("1: 3 packs"), labels(plan(many, packs)));
		assertEquals("more packs than the shop has", Arrays.asList("1: 3 packs, has 2"), labels(plan(many, slot(1, FEATHER_PACK, 2))));
		game.bag.put(FEATHER, 50);
		assertEquals(Arrays.asList("1: 2 packs"), labels(plan(many, loose, packs)));

		// A pack that was bought counts before it is opened, and the list says to open it.
		game.bag.clear();
		game.bag.put(FEATHER_PACK, 1);
		ShopList.Plan bought = plan(t, loose, packs);
		assertTrue(bought.marks.isEmpty());
		assertEquals(Arrays.asList("Open the pack you have: it holds enough Feather."), bought.notes);
		game.bag.put(FEATHER, 100);
		game.bag.remove(FEATHER_PACK);
		assertTrue(plan(t, loose, packs).isEmpty());
	}

	/** What a quest hands out or sells in its own steps is Quest Helper's to show, while it guides. */
	@Test
	public void leavesToQuestHelperWhatTheQuestGivesItself()
	{
		Tracker t = route(stop(1, buy("Feather", 5, 5, ""), buy("Rope", 1, 1, "")));
		t.route.lines.get(0).inQuest = true;
		ShopList.Slot[] stock = {slot(0, FEATHER, 100), slot(1, ROPE, 10)};
		assertEquals("our own steps: bought as before", Arrays.asList("0: 5 more", "1: 1 more"), labels(plan(t, stock)));
		t.guided(true);
		assertEquals(Arrays.asList("1: 1 more"), labels(plan(t, stock)));
	}

	/** Two quests that need the same thing at one stop: one number for both. */
	@Test
	public void severalQuestsAreBoughtForInOneGo()
	{
		Tracker t = route(stop(1, buy("Feather", 3, 3, ""), buy("Rope", 1, 1, ""), buy("Feather", 2, 5, "")));
		ShopList.Slot feathers = slot(0, FEATHER, 1000);
		assertEquals(Arrays.asList("0: 5 more"), labels(plan(t, feathers)));
		game.bag.put(FEATHER, 3);
		assertEquals(Arrays.asList("0: 2 more"), labels(plan(t, feathers)));
		// The first of the two is ticked: the second still wants its own.
		t.done();
		assertEquals(Arrays.asList("0: 2 more"), labels(plan(t, feathers)));
		game.bag.put(FEATHER, 5);
		assertTrue(plan(t, feathers).isEmpty());
	}

	/** With the finished thing there is no need for what it is made from. */
	@Test
	public void anIngredientIsNotBoughtWithTheFinishedThing()
	{
		Tracker t = route(stop(1, "{\"item\":\"Egg\",\"quantity\":1,\"stock\":1,\"how\":\"shop\",\"parts\":[{\"item\":\"Bucket of milk\",\"stock\":1}]}"));
		ShopList.Slot eggs = slot(0, GUIDE.itemIds("Egg")[0], 10);
		assertEquals(1, plan(t, eggs).marks.size());
		game.bag.put(GUIDE.itemIds("Bucket of milk")[0], 1);
		assertTrue(plan(t, eggs).isEmpty());
	}

	/** What the next stops buy in this same shop is shown as well, apart from what is for now. Other shops' things are not. */
	@Test
	public void showsWhatTheNextStopsBuyInThisShop()
	{
		Tracker t = route(stop(1, buy("Needle", 2, 2, STALL)), stop(2, buy("Rope", 1, 1, "\"from\":\"Ned's Handmade Rope\",\"at\":[3099,3259,0]")), stop(3, buy("Silk", 15, 15, STALL)),
			stop(4), stop(5), stop(6), stop(7, buy("Feather", 9, 9, STALL)));
		ShopList.Slot[] stock = {slot(0, NEEDLE, 10), slot(1, SILK, 50), slot(2, ROPE, 10), slot(3, FEATHER, 100)};
		here = AT_STALL;
		ShopList.Plan p = plan(t, stock);
		assertEquals("the rope is for another shop, the feathers too far ahead", Arrays.asList("0: 2 more", "1: 15 more"), labels(p));
		assertFalse(p.marks.get(0).later);
		assertTrue(p.marks.get(1).later);
		assertEquals(Arrays.asList("Needle | 2 more", "Silk (stop 3) | 15 more"), rows(p));
		here = new Spot(3200, 3200, 0);
		assertEquals("somewhere else, a shop of another name", Arrays.asList("0: 2 more"), labels(plan(t, stock)));
		title = "Fortis Silk Stall.";
		assertEquals("known by its name", Arrays.asList("0: 2 more", "1: 15 more"), labels(plan(t, stock)));
		here = null;
		title = null;
		assertEquals(Arrays.asList("0: 2 more"), labels(plan(t, stock)));

		// The same item now and later: first what is for now, then the rest.
		Tracker twice = route(stop(1, buy("Feather", 3, 3, STALL)), stop(2, buy("Feather", 5, 8, STALL)));
		here = AT_STALL;
		ShopList.Plan first = plan(twice, slot(0, FEATHER, 100));
		assertEquals(Arrays.asList("0: 3 more"), labels(first));
		assertFalse(first.marks.get(0).later);
		assertEquals(Arrays.asList("Feather | 3 more", "also for stop 2 | 5 more"), rows(first));
		game.bag.put(FEATHER, 3);
		ShopList.Plan then = plan(twice, slot(0, FEATHER, 100));
		assertEquals(Arrays.asList("0: 5 more"), labels(then));
		assertTrue(then.marks.get(0).later);
		game.bag.put(FEATHER, 8);
		assertTrue(plan(twice, slot(0, FEATHER, 100)).isEmpty());
	}

	@Test
	public void saysWhenTheShopHasTooFew()
	{
		Tracker t = route(stop(1, buy("Feather", 12, 12, "")));
		ShopList.Plan p = plan(t, slot(0, FEATHER, 5));
		assertEquals(Arrays.asList("0: 12, has 5"), labels(p));
		assertTrue(p.marks.get(0).low);
		assertEquals(Arrays.asList("The shop has only 5 Feather: change world or wait."), p.notes);
		assertEquals(Arrays.asList("The shop has no Feather left: change world or wait."), plan(t, slot(0, FEATHER, 0)).notes);
		assertFalse(plan(t, slot(0, FEATHER, 12)).marks.get(0).low);
	}

	/** Only when the route says what one costs. The price is the one at the usual stock, so it is "about". */
	@Test
	public void saysHowManyCoinsAreMissing()
	{
		Tracker t = route(stop(1, buy("Feather", 12, 12, "\"price\":3"), buy("Rope", 2, 2, "\"price\":18")), stop(2, buy("Needle", 5, 5, "\"price\":1000," + STALL)));
		here = AT_STALL;
		ShopList.Slot[] stock = {slot(0, FEATHER, 500), slot(1, ROPE, 10), slot(2, NEEDLE, 10)};
		assertEquals("12 times 3 and 2 times 18; what is for later is not on the bill", Arrays.asList("About 72 coins short."), plan(t, stock).notes);
		game.bag.put(COINS, 50);
		assertEquals(Arrays.asList("About 22 coins short."), plan(t, stock).notes);
		game.bag.put(FEATHER, 6);
		assertEquals(Arrays.asList("About 4 coins short."), plan(t, stock).notes);
		game.bank = new HashMap<>();
		game.bank.put(COINS, 100_000);
		assertEquals("coins in the bank do not pay", Arrays.asList("About 4 coins short."), plan(t, stock).notes);
		game.bag.put(COINS, 54);
		assertTrue(plan(t, stock).notes.isEmpty());
		assertEquals(3, plan(t, stock).marks.size());
		assertTrue("no price, no word about coins", plan(route(stop(1, buy("Feather", 12, 12, ""))), stock).notes.isEmpty());

		Tracker other = route(stop(1, buy("Feather", 1500, 1500, "\"price\":3,\"coin\":\"Tokkul\"")));
		game.bag.clear();
		game.bank = null;
		game.bag.put(COINS, 1_000_000);
		assertEquals("this shop does not take coins", Arrays.asList("About 4,500 Tokkul short."), plan(other, slot(0, FEATHER, 5000)).notes);
		game.bag.put(TOKKUL, 4500);
		assertTrue(plan(other, slot(0, FEATHER, 5000)).notes.isEmpty());
		assertTrue("something we do not know as an item: nothing is said", plan(route(stop(1, buy("Feather", 5, 5, "\"price\":3,\"coin\":\"Points\""))), stock).notes.isEmpty());
	}

	/** Needles at the Fortis Silk Stall now, where the next stop buys silk. */
	@Test
	public void twoStopsAtTheSilkStall()
	{
		String stall = "\"from\":\"Fortis Silk Stall\",\"at\":[1677,3114,0]";
		Tracker t = route(stop(1, buy("Needle", 4, 4, stall)), stop(2, buy("Silk", 15, 15, stall)));
		here = AT_STALL;
		title = "Fortis Silk Stall";
		ShopList.Plan p = plan(t, slot(0, SILK, 50), slot(1, NEEDLE, 10), slot(2, GUIDE.itemIds("Thread")[0], 100));
		assertEquals(Arrays.asList("1: 4 more", "0: 15 more"), labels(p));
		assertEquals(Arrays.asList("Needle | 4 more", "Silk (stop 2) | 15 more"), rows(p));
		assertTrue("this route has no prices", p.notes.isEmpty());
	}

	/** The route in the demo folder: every purchase finds its line, a line for each pickup, in their order. */
	@Test
	public void everyPurchaseOfTheTestRouteHasItsLine() throws Exception
	{
		String text = new String(Files.readAllBytes(Paths.get("demo/test-route.txt")), StandardCharsets.UTF_8);
		Route r = Route.of(RouteFile.parse(GSON, text.trim()), GUIDE);
		int lines = 0;
		List<String> bought = new ArrayList<>();
		for (int s = 0; s < r.stops(); s++)
		{
			// In the plan's order, except what is made in the player's own house: that waits for its step.
			List<String> asked = new ArrayList<>();
			List<String> here = new ArrayList<>();
			List<String> home = new ArrayList<>();
			r.file.stops.get(s).pickups.forEach(x -> asked.add(x.item));
			for (int i = r.firstLine(s); i < r.endLine(s); i++)
			{
				if (r.lines.get(i).kind == Line.Kind.PICKUP)
				{
					(r.lines.get(i).home ? home : here).add(r.lines.get(i).item);
					lines++;
				}
			}
			assertEquals(asked.size(), here.size() + home.size());
			home.forEach(x -> assertTrue(x, asked.remove(x)));
			assertEquals(asked, here);
			r.file.stops.get(s).pickups.stream().filter(x -> "shop".equals(x.how)).forEach(x -> bought.add(x.item));
		}
		assertTrue("pickups: " + lines, lines > 300);
		assertTrue("bought: " + bought.size(), bought.size() > 100);
	}

	@Test
	public void namesOfShopsAreComparedWithoutDotsAndCapitals()
	{
		assertEquals(ShopList.key("Jatix's Herblore Shop."), ShopList.key("jatix's herblore shop"));
		assertEquals("", ShopList.key(null));
		assertFalse(ShopList.key("Varrock General Store").equals(ShopList.key("Falador General Store")));
	}

	/** Every pack opens into one thing, and nothing is both a pack and what a pack holds. */
	@Test
	public void thePacks()
	{
		assertEquals(FEATHER, Packs.ALL.get(FEATHER_PACK).item);
		assertEquals(100, Packs.ALL.get(FEATHER_PACK).holds);
		Packs.ALL.forEach((pack, in) -> assertFalse(pack + " holds a pack", Packs.ALL.containsKey(in.item)));
		assertEquals(COINS, Packs.COINS.get("Coins")[0]);
		assertEquals(TOKKUL, Packs.COINS.get("Tokkul")[0]);
	}
}
