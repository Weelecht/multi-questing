package com.osrsquestplanner;

import java.io.StringReader;
import java.util.List;
import org.junit.Test;
import static com.osrsquestplanner.StockTest.AMULET;
import static com.osrsquestplanner.StockTest.BUCKET;
import static com.osrsquestplanner.StockTest.FEATHER;
import static com.osrsquestplanner.StockTest.GUIDE;
import static com.osrsquestplanner.StockTest.HAMMER;
import static com.osrsquestplanner.StockTest.ORE;
import static com.osrsquestplanner.StockTest.LOGS;
import static com.osrsquestplanner.StockTest.PLANK;
import static com.osrsquestplanner.StockTest.ROPE;
import static com.osrsquestplanner.StockTest.at;
import static com.osrsquestplanner.StockTest.held;
import static com.osrsquestplanner.StockTest.map;
import static com.osrsquestplanner.StockTest.row;
import static com.osrsquestplanner.StockTest.stock;
import static com.osrsquestplanner.TestData.GSON;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The 28 places counted with the plan's own numbers: how full the plan's inventory is when a stop begins and at its fullest, carried
 * over to what the player really has. A made-up account on a made-up route with made-up quests and made-up numbers.
 */
public class RoomPlanTest
{
	private static final String HEAD = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":[";
	private static final String GUIDE2 = GUIDE.replace("\"Knife\":[946]}", "\"Knife\":[946],\"Key\":[9001],\"Ore\":[9002]}");
	private static final String WAY = "\"when\":\"way\",";
	private static final String ONCE = "With what you carry now it fits in one go.";

	/**
	 * Stop 1 a town with a bank (Alpha 1 and 2: a rope is handed in, a key is handed out), stop 2 a city (Beta 1 hands out 5 ore), stop 3
	 * a hill with five logs to pick up (Beta 2 uses up three planks). Lines: 0 the bank, 1 and 2 Alpha, then the pickup of stop 2 if
	 * there is one, Beta 1, the logs, Beta 2. bag: the plan's numbers of each stop as the route text has them, or "". visit: more of the
	 * bank visit. pickup: something to get at stop 2, or "".
	 */
	private static Route three(String bag1, String bag2, String bag3, String visit, String pickup)
	{
		String stops = HEAD + "{\"n\":1,\"place\":\"Town\",\"at\":[3093,3243,0],\"bank\":true," + bag1 + "\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0]," + visit + "\"take\":[]}],"
			+ "\"visits\":[{\"quest\":\"Alpha\",\"steps\":\"1-2\"}]},"
			+ "{\"n\":2,\"place\":\"City\",\"at\":[3185,3441,0]," + bag2 + pickup + "\"visits\":[{\"quest\":\"Beta\",\"steps\":\"1\"}]},"
			+ "{\"n\":3,\"place\":\"Hill\",\"at\":[3190,3273,0]," + bag3 + "\"pickups\":[{\"item\":\"Logs\",\"quantity\":5,\"how\":\"spawn\",\"from\":\"Trees\",\"at\":[3190,3270,0]}],\"visits\":[{\"quest\":\"Beta\",\"steps\":\"2\"}]}]}";
		return Route.of(RouteFile.parse(GSON, stops), Guide.read(GSON, new StringReader(GUIDE2)));
	}

	/** The plan arrives with 6 places taken and has 7 at most, uses up four things, arrives at stop 2 with 3 and has 8, and 8 and 13 at stop 3. */
	private static Route planned(String visit)
	{
		return three("\"bag\":[6,7],", "\"bag\":[3,8],", "\"bag\":[8,13],", visit, "");
	}

	/** A rope, feathers, a hammer and three planks: 6 places, 22 free. more: so many buckets on top. */
	private static Stock.Held pack(int more)
	{
		return held(more > 0 ? map(ROPE, 1, FEATHER, 30, HAMMER, 1, PLANK, 3, BUCKET, more) : map(ROPE, 1, FEATHER, 30, HAMMER, 1, PLANK, 3), map(AMULET, 1), map());
	}

	@Test
	public void aStopThatLiesWholeBeforeTheNextBankCountsWithThePlansNumbers()
	{
		// By itself the plugin sees a key, five ore and five logs come and only a rope go: 10 places.
		Stock alone = stock(new Tracker(three("", "", "", WAY, "")), pack(0), true, false);
		assertFalse(alone.room.planned);
		assertEquals(10, alone.room.peak);
		// The plan knows what the steps use up: one more at stop 1, then down to 3, five more at stop 2 and five more at stop 3.
		Stock s = stock(new Tracker(planned(WAY)), pack(0), true, false);
		assertTrue(s.room.planned);
		assertEquals(7, s.room.peak);
		assertEquals(22, s.room.free);
		assertNull(s.room.split());
		assertEquals("Keep at least 7 places free for the coming steps", s.room.keep());
	}

	@Test
	public void whatThePlayerCarriesAndThePlanDoesNotStaysInTheCount()
	{
		// Seventeen buckets that the plan knows nothing of: 5 places free. The plan's numbers are steps up and down from there.
		Stock s = stock(new Tracker(planned(WAY)), pack(17), true, false);
		assertEquals(5, s.room.free);
		assertEquals(7, s.room.peak);
		assertEquals(2, s.room.shortBy);
		assertEquals("Does not fit in one go: 2 places short. Come back to a bank before stop 3 (Logs).", s.room.split());
		// Where the plugin counts alone the same pack is 5 short: a warning that the plan's numbers take back to what is true.
		assertEquals(5, stock(new Tracker(three("", "", "", WAY, "")), pack(17), true, false).room.shortBy);
		// With 7 free it fits, and nothing is said.
		assertNull(stock(new Tracker(planned(WAY)), pack(15), true, false).room.split());
	}

	@Test
	public void aStopThatIsHalfDoneIsCountedByThePluginItself()
	{
		// Alpha 1 is done: the rest of stop 1 is the plugin's own count (the key), stops 2 and 3 are the plan's (five more, and five more).
		Route r = planned(WAY);
		Stock s = stock(at(r, 2), held(map(FEATHER, 20, HAMMER, 1, PLANK, 3), map(AMULET, 1), map()), false, false);
		assertTrue(s.room.planned);
		assertEquals(11, s.room.peak);
		assertNull("room for 23", s.room.tight());
	}

	@Test
	public void numbersThatAreMissingOrMakeNoSenseAreLeftOut()
	{
		assertEquals(2, planned(WAY).file.stops.get(0).bag.length);
		assertEquals(3, three("\"bag\":[6,7,2],", "", "", WAY, "").file.stops.get(0).bag.length);
		assertNull(three("", "", "", WAY, "").file.stops.get(0).bag);
		assertNull(three("\"bag\":[6],", "", "", WAY, "").file.stops.get(0).bag);
		assertNull(three("\"bag\":[6,-1],", "", "", WAY, "").file.stops.get(0).bag);
		assertNull(three("\"bag\":[6,7,2,9],", "", "", WAY, "").file.stops.get(0).bag);
		assertNull(three("\"bag\":[6,70000],", "", "", WAY, "").file.stops.get(0).bag);
		// A stop without numbers between two that have them is counted by the plugin, the others by the plan.
		Stock s = stock(new Tracker(three("\"bag\":[6,7],", "", "\"bag\":[8,13],", WAY, "")), pack(0), true, false);
		assertTrue(s.room.planned);
		assertEquals("stop 1 ends as the plugin counts it, then five ore and five logs", 10, s.room.peak);
		// Nought as a number is no number: a stop that the planner did not count.
		assertFalse(stock(new Tracker(three("\"bag\":[0,0],", "\"bag\":[0,0],", "\"bag\":[0,0],", WAY, "")), pack(0), true, false).room.planned);
	}

	@Test
	public void aStopFurtherOnWhereThePlanGoesInTurnsIsSaidAtTheBankBefore()
	{
		// Stop 3 goes twice in the plan, and no bank visit says so: its numbers stop at a full pack, so the count alone cannot tell.
		Stock s = stock(new Tracker(three("\"bag\":[6,7],", "\"bag\":[3,8],", "\"bag\":[8,13,2],", WAY, "")), pack(0), true, false);
		assertEquals(0, s.room.shortBy);
		assertEquals("Does not fit in one go at stop 3: the plan goes 2 times there.", s.room.split());
		assertTrue(ItemLines.box(s, true).stream().anyMatch(x -> x.text.startsWith("Does not fit in one go at stop 3")));
		// Away from a bank it is not said again.
		assertNull(stock(at(three("\"bag\":[6,7],", "\"bag\":[3,8],", "\"bag\":[8,13,2],", WAY, ""), 3), pack(0), false, false).room.split());
	}

	@Test
	public void atAVisitWhereThePlanGoesInTurnsThePlansSentenceStands()
	{
		String turns = WAY + "\"trips\":2,\"rounds\":[{\"item\":\"Logs\",\"quantity\":30,\"each\":15}],";
		// The bank step says "go 2 times" itself. The plugin adds nothing of its own to that: no "does not fit", no "keep free".
		Stock heavy = stock(new Tracker(planned(turns)), pack(17), true, false);
		assertTrue(heavy.room.trips);
		assertNull(heavy.room.split());
		assertNull(heavy.room.keep());
		assertNull(heavy.room.onceWords());
		// Only where even the plugin's own count, which knows of nothing that is used up, fits into what is free does it say so.
		Stock light = stock(new Tracker(planned(turns)), pack(0), true, false);
		assertEquals(ONCE, light.room.onceWords());
		assertEquals(ONCE, ItemLines.box(light, true).get(0).text);
		assertEquals(Needs.Tone.QUIET, ItemLines.box(light, true).get(0).tone);
		assertEquals("ten places by its own count", ONCE, stock(new Tracker(planned(turns)), pack(12), true, false).room.onceWords());
		assertNull("nine free are one too few", stock(new Tracker(planned(turns)), pack(13), true, false).room.onceWords());
		// What the plan takes out as notes takes one place for all of them: six logs as notes are one.
		String notes = turns + "\"put\":[],\"keep\":[],";
		Route r = Route.of(RouteFile.parse(GSON, HEAD + "{\"n\":1,\"place\":\"Town\",\"at\":[3093,3243,0],\"bank\":true,\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0]," + notes
			+ "\"take\":[{\"item\":\"Logs\",\"quantity\":6,\"stop\":2,\"noted\":true}]}],\"visits\":[{\"quest\":\"Alpha\",\"steps\":\"1-2\"}]},"
			+ "{\"n\":2,\"place\":\"City\",\"at\":[3185,3441,0],\"visits\":[{\"quest\":\"Beta\",\"steps\":\"1\"}]}]}"), Guide.read(GSON, new StringReader(GUIDE2)));
		// By its own count a key and five ore are to come: 5 places with the rope gone. With 6 free that fits beside the notes, with 5 it does not.
		Stock fits = stock(new Tracker(r), held(map(ROPE, 1, FEATHER, 30, HAMMER, 1, BUCKET, 19), map(AMULET, 1), map(LOGS, 6)), true, false);
		assertEquals(6, fits.room.free);
		assertEquals(1, fits.room.in);
		assertEquals(ONCE, fits.room.onceWords());
		assertNull(stock(new Tracker(r), held(map(ROPE, 1, FEATHER, 30, HAMMER, 1, BUCKET, 20), map(AMULET, 1), map(LOGS, 6)), true, false).room.onceWords());
	}

	@Test
	public void moreOfOneThingThanAPackHoldsIsNoReasonToPackDifferently()
	{
		String logs = "\"pickups\":[{\"item\":\"Logs\",\"quantity\":40,\"how\":\"spawn\",\"from\":\"Trees\",\"at\":[3185,3440,0]}],";
		// Forty logs go in turns whatever else is carried: at the bank before they are not counted, and the rest is as without them.
		Route r = three("", "", "", WAY, logs);
		Stock bank = stock(new Tracker(r), pack(17), true, false);
		assertEquals(10, bank.room.peak);
		assertEquals("as without the forty logs", 5, bank.room.shortBy);
		assertNull(stock(new Tracker(r), pack(0), true, false).room.split());
		// At the stop itself it is said, where it is picked up.
		Stock spot = stock(at(r, 3), held(map(FEATHER, 20, HAMMER, 1, PLANK, 3), map(AMULET, 1), map()), false, false);
		assertEquals("40 Logs are more than the inventory holds: take what fits and bring it to the bank in turns.", spot.room.tight());
		assertEquals(Needs.Tone.LATE, ItemLines.box(spot, false).get(0).tone);
		// Once they are got it is quiet again.
		assertNull(stock(at(r, 4), held(map(FEATHER, 20, HAMMER, 1, PLANK, 3), map(AMULET, 1), map()), false, false).room.tight());
		// Food that is bought by the hundred is said there too, though food is otherwise left out of the count.
		String stops = HEAD + "{\"n\":1,\"place\":\"Town\",\"at\":[3093,3243,0],\"bank\":true,\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\","
			+ "\"take\":[{\"item\":\"Logs\",\"quantity\":5,\"food\":true}]}],\"visits\":[{\"quest\":\"Alpha\",\"steps\":\"1-2\"}]},"
			+ "{\"n\":2,\"place\":\"City\",\"at\":[3185,3441,0]," + logs + "\"visits\":[{\"quest\":\"Beta\",\"steps\":\"1\"}]}]}";
		Route food = Route.of(RouteFile.parse(GSON, stops), Guide.read(GSON, new StringReader(GUIDE2)));
		assertTrue(stock(at(food, 3), held(map(FEATHER, 20, HAMMER, 1, PLANK, 3), map(AMULET, 1), map()), false, false).room.tight().startsWith("40 Logs are more than the inventory holds"));
		// And nobody is told that it fits in one go where a visit goes in turns.
		Route turns = three("", "", "", WAY + "\"trips\":2,\"rounds\":[{\"item\":\"Logs\",\"quantity\":40,\"each\":20}],", logs);
		assertNull(stock(new Tracker(turns), pack(0), true, false).room.onceWords());
	}

	@Test
	public void whatThePlayerAlreadyHasOfAPickupIsNotCountedTwice()
	{
		// The route gets three planks at stop 2 to own six. The plan's rise at that stop has all three in it.
		String planks = "\"pickups\":[{\"item\":\"Plank\",\"quantity\":3,\"stock\":6,\"how\":\"spawn\",\"from\":\"Sawmill\",\"at\":[3185,3440,0]}],";
		Route r = three("\"bag\":[6,7],", "\"bag\":[3,8],", "\"bag\":[8,13],", WAY, planks);
		assertEquals(7, stock(new Tracker(r), held(map(ROPE, 1, FEATHER, 30, HAMMER, 1), map(AMULET, 1), map()), true, false).room.peak);
		// With five planks in the pack only one is still to get: two places less at stop 2 and from there on.
		assertEquals(5, stock(new Tracker(r), held(map(ROPE, 1, FEATHER, 30, HAMMER, 1, PLANK, 5), map(AMULET, 1), map()), true, false).room.peak);
	}

	@Test
	public void atABankVisitInTheMiddleOfAStopThePlansNumbersOfThatStopDoNotCount()
	{
		// The visit comes before the steps of stop 1. The stop's numbers, 2 and 9, are from before the visit and from both sides of it:
		// taken as they are, the seven things that the plan takes out here would be counted on top of the pack that already has them.
		String steps = "\"when\":\"steps\",";
		Stock s = stock(new Tracker(three("\"bag\":[2,9],", "\"bag\":[4,9],", "\"bag\":[9,14],", steps, "")), pack(4), true, false);
		assertTrue(s.room.planned);
		assertEquals("stop 1 by the plugin: nothing more; five ore; five logs", 10, s.room.peak);
		// Where the plan says how full it is when it leaves that bank, the count goes on from there: 8, and 4 on arrival at stop 2.
		Route r = three("\"bag\":[2,9],", "\"bag\":[4,9],", "\"bag\":[9,14],", steps + "\"places\":8,", "");
		assertEquals(8, r.file.stops.get(0).banks.get(0).places);
		assertEquals("four less after stop 1, five ore, five logs", 6, stock(new Tracker(r), pack(4), true, false).room.peak);
		// A number that makes no sense is none; a deposit box has none.
		assertEquals(0, three("", "", "", steps + "\"places\":-3,", "").file.stops.get(0).banks.get(0).places);
		assertEquals(0, three("", "", "", steps + "\"box\":true,\"places\":8,", "").file.stops.get(0).banks.get(0).places);
	}

	/** Stop 1 where Beta 1 hands out five ore, stop 2 with a bank on the way in, where Beta 2 uses up three planks and never names the ore. */
	private static Route ore(String put)
	{
		String stops = HEAD + "{\"n\":1,\"place\":\"Town\",\"at\":[3093,3243,0],\"visits\":[{\"quest\":\"Beta\",\"steps\":\"1\"}]},"
			+ "{\"n\":2,\"place\":\"City\",\"at\":[3185,3441,0],\"bank\":true,\"banks\":[{\"name\":\"Varrock west bank\",\"at\":[3185,3437,0],\"when\":\"way\",\"take\":[]" + put + "}],"
			+ "\"visits\":[{\"quest\":\"Beta\",\"steps\":\"2\"}]}]}";
		return Route.of(RouteFile.parse(GSON, stops), Guide.read(GSON, new StringReader(GUIDE2)));
	}

	@Test
	public void whatThePlanPutsAwayGoesAlthoughItsQuestIsStillOpen()
	{
		Stock.Held h = held(map(ORE, 5, PLANK, 3, FEATHER, 20), map(), map());
		// Beta handed out the ore and has a step left that does not name it: by that alone the ore stays in the pack, five places.
		Stock rule = stock(at(ore(""), 1), h, true, false);
		assertEquals(0, row(rule, ORE).put);
		assertTrue(row(rule, ORE).kind == Stock.Kind.NOW || row(rule, ORE).kind == Stock.Kind.SOON);
		// The plan knows what each step uses and puts the ore away here: it goes, as the bank step says.
		Stock s = stock(at(ore(",\"put\":[{\"item\":\"Ore\",\"quantity\":5}]"), 1), h, true, false);
		assertEquals(5, row(s, ORE).put);
		assertEquals(Stock.Kind.DONE, row(s, ORE).kind);
		assertTrue(s.puts().contains(row(s, ORE)));
		assertEquals("five places more", rule.room.after() + 5, s.room.after());
		// What a step before the next bank needs for certain stays, whatever a list says: the three planks of Beta 2.
		Stock firm = stock(at(ore(",\"put\":[{\"item\":\"Plank\",\"quantity\":3}]"), 1), h, true, false);
		assertEquals(0, row(firm, PLANK).put);
	}

	@Test
	public void foodGivesWayToWhatTheStepsHandOut()
	{
		// Twenty pieces of food to take, by the plan. Food fills what is left: it is no reason to say that something does not fit.
		String stops = HEAD + "{\"n\":1,\"place\":\"Town\",\"at\":[3093,3243,0],\"bank\":true,\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\","
			+ "\"take\":[{\"item\":\"Logs\",\"quantity\":20,\"food\":true}]}],\"visits\":[{\"quest\":\"Alpha\",\"steps\":\"1-2\"}]},"
			+ "{\"n\":2,\"place\":\"City\",\"at\":[3185,3441,0],\"visits\":[{\"quest\":\"Beta\",\"steps\":\"1\"}]}]}";
		Route r = Route.of(RouteFile.parse(GSON, stops), Guide.read(GSON, new StringReader(GUIDE2)));
		// 13 places taken, 15 free, 20 logs in the bank as food, and a key and five ore to come.
		Stock s = stock(new Tracker(r), held(map(ROPE, 1, FEATHER, 30, HAMMER, 1, PLANK, 1, BUCKET, 9), map(AMULET, 1), map(LOGS, 20)), true, false);
		assertNull(s.room.split());
		assertEquals(0, s.room.shortBy);
		assertEquals(20, s.room.food);
		List<Needs.Say> box = ItemLines.box(s, true);
		assertTrue(box.toString(), box.stream().anyMatch(x -> x.text.startsWith("Food: ") && x.text.contains("at most, not 20")));
	}
}
