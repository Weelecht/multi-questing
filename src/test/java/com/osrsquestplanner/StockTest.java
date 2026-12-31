package com.osrsquestplanner;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Test;
import static com.osrsquestplanner.TestData.GSON;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * For every thing the player has: when the route needs it, what can go into the bank, and whether the pack has the places for what
 * the coming steps hand out. A made-up account on a made-up route with made-up quests, so that every case is in sight.
 */
public class StockTest
{
	static final int ROPE = 954;
	static final int FEATHER = 314;
	static final int KEY = 9001;
	static final int HAMMER = 2347;
	static final int KNIFE = 946;
	static final int PLANK = 960;
	static final int ORE = 9002;
	static final int CHISEL = 1755;
	static final int AMULET = 552;
	static final int BOOTS = 88;
	static final int BUCKET = 1925;
	static final int LOGS = 1511;
	static final int LAW = 563;
	static final int FIRE = 554;
	static final int STAFF = 772;

	/**
	 * Zero: a chisel. Alpha: 1 a rope (handed in), 10 feathers (used up), an amulet, a plank; 2 hands out a key; 3 the key (handed in), a hammer.
	 * Beta: 1 20 feathers (used up), a hammer, and hands out 5 ore; 2 three planks (used up). Gamma: 1 a hammer, boots, and its guide asks for 4 free places.
	 */
	static final String GUIDE = "{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"stamp\":\"test\","
		+ "\"items\":{\"Logs\":[1511],\"Plank\":[960],\"Hammer\":[2347],\"Feather\":[314],\"Rope\":[954],\"Law rune\":[563],\"Chisel\":[1755],\"Knife\":[946]},\"quests\":["
		+ "{\"name\":\"Zero\",\"steps\":[{\"n\":1,\"text\":\"Carve.\",\"items\":[{\"name\":\"Chisel\",\"quantity\":1,\"ids\":[1755]}]}]},"
		+ "{\"name\":\"Alpha\",\"steps\":[{\"n\":1,\"text\":\"Start.\",\"items\":[{\"name\":\"Rope\",\"quantity\":1,\"ids\":[954]},{\"name\":\"Feather\",\"quantity\":10,\"ids\":[314]},"
		+ "{\"name\":\"Amulet\",\"quantity\":1,\"ids\":[552]},{\"name\":\"Plank\",\"quantity\":1,\"ids\":[960]}]},"
		+ "{\"n\":2,\"text\":\"Get the key.\",\"items\":[{\"name\":\"Key\",\"quantity\":1,\"ids\":[9001],\"here\":true}]},"
		+ "{\"n\":3,\"text\":\"Open the door.\",\"items\":[{\"name\":\"Key\",\"quantity\":1,\"ids\":[9001]},{\"name\":\"Hammer\",\"quantity\":1,\"ids\":[2347]}]}]},"
		+ "{\"name\":\"Beta\",\"steps\":[{\"n\":1,\"text\":\"Fletch.\",\"items\":[{\"name\":\"Feather\",\"quantity\":20,\"ids\":[314]},{\"name\":\"Hammer\",\"quantity\":1,\"ids\":[2347]}]},"
		+ "{\"n\":2,\"text\":\"Build.\",\"items\":[{\"name\":\"Plank\",\"quantity\":3,\"ids\":[960]}]}]},"
		+ "{\"name\":\"Gamma\",\"steps\":[{\"n\":1,\"text\":\"Finish.\",\"items\":[{\"name\":\"Hammer\",\"quantity\":1,\"ids\":[2347]},{\"name\":\"Boots\",\"quantity\":1,\"ids\":[88]}]}]}]}";

	static final String TABLE = "{\"format\":\"osrs-quest-planner-room\",\"version\":1,\"tools\":[{\"item\":\"Hammer\",\"kind\":\"hammer\",\"ids\":[2347]},{\"item\":\"Knife\",\"kind\":\"knife\",\"ids\":[946]}],\"quests\":{"
		+ "\"Alpha\":{\"steps\":{\"1\":[[-1,\"Rope\",[954],0,0],[-1,\"Feather\",[314],0,1]],\"2\":[[1,\"Key\",[9001],0,0]],\"3\":[[-1,\"Key\",[9001],0,0]]}},"
		+ "\"Beta\":{\"steps\":{\"1\":[[-1,\"Feather\",[314],0,1],[5,\"Ore\",[9002],1,0]],\"2\":[[-3,\"Plank\",[960],0,0]]}},"
		+ "\"Gamma\":{\"asks\":[[1,1,4,0]],\"steps\":{}}}}";

	private static final String HEAD = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":[";

	/**
	 * Stop 1 a town with its bank on the way in (Zero 1, Alpha 1 and 2), 2 a cave (Alpha 3), 3 a city with its bank on the way in (Beta 1),
	 * 4 a hill with five logs to pick up (Beta 2), 5 far away by teleport (Gamma 1). Lines: 0 bank, 1 Zero, 2 and 3 Alpha, 4 Alpha 3,
	 * 5 bank, 6 Beta 1, 7 the logs, 8 Beta 2, 9 the journey, 10 Gamma.
	 */
	static String route(String last)
	{
		return HEAD
			+ "{\"n\":1,\"place\":\"Town\",\"at\":[3093,3243,0],\"bank\":true,\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\",\"take\":[{\"item\":\"Rope\",\"quantity\":1,\"stop\":1,\"quest\":\"Alpha\"}]}],"
			+ "\"visits\":[{\"quest\":\"Zero\",\"steps\":\"1\"},{\"quest\":\"Alpha\",\"steps\":\"1-2\"}]},"
			+ "{\"n\":2,\"place\":\"Cave\",\"at\":[2952,3452,0],\"visits\":[{\"quest\":\"Alpha\",\"steps\":\"3\"}]},"
			+ "{\"n\":3,\"place\":\"City\",\"at\":[3185,3441,0],\"bank\":true,\"banks\":[{\"name\":\"Varrock west bank\",\"at\":[3185,3437,0],\"when\":\"way\",\"take\":[{\"item\":\"Hammer\",\"quantity\":1,\"stop\":3,\"quest\":\"Beta\"}]}],"
			+ "\"visits\":[{\"quest\":\"Beta\",\"steps\":\"1\"}]},"
			+ "{\"n\":4,\"place\":\"Hill\",\"at\":[3190,3273,0],\"pickups\":[{\"item\":\"Logs\",\"quantity\":5,\"how\":\"spawn\",\"from\":\"Trees\",\"at\":[3190,3270,0]}],\"visits\":[{\"quest\":\"Beta\",\"steps\":\"2\"}]},"
			+ "{\"n\":5,\"place\":\"Far\",\"at\":[3212,3424,0],\"travel\":\"Varrock Teleport\"," + last + "\"visits\":[{\"quest\":\"Gamma\",\"steps\":\"1\"}]}]}";
	}

	static Route made(String last)
	{
		return Route.of(RouteFile.parse(GSON, route(last)), Guide.read(GSON, new StringReader(GUIDE)));
	}

	static final RoomTable ROOM = RoomTable.read(GSON, new StringReader(TABLE));
	static final Teleports TELEPORTS = new Teleports(GSON);

	static Map<Integer, Integer> map(int... pairs)
	{
		Map<Integer, Integer> m = new LinkedHashMap<>();
		for (int i = 0; i + 1 < pairs.length; i += 2)
		{
			m.merge(pairs[i], pairs[i + 1], Integer::sum);
		}
		return m;
	}

	/** What does not stack takes a place each. */
	static int places(Map<Integer, Integer> pack)
	{
		int n = 0;
		for (Map.Entry<Integer, Integer> e : pack.entrySet())
		{
			n += stacks(e.getKey()) ? 1 : e.getValue();
		}
		return n;
	}

	static boolean stacks(int id)
	{
		return id == FEATHER || id == LAW || id == FIRE;
	}

	static Stock.Held held(Map<Integer, Integer> pack, Map<Integer, Integer> worn, Map<Integer, Integer> bank)
	{
		Stock.Held h = new Stock.Held(pack, new HashMap<>(), worn, bank, Room.PLACES - places(pack));
		h.stacks = StockTest::stacks;
		return h;
	}

	/** The route with the lines before the line at ticked, and the player at it. */
	static Tracker at(Route r, int at)
	{
		Tracker t = new Tracker(r);
		for (int i = 0; i < at; i++)
		{
			t.toggle(i);
		}
		t.jump(at);
		assertEquals(at, t.position());
		return t;
	}

	static Stock stock(Tracker t, Stock.Held h, boolean atBank, boolean own)
	{
		Stock.Index x = Stock.Index.of(t.route, ROOM, TELEPORTS);
		return Stock.of(t, h, Needs.of(t, h.have(), t.position(), null), Collections.emptyList(), x, null, atBank, own, null);
	}

	static Stock.Row row(Stock s, int id)
	{
		return s.rows.stream().filter(r -> r.members.contains(id)).findFirst().orElse(null);
	}

	private static List<String> names(List<Stock.Row> rows)
	{
		return rows.stream().map(r -> r.name).collect(Collectors.toList());
	}

	/** At the bank of stop 1 with Zero done: something of every kind. */
	private static Stock first(boolean own)
	{
		Tracker t = new Tracker(made(""));
		t.toggle(1);
		t.jump(0);
		Stock.Held h = held(map(ROPE, 1, FEATHER, 40, HAMMER, 1, PLANK, 4, BUCKET, 1, CHISEL, 1), map(AMULET, 1, BOOTS, 1), new HashMap<>());
		return stock(t, h, true, own);
	}

	@Test
	public void everyThingGetsOneAnswer()
	{
		Stock s = first(false);
		Stock.Row rope = row(s, ROPE);
		assertEquals("used at this stop", Stock.Kind.NOW, rope.kind);
		assertEquals("Now (Alpha, used up)", rope.when());
		assertEquals("with you", rope.state());
		assertEquals(0, rope.put);

		Stock.Row hammer = row(s, HAMMER);
		assertEquals("at the next stop, before the next bank", Stock.Kind.SOON, hammer.kind);
		assertEquals("lines 2, 3 and 4 are open before it", "Next: in 3 steps (stop 2, Alpha)", hammer.when());
		assertEquals("hammer", hammer.tool);
		assertEquals("Alpha, Beta and Gamma still use it", 3, hammer.quests);
		assertEquals(0, hammer.put);

		Stock.Row boots = row(s, BOOTS);
		assertEquals("first used after the bank of stop 3", Stock.Kind.LATER, boots.kind);
		assertEquals("Can be banked: next needed in 9 steps (stop 5, Gamma)", boots.when());
		assertEquals("wearing", boots.state());
		assertFalse("what is worn takes no place: no frame for it while it is needed again", boots.puts());

		Stock.Row chisel = row(s, CHISEL);
		assertEquals("its only use lies behind the player", Stock.Kind.DONE, chisel.kind);
		assertEquals("Done with: not needed again", chisel.when());
		assertEquals(1, chisel.put);

		Stock.Row bucket = row(s, BUCKET);
		assertEquals("the route never names it: the player's own", Stock.Kind.OWN, bucket.kind);
		assertEquals("Not in the route", bucket.when());
		assertFalse("never called useless, never framed", bucket.puts());

		assertEquals(Stock.Kind.NOW, row(s, AMULET).kind);
		assertEquals("wearing", row(s, AMULET).state());
		assertEquals("the bank of stop 3 comes next", 3, s.bankStop);
		assertEquals("ordered by when they are needed", Stock.Kind.NOW, s.rows.get(0).kind);
		assertEquals(Stock.Kind.OWN, s.rows.get(s.rows.size() - 1).kind);
	}

	@Test
	public void amountsAreCountedAndOnlyThePartThatIsNotNeededGoes()
	{
		Stock s = first(false);
		Stock.Row feather = row(s, FEATHER);
		assertEquals(Stock.Kind.NOW, feather.kind);
		assertEquals("10 for Alpha before the next bank", 10, feather.need);
		assertEquals("10 of 40 needed", feather.state());
		assertEquals("a stack frees no place by going in part: only what the route never uses goes, 40 less 10 for Alpha and 20 for Beta", 10, feather.put);
		assertEquals("10 Feather (keep 30)", feather.putLabel());
		assertEquals(0, feather.frees);

		Stock.Row plank = row(s, PLANK);
		assertEquals("one for Alpha at this stop; the three for Beta come after the bank of stop 3", 1, plank.need);
		assertEquals("each takes a place: three go now", 3, plank.put);
		assertEquals("3 Plank (keep 1)", plank.putLabel());
		assertEquals(3, plank.frees);
		assertEquals("1 of 4 needed", plank.state());
	}

	/** Cold War asks for all three mission reports at the end: they stay with the player, whatever banks and quests come between. */
	@Test
	public void aKeyItemOfAQuestStays()
	{
		StringBuilder far = new StringBuilder(HEAD + "{\"n\":1,\"place\":\"Zoo\",\"at\":[2597,3266,0],\"visits\":[{\"quest\":\"Cold War\",\"steps\":\"15-26\"}]}");
		for (int n = 2; n < 40; n++)
		{
			far.append(",{\"n\":").append(n).append(",\"place\":\"Town ").append(n).append("\",\"at\":[3093,3243,0],\"bank\":true,\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\",\"take\":[],\"put\":[{\"item\":\"Mission report (Ardougne)\",\"quantity\":1,\"stop\":40},{\"item\":\"Feather\",\"quantity\":5,\"stop\":40}]}],\"visits\":[{\"quest\":\"Cook's Assistant\",\"steps\":\"1\"}]}");
		}
		far.append(",{\"n\":40,\"place\":\"Iceberg\",\"at\":[2665,3988,1],\"visits\":[{\"quest\":\"Cold War\",\"steps\":\"27-70\"}]}]}");
		Route r = Route.of(RouteFile.parse(GSON, far.toString()), TestData.GUIDE);
		// An older plan says to put the report away: that is left out, and the rest of its list stays.
		List<Line> banks = r.lines.stream().filter(l -> l.kind == Line.Kind.BANK).collect(Collectors.toList());
		assertEquals(38, banks.size());
		banks.forEach(l -> assertEquals("Feather", l.bank.put.stream().map(p -> p.item).collect(Collectors.joining(", "))));
		assertTrue(banks.get(0).text, banks.get(0).text.contains("put away 1"));
		Tracker t = new Tracker(r);
		while (t.current().step == null || t.current().step.n != 26)
		{
			t.done();
		}
		Stock.Held h = held(map(10597, 1, 10598, 1, FEATHER, 5), map(), map());
		Stock.Index x = Stock.Index.of(r, RoomTable.load(GSON), TELEPORTS);
		for (boolean later : new boolean[]{false, true})
		{
			Stock s = Stock.of(t, h, Needs.of(t, h.have(), t.position(), null), Collections.emptyList(), x, null, true, false, null);
			for (int report : new int[]{10597, 10598})
			{
				assertEquals(later + " " + row(s, report).when(), Stock.Kind.KEEP, row(s, report).kind);
				assertEquals(0, row(s, report).put);
			}
			// The same in the middle of another quest.
			t.done();
			t.done();
		}
		while (t.current().step == null || t.current().step.n < 45)
		{
			t.done();
		}
		assertEquals("handed over: gone from the list of what to keep", Stock.Kind.DONE, row(Stock.of(t, h, Needs.of(t, h.have(), t.position(), null), Collections.emptyList(), x, null, true, false, null), 10597).kind);
	}

	@Test
	public void usedTwiceWithABankBetween()
	{
		Route r = made("");
		// At the second bank, with what is left: the plank that Alpha did not use up, the hammer, the feathers.
		Tracker t = at(r, 5);
		Stock s = stock(t, held(map(FEATHER, 30, HAMMER, 1, PLANK, 1), map(), map(PLANK, 3)), true, false);
		Stock.Row plank = row(s, PLANK);
		assertEquals("needed again now, at the next stop", Stock.Kind.SOON, plank.kind);
		assertEquals(3, plank.need);
		assertEquals("1 of 3 with you", plank.state());
		assertEquals(0, plank.put);
		assertEquals("Next: in 3 steps (stop 4, Beta, used up)", plank.when());
		Stock.Row hammer = row(s, HAMMER);
		assertEquals(Stock.Kind.NOW, hammer.kind);
		assertEquals("20 are used up here, and nothing after it uses the rest", 10, row(s, FEATHER).put);
		// Between the two: at the cave the plank is not needed before the bank of stop 3.
		Stock cave = stock(at(r, 4), held(map(HAMMER, 1, PLANK, 1, KEY, 1), map(), map()), false, false);
		assertEquals(Stock.Kind.LATER, row(cave, PLANK).kind);
		assertEquals(Stock.Kind.NOW, row(cave, KEY).kind);
		assertEquals("Now (Alpha, used up)", row(cave, KEY).when());
	}

	@Test
	public void wornGearNeededSoonAndNot()
	{
		Stock s = first(false);
		assertEquals("Worn for the route: Amulet. Worn, not needed before the next bank: Boots.", ItemsTab.gear(s));
		// Worn and done with: that may go.
		Tracker t = new Tracker(made(""));
		t.toggle(1);
		t.jump(0);
		Stock done = stock(t, held(map(), map(CHISEL, 1), map()), true, false);
		assertTrue(row(done, CHISEL).putWorn);
		assertEquals("Chisel (worn)", row(done, CHISEL).putLabel());
		assertEquals("what is worn frees no place", 0, row(done, CHISEL).frees);
	}

	@Test
	public void whatTheRouteDoesNotKnowIsLeftAloneUnlessAskedFor()
	{
		Stock s = first(false);
		assertFalse(s.puts().contains(row(s, BUCKET)));
		assertEquals(java.util.Arrays.asList("Plank", "Chisel", "Feather"), names(s.puts()));
		Stock asked = first(true);
		Stock.Row bucket = row(asked, BUCKET);
		assertTrue("paler, and only with the setting", bucket.pale && bucket.put == 1);
		assertFalse("never in the list of what to put away", asked.puts().contains(bucket));
		assertEquals("and never counted as room", s.room.out, asked.room.out);
	}

	@Test
	public void teleportRunesAndTheStaffStay()
	{
		Tracker t = new Tracker(made("\"staff\":{\"at\":5,\"why\":\"ring\",\"code\":\"AIQ\"},"));
		Stock s = stock(t, held(map(LAW, 5, FIRE, 30, STAFF, 1, HAMMER, 1), map(), map()), true, false);
		Stock.Row law = row(s, LAW);
		assertEquals("the teleport to stop 5 lies behind the next bank, and still the runes stay", Stock.Kind.KEEP, law.kind);
		assertTrue(law.when(), law.when().startsWith("Keep: next in 9 steps (stop 5, Varrock Teleport"));
		assertFalse(law.puts());
		assertEquals("a rune of teleports that the route does not name: the plugin may still ride with it", Stock.Kind.KEEP, row(s, FIRE).kind);
		assertFalse(row(s, FIRE).puts());
		Stock.Row staff = row(s, STAFF);
		assertEquals(Stock.Kind.KEEP, staff.kind);
		assertEquals("a fairy ring", staff.next.what);
		assertFalse(staff.puts());
		assertTrue("nothing of it is in the list of what goes", s.puts().isEmpty());
	}

	@Test
	public void aToolThatSeveralQuestsUseStays()
	{
		// At the hill, after Beta 1: the hammer is next used by Gamma only, the knife by nobody.
		Stock s = stock(at(made(""), 7), held(map(HAMMER, 1, KNIFE, 1, PLANK, 3), map(), map()), false, false);
		assertEquals("no bank in sight: everything to the end counts as before the next bank", Stock.Kind.SOON, row(s, HAMMER).kind);
		assertEquals(Stock.Kind.KEEP, row(s, KNIFE).kind);
		assertEquals("Keep: a tool, no use named ahead", row(s, KNIFE).when());
		// At the first bank the hammer is needed before the next one; in the bank it would be a thing to take out.
		Stock first = stock(new Tracker(made("")), held(map(), map(), map(HAMMER, 1)), true, false);
		assertEquals(Stock.Where.BANK, row(first, HAMMER).where);
		assertEquals("in bank", row(first, HAMMER).state());
	}

	@Test
	public void aQuestThatHandsSomethingOutKeepsItUntilItIsKnownToBeGone()
	{
		// The key is handed out at Alpha 2 and handed in at Alpha 3: after that it is done with.
		Route r = made("");
		Stock held = stock(at(r, 4), held(map(KEY, 1), map(), map()), false, false);
		assertEquals(Stock.Kind.NOW, row(held, KEY).kind);
		Stock after = stock(at(r, 6), held(map(KEY, 1), map(), map()), false, false);
		assertEquals(Stock.Kind.DONE, row(after, KEY).kind);
		// The ore of Beta 1: nobody says what happens to it, so it stays while Beta has steps left.
		Stock ore = stock(at(r, 7), held(map(ORE, 5), map(), map()), false, false);
		assertEquals("Beta 2 is at this stop", Stock.Kind.NOW, row(ore, ORE).kind);
		assertEquals("all of it stays", 0, row(ore, ORE).put);
		Stock over = stock(at(r, 9), held(map(ORE, 5), map(), map()), false, false);
		assertEquals(Stock.Kind.DONE, row(over, ORE).kind);
	}

	/** The made-up guide with two changes: Alpha 1 makes a suit that no list names again. */
	private static Route suit()
	{
		String guide = GUIDE.replace("{\"name\":\"Plank\",\"quantity\":1,\"ids\":[960]}]},", "{\"name\":\"Plank\",\"quantity\":1,\"ids\":[960]}],\"makes\":[{\"name\":\"Suit\",\"ids\":[9003],\"quantity\":1,\"from\":[]}]},");
		assertTrue(!guide.equals(GUIDE));
		return Route.of(RouteFile.parse(GSON, route("")), Guide.read(GSON, new StringReader(guide)));
	}

	@Test
	public void whatAQuestMadeStaysWhileTheQuestGoesOn()
	{
		// Made at Alpha 1, and Alpha 3 is still to come: it may want the suit without saying so.
		Stock open = stock(at(suit(), 3), held(map(9003, 1), map(), map()), true, true);
		assertEquals(0, row(open, 9003).put);
		assertEquals("Alpha is done", Stock.Kind.DONE, row(stock(at(suit(), 5), held(map(9003, 1), map(), map()), true, false), 9003).kind);
	}

	@Test
	public void whatIsWornStaysOnWhileItsQuestGoesOn()
	{
		// The amulet is named at Alpha 1 only.
		Stock open = stock(at(made(""), 3), held(map(), map(AMULET, 1), map()), true, false);
		assertEquals(false, row(open, AMULET).putWorn);
		Stock over = stock(at(made(""), 5), held(map(), map(AMULET, 1), map()), true, false);
		assertEquals(true, row(over, AMULET).putWorn);
	}

	@Test
	public void aFullPackBeforeAPickupIsSaidInTime()
	{
		// After the bank of stop 3, on the way: Beta hands out 5 ore, 5 logs lie on the hill, and Gamma's guide asks for 4 free places.
		Route r = made("");
		Map<Integer, Integer> pack = map(HAMMER, 1, FEATHER, 20, PLANK, 3, BUCKET, 21);
		Stock s = stock(at(r, 6), held(pack, map(), map()), false, false);
		assertEquals(2, s.room.free);
		assertEquals("5 ore, then 5 logs make 10; the three planks are used up, and then Gamma asks for 4 more", 11, s.room.peak);
		assertTrue("the ore is counted without an amount in the guide", s.room.least);
		assertEquals("Room for 2 more, at least 11 still to pick up.", s.room.tight());
		List<Needs.Say> box = ItemLines.box(s, false);
		assertEquals(1, box.size());
		assertEquals(Needs.Tone.LATE, box.get(0).tone);
		assertEquals("Room for 2 more, at least 11 still to pick up.", box.get(0).text);
		// With room nothing is said at all.
		Stock roomy = stock(at(r, 6), held(map(HAMMER, 1, FEATHER, 20, PLANK, 3), map(), map()), false, false);
		assertNull(roomy.room.tight());
		assertTrue(ItemLines.box(roomy, false).isEmpty());
		// Once the ore is in the pack it is not counted a second time.
		Stock got = stock(at(r, 7), held(map(HAMMER, 1, PLANK, 3, ORE, 5), map(), map()), false, false);
		assertEquals("the 5 logs; then the three planks go and Gamma asks for 4", 6, got.room.peak);
	}

	@Test
	public void atTheBankItSaysHowManyPlacesToKeepFree()
	{
		Route r = made("");
		Stock s = stock(at(r, 5), held(map(HAMMER, 1, FEATHER, 20, PLANK, 3, CHISEL, 1, BUCKET, 11), map(), map()), true, false);
		assertEquals(11, s.room.free);
		assertEquals("Keep at least 11 places free for the coming steps", s.room.keep());
		assertEquals("the chisel is done with", 1, s.room.out);
		assertEquals(12, s.room.after());
		assertNull(s.room.split());
		List<Needs.Say> box = ItemLines.box(s, false);
		assertEquals("there is room enough: nothing about that", "Put away 1: Chisel.", box.get(0).text);
		assertEquals(java.util.Arrays.asList("Put away 1:", "Chisel", "Free places after this: 12", "Keep at least 11 places free for the coming steps"), PutNote.lines(s));
		// Too few now, enough once the frames are obeyed.
		Stock tight = stock(at(r, 5), held(map(HAMMER, 1, FEATHER, 20, PLANK, 3, CHISEL, 1, BUCKET, 12), map(), map()), true, false);
		assertEquals("Keep at least 11 places free for the coming steps: enough once the orange items are in the bank.", ItemLines.box(tight, false).get(0).text);
		assertEquals(Needs.Tone.TAKE, ItemLines.box(tight, false).get(0).tone);
	}

	@Test
	public void aToolGoesOnlyWhenThePlacesAreNeededAndThenLast()
	{
		Route r = made("");
		// 10 free, 11 needed: the knife, which nothing ahead names, goes for room. The hammer is needed here and stays.
		Stock s = stock(at(r, 5), held(map(HAMMER, 1, KNIFE, 1, FEATHER, 20, PLANK, 3, BUCKET, 12), map(), map()), true, false);
		Stock.Row knife = row(s, KNIFE);
		assertTrue(knife.forRoom);
		assertEquals(1, knife.put);
		assertEquals("Knife (for room)", knife.putLabel());
		assertEquals(0, row(s, HAMMER).put);
		assertNull("and then it fits", s.room.split());
		// With room enough the knife is left alone.
		Stock roomy = stock(at(r, 5), held(map(HAMMER, 1, KNIFE, 1, FEATHER, 20, PLANK, 3), map(), map()), true, false);
		assertFalse(row(roomy, KNIFE).puts());
	}

	@Test
	public void aStretchThatDoesNotFitIsSaidAtTheBankWithWhereToComeBack()
	{
		Route r = made("");
		// 7 free with only what is needed and the player's own things: the 5 ore fit, the 5 logs at stop 4 do not.
		Stock s = stock(at(r, 5), held(map(HAMMER, 1, FEATHER, 20, PLANK, 3, BUCKET, 16), map(), map()), true, false);
		assertEquals(7, s.room.free);
		assertEquals(4, s.room.shortBy);
		assertEquals("the hill, where the logs lie", 4, s.room.splitStop);
		assertEquals("Does not fit in one go: 4 places short. Come back to a bank before stop 4 (Logs). Can stay in the bank until then: Plank.", s.room.split());
		assertEquals(Needs.Tone.LATE, ItemLines.box(s, false).get(0).tone);
		assertTrue(PutNote.lines(s).stream().anyMatch(l -> l.startsWith("!Does not fit in one go")));
	}

	@Test
	public void thePlansOwnListOfWhatToPutAwayIsObeyed()
	{
		String stops = HEAD + "{\"n\":1,\"place\":\"Town\",\"at\":[3093,3243,0],\"bank\":true,\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\","
			+ "\"take\":[{\"item\":\"Rope\",\"quantity\":1,\"stop\":1,\"quest\":\"Alpha\"},{\"item\":\"Food\",\"quantity\":20,\"food\":true,\"loose\":true}],\"put\":[{\"item\":\"Knife\",\"quantity\":1}]}],"
			+ "\"visits\":[{\"quest\":\"Alpha\",\"steps\":\"1-2\"}]},"
			+ "{\"n\":2,\"place\":\"City\",\"at\":[3185,3441,0],\"visits\":[{\"quest\":\"Beta\",\"steps\":\"1\"}]}]}";
		Tracker t = new Tracker(Route.of(RouteFile.parse(GSON, stops), Guide.read(GSON, new StringReader(GUIDE))));
		Stock s = stock(t, held(map(ROPE, 1, FEATHER, 30, HAMMER, 1, PLANK, 1, KNIFE, 1, BUCKET, 8), map(AMULET, 1), map()), true, false);
		assertEquals("a tool stays by rule, but the plan says to put this one away", 1, row(s, KNIFE).put);
		assertFalse(row(s, KNIFE).forRoom);
		assertTrue("the bank step names it itself: the box does not say it twice", ItemLines.box(s, true).stream().noneMatch(x -> x.text.startsWith("Put away")));
		// The plan asks for 20 pieces of food; with 5 ore to come only so many fit.
		assertEquals(20, s.room.food);
		assertEquals(15, s.room.free);
		assertEquals("the knife goes", 16, s.room.after());
		assertEquals("Food: 11 at most, not 20, to keep at least 5 places free.", s.room.foodWords());
	}

	/** Stop 1 with a bank on the way in (Alpha 1 and 2), stop 2 without one. pickup: something to get at stop 2 before its steps, or "". */
	private static Route two(String visit, String pickup)
	{
		String stops = HEAD + "{\"n\":1,\"place\":\"Town\",\"at\":[3093,3243,0],\"bank\":true,\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\",\"take\":[]}],"
			+ "\"visits\":[{\"quest\":\"Alpha\",\"steps\":\"1-2\"}]},"
			+ "{\"n\":2,\"place\":\"City\",\"at\":[3185,3441,0]," + pickup + "\"visits\":[" + visit + "]}]}";
		return Route.of(RouteFile.parse(GSON, stops), Guide.read(GSON, new StringReader(GUIDE)));
	}

	/** At the bank before Alpha and Beta, which use up feathers one after the other. */
	static Stock feathers(Stock.Held h)
	{
		return stock(new Tracker(two("{\"quest\":\"Beta\",\"steps\":\"1\"}", "")), h, true, false);
	}

	@Test
	public void whatIsUsedUpTwiceBeforeTheNextBankIsTakenOutInFull()
	{
		// Alpha uses up 10 feathers and Beta 20, with no bank between them. The list of the bank asks for the larger of the two.
		Tracker t = new Tracker(two("{\"quest\":\"Beta\",\"steps\":\"1\"}", ""));
		Stock.Held h = held(map(ROPE, 1, PLANK, 1, HAMMER, 1), map(AMULET, 1), map(FEATHER, 40));
		Needs needs = Needs.of(t, h.have(), 0, null);
		Needs.Row asked = needs.rows.stream().filter(r -> r.ids[0] == FEATHER).findFirst().get();
		assertEquals(20, asked.toTake());
		Stock s = stock(t, h, true, false);
		Stock.Row feather = row(s, FEATHER);
		assertEquals(30, feather.need);
		assertEquals("the ten that the list does not name", 10, feather.take);
		assertEquals("Take out as well: 10 Feather (stop 1).", ItemLines.box(s, false).get(0).text);
		assertEquals(Needs.Tone.TAKE, ItemLines.box(s, false).get(0).tone);
		assertEquals(java.util.Arrays.asList("Take out as well:", "10 Feather (stop 1)"), PutNote.lines(s).subList(0, 2));
		// With all thirty in the pack nothing is said.
		Stock.Held full = held(map(ROPE, 1, PLANK, 1, HAMMER, 1, FEATHER, 30), map(AMULET, 1), map(FEATHER, 10));
		assertTrue(stock(t, full, true, false).takes().isEmpty());
	}

	@Test
	public void whatTheRouteOnlyAddsToIsTakenOutOfTheBank()
	{
		// Beta 2 uses three planks. The route picks up one and counts on the two that the player owns: those lie in the bank.
		Route r = two("{\"quest\":\"Beta\",\"steps\":\"2\"}", "\"pickups\":[{\"item\":\"Plank\",\"quantity\":1,\"stock\":3,\"how\":\"spawn\",\"from\":\"Sawmill\",\"at\":[3185,3440,0]}],");
		Tracker t = at(r, 3);
		Stock.Held h = held(map(HAMMER, 1), map(), map(PLANK, 2));
		Needs needs = Needs.of(t, h.have(), t.position(), null);
		Needs.Row plank = needs.rows.stream().filter(x -> x.ids.length > 0 && x.ids[0] == PLANK).findFirst().orElse(null);
		assertNotNull("in the bank, and no pickup brings those two", plank);
		assertEquals(2, plank.toTake());
		// With none in the bank the route gets what it needs on the way, and nothing is asked for.
		Stock.Held none = held(map(HAMMER, 1), map(), map());
		assertTrue(Needs.of(t, none.have(), t.position(), null).rows.stream().noneMatch(x -> x.ids.length > 0 && x.ids[0] == PLANK));
	}

	@Test
	public void twoNeedsThatShareOnlySomeKindsStayApartWhenThePlayerHasNoneOfThose()
	{
		// One step takes a rope or a key, the next one the key alone. The player has a rope in the bank and no key.
		String guide = "{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"stamp\":\"test\",\"items\":{},\"quests\":[{\"name\":\"Delta\",\"steps\":["
			+ "{\"n\":1,\"text\":\"Climb.\",\"items\":[{\"name\":\"Rope or key\",\"quantity\":1,\"ids\":[954,9001]}]},"
			+ "{\"n\":2,\"text\":\"Open.\",\"items\":[{\"name\":\"Key\",\"quantity\":1,\"ids\":[9001]}]}]}]}";
		String stops = HEAD + "{\"n\":1,\"place\":\"Town\",\"at\":[3093,3243,0],\"visits\":[{\"quest\":\"Delta\",\"steps\":\"1-2\"}]}]}";
		Tracker t = new Tracker(Route.of(RouteFile.parse(GSON, stops), Guide.read(GSON, new StringReader(guide))));
		Stock.Held h = held(map(), map(), map(ROPE, 1));
		Needs needs = Needs.of(t, h.have(), 0, null);
		Needs.Row rope = needs.rows.stream().filter(x -> x.ids.length == 2).findFirst().orElse(null);
		assertNotNull("not narrowed to the key, which would call the rope missing", rope);
		assertEquals(1, rope.toTake());
		assertTrue("and the key is asked for by itself", needs.rows.stream().anyMatch(x -> x.ids.length == 1 && x.ids[0] == KEY));
		// With a key the two are one need, as before: the key serves both.
		Stock.Held key = held(map(), map(), map(ROPE, 1, KEY, 1));
		List<Needs.Row> one = Needs.of(t, key.have(), 0, null).rows;
		assertEquals(1, one.size());
		assertEquals(KEY, one.get(0).ids[0]);
	}

	@Test
	public void thePiecesOfASetAreNotTakenForAChoice()
	{
		// Boots and an amulet under one name at one step: they may be two pieces of one outfit. Neither goes while the step is ahead.
		String guide = "{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"stamp\":\"test\",\"items\":{},\"quests\":[{\"name\":\"Delta\",\"steps\":["
			+ "{\"n\":1,\"text\":\"Dress.\",\"items\":[{\"name\":\"Outfit\",\"quantity\":1,\"ids\":[88,552]},{\"name\":\"Plank\",\"quantity\":1,\"ids\":[960]}]}]}]}";
		String stops = HEAD + "{\"n\":1,\"place\":\"Town\",\"at\":[3093,3243,0],\"visits\":[{\"quest\":\"Delta\",\"steps\":\"1\"}]}]}";
		Tracker t = new Tracker(Route.of(RouteFile.parse(GSON, stops), Guide.read(GSON, new StringReader(guide))));
		Stock s = stock(t, held(map(BOOTS, 1, AMULET, 1, PLANK, 3), map(), map()), true, false);
		assertEquals(0, row(s, BOOTS).put);
		assertEquals("of one kind the two that are too many go", 2, row(s, PLANK).put);
	}

	/**
	 * Stop 1 with a bank on the way in (Zero), stop 2 with a bank on the way in (Alpha 1 and 2), then so many stops with nothing to do, and a
	 * last one where Gamma uses the hammer and the boots. keep: what the plan keeps over the first visit, as the route text has it, or "".
	 */
	private static Route far(int between, String keep)
	{
		StringBuilder stops = new StringBuilder(HEAD)
			.append("{\"n\":1,\"place\":\"Town\",\"at\":[3093,3243,0],\"bank\":true,\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\",\"take\":[]").append(keep).append("}],")
			.append("\"visits\":[{\"quest\":\"Zero\",\"steps\":\"1\"}]},")
			.append("{\"n\":2,\"place\":\"City\",\"at\":[3185,3441,0],\"bank\":true,\"banks\":[{\"name\":\"Varrock west bank\",\"at\":[3185,3437,0],\"when\":\"way\",\"take\":[]}],")
			.append("\"visits\":[{\"quest\":\"Alpha\",\"steps\":\"1-2\"}]},");
		for (int i = 0; i < between; i++)
		{
			stops.append("{\"n\":").append(3 + i).append(",\"place\":\"Field ").append(i).append("\",\"at\":[").append(3200 + i).append(",3300,0],\"visits\":[{\"quest\":\"Walk\",\"extra\":[{\"text\":\"Walk on.\"}]}]},");
		}
		stops.append("{\"n\":").append(3 + between).append(",\"place\":\"Far\",\"at\":[3212,3424,0],\"visits\":[{\"quest\":\"Gamma\",\"steps\":\"1\"}]}]}");
		return Route.of(RouteFile.parse(GSON, stops.toString()), Guide.read(GSON, new StringReader(GUIDE)));
	}

	@Test
	public void aToolWithOneUseNotFarBehindTheNextBankStays()
	{
		// One quest uses the hammer, behind the bank of stop 2: the planner keeps such a tool for up to fifteen stops, and so does the list.
		Stock s = stock(new Tracker(far(0, "")), held(map(HAMMER, 1, BOOTS, 1, CHISEL, 1), map(), map()), true, false);
		Stock.Row hammer = row(s, HAMMER);
		assertEquals(Stock.Kind.KEEP, hammer.kind);
		assertTrue(hammer.when(), hammer.when().startsWith("Keep: next in ") && hammer.when().contains("Gamma"));
		assertFalse(hammer.puts());
		assertEquals("no tool: the boots can go until then", Stock.Kind.LATER, row(s, BOOTS).kind);
		assertEquals(1, row(s, BOOTS).put);
		// Fifteen stops behind that bank it still stays, sixteen stops behind it goes.
		assertEquals(Stock.Kind.KEEP, row(stock(new Tracker(far(14, "")), held(map(HAMMER, 1), map(), map()), true, false), HAMMER).kind);
		Stock.Row gone = row(stock(new Tracker(far(15, "")), held(map(HAMMER, 1), map(), map()), true, false), HAMMER);
		assertEquals(Stock.Kind.LATER, gone.kind);
		assertEquals(1, gone.put);
	}

	@Test
	public void whatThePlanKeepsOverABankVisitIsNotFramed()
	{
		Stock.Held h = held(map(BOOTS, 1, HAMMER, 1, CHISEL, 1), map(), map());
		assertEquals("without a word of the plan the boots go", 1, row(stock(new Tracker(far(0, "")), h, true, false), BOOTS).put);
		// The plan keeps the planks in the inventory over this visit: its next visit will not ask for them again.
		Route r = far(0, ",\"keep\":[{\"item\":\"Plank\",\"quantity\":3,\"stop\":2}]");
		assertEquals(1, r.lines.get(0).bank.keep.size());
		Stock s = stock(new Tracker(r), held(map(PLANK, 3, CHISEL, 1), map(), map()), true, false);
		Stock.Row plank = row(s, PLANK);
		assertEquals("one is for Alpha behind the next bank: kept by the plan", Stock.Kind.KEEP, plank.kind);
		assertEquals(0, plank.put);
		assertTrue("the chisel is for Zero at this stop: nothing goes", s.puts().isEmpty());
		// Without that word they go.
		Stock plain = stock(new Tracker(far(0, "")), held(map(PLANK, 3, CHISEL, 1), map(), map()), true, false);
		assertEquals(Stock.Kind.LATER, row(plain, PLANK).kind);
		assertEquals(3, row(plain, PLANK).put);
		// After the bank step is ticked, still at that bank: the same.
		Tracker t = new Tracker(r);
		t.toggle(0);
		assertEquals(Stock.Kind.KEEP, row(stock(t, held(map(PLANK, 3), map(), map()), true, false), PLANK).kind);
	}

	@Test
	public void anOldRouteWithoutBankVisitsOrTableStillGetsItsAnswers()
	{
		Tracker t = new Tracker(TestData.route(TestData.visit("Doric's Quest", "1-2"), TestData.visit("Imp Catcher", "1")));
		Stock.Held h = held(map(BankStepsTest.CLAY, 6, BUCKET, 1), map(), null);
		Stock s = Stock.of(t, h, Needs.of(t, h.have(), 0, null), Collections.emptyList(), Stock.Index.of(t.route, RoomTable.NONE, null), null, false, false, null);
		Stock.Row clay = row(s, BankStepsTest.CLAY);
		assertNotNull(clay);
		assertEquals(Stock.Kind.NOW, clay.kind);
		assertEquals(Stock.Kind.OWN, row(s, BUCKET).kind);
		assertEquals(0, s.bankStop);
		assertNull("nothing is known to fill a place", s.room.keep());
		assertTrue("what is needed and nowhere is listed as missing or not seen", s.of(Stock.Kind.NOW).stream().anyMatch(r -> r.where == Stock.Where.UNSEEN));
		assertTrue(ItemLines.box(s, false).isEmpty());
		assertEquals("a table that cannot be read is an empty one", 0, RoomTable.read(GSON, new StringReader("{\"format\":\"something else\"}")).size());
		assertTrue("the table that comes with the plugin", RoomTable.load(GSON).size() > 150);
	}

	/** Whatever Needs asks for before the next bank, Stock never frames: at every line of the made-up route, with everything in the pack. */
	@Test
	public void nothingThatNeedsAsksForIsEverFramed()
	{
		Route r = made("");
		for (int at = 0; at < r.lines.size(); at++)
		{
			Tracker t = at(r, at);
			Stock.Held h = held(map(ROPE, 1, FEATHER, 40, HAMMER, 1, PLANK, 4, KEY, 1, ORE, 5, CHISEL, 1, KNIFE, 1, LOGS, 5), map(AMULET, 1, BOOTS, 1), map());
			Needs needs = Needs.of(t, h.have(), at, null);
			Stock s = Stock.of(t, h, needs, Collections.emptyList(), Stock.Index.of(r, ROOM, TELEPORTS), null, true, true, null);
			for (Needs.Row n : needs.rows)
			{
				if (n.ids.length == 0)
				{
					continue;
				}
				int left = 0;
				for (Stock.Row row : s.rows)
				{
					if (row.has(n.ids))
					{
						left += row.worn + row.pack - row.put;
					}
				}
				assertTrue("line " + at + ": " + n.label() + " would be left with " + left, left >= Math.min(n.quantity, n.with));
			}
		}
	}

	@Test
	public void theTableOfThePluginIsTheOneOfThePlanner()
	{
		RoomTable table = RoomTable.load(GSON);
		assertEquals("a hammer is a tool", "hammer", table.tool(HAMMER));
		assertNull(table.tool(BUCKET + 100000));
		List<String> wrong = new ArrayList<>();
		for (Guide.Quest q : TestData.GUIDE.quests())
		{
			RoomTable.Quest room = table.quest(q.name);
			if (room == null)
			{
				continue;
			}
			for (int n : room.steps.keySet())
			{
				if (q.step(n) == null)
				{
					wrong.add(q.name + " step " + n);
				}
			}
		}
		assertTrue("steps of the table that the guide does not have: " + wrong, wrong.isEmpty());
	}
}
