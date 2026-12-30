package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.StringReader;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/** The coins to take along for what is bought and paid before the next bank. */
public class CoinsTest
{
	private static final int COINS = 995;
	private static final int TOKKUL = 6529;
	private static final int FEATHER = 314;
	private static final int ROPE = 954;
	private static final int BUCKET = 1925;
	private static final Guide GUIDE = Guide.read(GSON, new StringReader("{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"stamp\":\"test\",\"items\":{\"Feather\":[314],\"Rope\":[954],\"Bucket\":[1925]},"
		+ "\"shops\":{\"Lumbridge General Store\":{\"npcs\":[2813],\"option\":\"Trade\",\"rise\":24},\"Gerrant's Fishy Business.\":{\"npcs\":[2891],\"option\":\"Trade\",\"rise\":10}},"
		+ "\"quests\":[{\"name\":\"Rune Mysteries\",\"steps\":[{\"n\":1,\"text\":\"Talk to Duke Horacio.\",\"at\":[3210,3222,1]},{\"n\":2,\"text\":\"Bring the talisman to Sedridor.\",\"at\":[3104,9571,0]},{\"n\":3,\"text\":\"Go to Aubury.\",\"at\":[3253,3401,0]}]}]}"));

	private static String buy(String item, int n, int price, String more)
	{
		return "{\"item\":\"" + item + "\",\"quantity\":" + n + ",\"stock\":" + n + ",\"how\":\"shop\",\"price\":" + price + (more.isEmpty() ? "" : "," + more) + "}";
	}

	private static String stop(int n, String place, boolean bank, String pay, String pickups, int step)
	{
		return "{\"n\":" + n + ",\"place\":\"" + place + "\",\"at\":[" + (3000 + 100 * n) + ",3200,0],\"travel\":\"A teleport\"" + (bank ? ",\"bank\":true" : "") + (pay.isEmpty() ? "" : ",\"pay\":[" + pay + "]")
			+ ",\"pickups\":[" + pickups + "],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"" + step + "\"}]}";
	}

	private static Tracker route(String... stops)
	{
		return new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[" + String.join(",", stops) + "]}"), GUIDE));
	}

	/** Lumbridge with a bank, Port Sarim by ship, Draynor with the next bank. Three lines at each stop: the journey, the purchase, the step. */
	private static Tracker usual()
	{
		return route(
			stop(1, "Lumbridge", true, "", buy("Bucket", 5, 2, "\"from\":\"Lumbridge General Store\""), 1),
			stop(2, "Port Sarim", false, "{\"what\":\"Ship to Karamja\",\"coins\":30,\"kind\":\"fare\"}", buy("Feather", 10, 2, "\"from\":\"Gerrant's Fishy Business.\""), 2),
			stop(3, "Draynor", true, "", buy("Rope", 1, 18, ""), 3));
	}

	private static Map<Integer, Integer> items(int... pairs)
	{
		Map<Integer, Integer> m = new HashMap<>();
		for (int i = 0; i + 1 < pairs.length; i += 2)
		{
			m.put(pairs[i], pairs[i + 1]);
		}
		return m;
	}

	private static Coins count(Tracker t, Bag bag)
	{
		return Coins.of(t, bag, BankStretch.of(t.route, t.position(), null));
	}

	private static String say(Tracker t, Bag bag)
	{
		Coins.Say s = count(t, bag).say(bag, false);
		return s == null ? null : s.text;
	}

	/** Purchases and fares up to the next stop with a bank, each purchase a little dearer with every one bought, and all of it rounded up. */
	@Test
	public void addsUpWhatIsPaidBeforeTheNextBank()
	{
		Tracker t = usual();
		Bag bag = new Bag();
		bag.bank(Collections.emptyMap());
		Coins c = count(t, bag);
		// 5 buckets at 2 and one more for the rise, the ship, 10 feathers at 2 and one more. The rope is bought at the next bank.
		assertEquals(11 + 30 + 21, c.need(Coins.COINS));
		assertEquals(70, c.sums.get(Coins.COINS).about());
		assertEquals("Ship to Karamja, 10 Feather, 5 Bucket", c.sums.get(Coins.COINS).what());
		assertTrue(c.unpriced.isEmpty());
		// The plugin's own figure for a shop it does not know, and never more than half again.
		assertEquals(10, Coins.cost(10, 1, Coins.RISE));
		assertEquals(11, Coins.cost(2, 5, 24));
		assertEquals(7500, Coins.cost(100, 50, Coins.RISE));
		assertEquals(1000, Coins.cost(10, 100, 0));
		assertEquals(0, Coins.up(0));
		assertEquals(5, Coins.up(5));
		assertEquals(50, Coins.up(47));
		assertEquals(1200, Coins.up(1137));
		assertEquals(24000, Coins.up(23400));
		assertEquals(150000, Coins.up(150000));
	}

	/** Enough with you: nothing, or a quiet word at a bank. Too few: how many more. Not enough with the bank: how many are missing. */
	@Test
	public void saysHowManyToTakeOrThatTheyAreMissing()
	{
		Tracker t = usual();
		Bag bag = new Bag();
		bag.bank(items(COINS, 1000));
		assertEquals("Take about 70 coins: Ship to Karamja, 10 Feather, 5 Bucket.", say(t, bag));
		assertFalse(count(t, bag).say(bag, true).quiet);
		bag.carried(items(COINS, 20));
		assertEquals("Take about 50 more coins: Ship to Karamja, 10 Feather, 5 Bucket.", say(t, bag));
		bag.carried(items(COINS, 70));
		assertNull("enough: no warning", say(t, bag));
		Coins.Say ready = count(t, bag).say(bag, true);
		assertTrue(ready.quiet);
		assertEquals("Coins ready: about 70 for Ship to Karamja, 10 Feather, 5 Bucket.", ready.text);
		// With the bank it is still not enough: never said as if the coins were there.
		bag.carried(items(COINS, 20));
		bag.bank(items(COINS, 30));
		assertEquals("About 20 coins short: about 70 needed for Ship to Karamja, 10 Feather, 5 Bucket.", say(t, bag));
		bag.bank(Collections.emptyMap());
		bag.carried(Collections.emptyMap());
		assertEquals("About 70 coins short: about 70 needed for Ship to Karamja, 10 Feather, 5 Bucket.", say(t, bag));
	}

	@Test
	public void aBankThatWasNeverOpenedIsNotKnown()
	{
		Tracker t = usual();
		Bag bag = new Bag();
		assertFalse(bag.bankSeen());
		assertEquals("Take about 70 coins: Ship to Karamja, 10 Feather, 5 Bucket. What your bank holds is not known: open it once.", say(t, bag));
		bag.carried(items(COINS, 500));
		assertNull("with enough in hand the bank does not matter", say(t, bag));
	}

	/** What the player owns of the items is not bought, in the bank or with them; and a pack counts for what is in it. */
	@Test
	public void whatThePlayerHasIsTakenOff()
	{
		Tracker t = usual();
		Bag bag = new Bag();
		bag.bank(items(BUCKET, 5, COINS, 1000));
		bag.carried(items(FEATHER, 4));
		Coins c = count(t, bag);
		// 6 feathers at 2 and one for the rise, and the ship.
		assertEquals(13 + 30, c.need(Coins.COINS));
		assertEquals("Ship to Karamja, 6 Feather", c.sums.get(Coins.COINS).what());
		bag.carried(items(net.runelite.api.gameval.ItemID.PACK_FEATHER, 1));
		assertEquals("a pack of feathers holds a hundred", 30, count(t, bag).need(Coins.COINS));
		// More than the first purchase wants goes towards the next purchase of the same thing.
		Tracker twice = route(
			stop(1, "Lumbridge", true, "", buy("Feather", 10, 2, ""), 1),
			stop(2, "Port Sarim", false, "", "{\"item\":\"Feather\",\"quantity\":5,\"stock\":5,\"how\":\"shop\",\"price\":2}", 2));
		bag.carried(items(FEATHER, 12));
		Coins.Sum sum = count(twice, bag).sums.get(Coins.COINS);
		assertEquals("3 Feather", sum.what());
		assertEquals(7, sum.need);
	}

	/** A fare is over once the journey is; a purchase once its line is ticked; and a few lines are always looked at, also past the next bank. */
	@Test
	public void followsTheLineInTheBox()
	{
		Tracker t = usual();
		Bag bag = new Bag();
		bag.bank(Collections.emptyMap());
		for (int i = 0; i < 4; i++)
		{
			t.done();
		}
		assertEquals("the feathers", Line.Kind.PICKUP, t.current().kind);
		Coins c = count(t, bag);
		assertEquals("the ship is paid, the buckets are bought; the rope is a few lines ahead", "10 Feather, Rope", c.sums.get(Coins.COINS).what());
		assertEquals(21 + 18, c.need(Coins.COINS));
		t.done();
		assertEquals("Rope", count(t, bag).sums.get(Coins.COINS).what());
		// At the end of the route there is nothing left to pay.
		for (int i = 0; i < 4; i++)
		{
			t.done();
		}
		assertNull(t.current());
		assertSame(Coins.NOTHING, count(t, bag));
		assertNull(Coins.NOTHING.say(bag, true));
		assertSame(Coins.NOTHING, Coins.of(null, bag, null));
	}

	/** What a quest takes counts while a step of that quest at the stop is open; coins that stand for an item only without the item. */
	@Test
	public void countsWhatAQuestTakes()
	{
		Tracker t = route(
			stop(1, "Lumbridge", true, "{\"what\":\"Rune Mysteries\",\"coins\":200,\"kind\":\"quest\"},{\"what\":\"Rope\",\"coins\":150000,\"kind\":\"quest\",\"quest\":\"Rune Mysteries\",\"item\":\"Rope\"},"
				+ "{\"what\":\"Plank\",\"coins\":100,\"kind\":\"make\"},{\"what\":\"Nothing\",\"coins\":0,\"kind\":\"fee\"}", "", 1),
			stop(2, "Draynor", true, "", "", 2));
		Bag bag = new Bag();
		bag.bank(Collections.emptyMap());
		Coins c = count(t, bag);
		assertEquals(150300, c.need(Coins.COINS));
		assertEquals("Rope, Rune Mysteries, Plank", c.sums.get(Coins.COINS).what());
		assertEquals("About 160,000 coins short: about 160,000 needed for Rope, Rune Mysteries, Plank.", c.say(bag, false).text);
		bag.bank(items(ROPE, 1));
		assertEquals("the thing itself is there: its price is not asked for", 300, count(t, bag).need(Coins.COINS));
		// Past the step of the quest, with the journey to the next stop in the box.
		t.done();
		t.done();
		assertEquals(2, t.position());
		assertSame(Coins.NOTHING, count(t, bag));
	}

	/** What Quest Helper buys inside a quest is not shown as a purchase of ours, but the coins for it are needed all the same. */
	@Test
	public void countsWhatIsBoughtInsideAQuest()
	{
		Tracker t = usual();
		t.route.lines.get(1).inQuest = true;
		t.guided(true);
		assertTrue(t.inQuest(1));
		Bag bag = new Bag();
		assertTrue("not in the shop's list", ShopList.wants(t, have(bag), null, "Lumbridge General Store", Packs.ALL).isEmpty());
		assertEquals(62, count(t, bag).need(Coins.COINS));
	}

	private static ShopList.Have have(Bag bag)
	{
		return new ShopList.Have()
		{
			@Override
			public int owned(int[] ids)
			{
				return bag.owned(ids);
			}

			@Override
			public int withYou(int[] ids)
			{
				return bag.carried(ids);
			}
		};
	}

	/** A shop that takes something else is counted in that, and said by its name. A purchase without a price is named, not guessed. */
	@Test
	public void otherMoneyAndUnknownPrices()
	{
		Tracker t = route(
			stop(1, "Mor Ul Rek", true, "", buy("Feather", 100, 3, "\"coin\":\"Tokkul\"") + "," + buy("Rope", 2, 0, "") + "," + buy("Bucket", 1, 7, "\"coin\":\"Shells\""), 1),
			stop(2, "Draynor", true, "", "", 2));
		Bag bag = new Bag();
		bag.bank(items(TOKKUL, 5000));
		Coins c = count(t, bag);
		assertEquals(0, c.need(Coins.COINS));
		assertEquals(450, c.need("Tokkul"));
		assertEquals(Collections.singletonList("Rope"), c.unpriced);
		assertEquals("Take about 450 Tokkul: 100 Feather. Take about 10 Shells: Bucket. Coins also for 2 Rope: the price is not known.".replace("2 Rope", "Rope"), c.say(bag, false).text);
		List<Take> takes = c.takes();
		assertEquals("only what the plugin can find in a bank", 1, takes.size());
		assertEquals("Tokkul", takes.get(0).name);
		assertArrayEquals(new int[]{TOKKUL}, takes.get(0).ids);
		assertEquals(450, takes.get(0).amount);
		assertTrue(takes.get(0).about);
		bag.carried(items(TOKKUL, 450, COINS, 3));
		assertEquals("Take about 10 Shells: Bucket.", c.say(bag, false).text);
	}

	/** A route of the older kind says no prices, no payments and no banks: it is read as before, and only names what is to buy. */
	@Test
	public void anOlderRoute()
	{
		Tracker t = new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3210,3222,0],"
			+ "\"pickups\":[{\"item\":\"Feather\",\"quantity\":10,\"how\":\"shop\",\"from\":\"A shop\"},{\"item\":\"Rope\",\"how\":\"spawn\"}],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-3\"}]}]}"), GUIDE));
		Bag bag = new Bag();
		Coins c = count(t, bag);
		assertTrue(c.sums.isEmpty());
		assertEquals(Collections.singletonList("Feather"), c.unpriced);
		assertEquals("Coins also for Feather: the price is not known.", c.say(bag, false).text);
		assertTrue(c.takes().isEmpty());
		bag.carried(items(COINS, 25));
		assertNull("with coins in hand that is not worth a line", c.say(bag, false));
		bag.carried(items(FEATHER, 10));
		assertSame(Coins.NOTHING, count(t, bag));
	}

	/** The coins for the bank's marks: one row, a round figure. */
	@Test
	public void theRowForTheBank()
	{
		List<Take> takes = count(usual(), new Bag()).takes();
		assertEquals(1, takes.size());
		assertEquals("Coins", takes.get(0).name);
		assertArrayEquals(new int[]{COINS}, takes.get(0).ids);
		assertEquals(70, takes.get(0).amount);
		assertTrue(takes.get(0).about);
		assertFalse(takes.get(0).net);
	}
}
