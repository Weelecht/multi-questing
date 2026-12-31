package com.osrsquestplanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Test;

/** What is made in the player's own house comes at its own moment, and nobody is led to the stop's place for it. */
public class AtHomeTest
{
	private static final String HEAD = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":[";
	private static final String CATS = "{\"item\":\"Wooden cat\",\"quantity\":10,\"how\":\"make\",\"from\":\"Crafting table 1\",\"quests\":[\"The Great Brain Robbery\"],\"uses\":[{\"item\":\"Plank\",\"quantity\":10},{\"item\":\"Bear fur\",\"quantity\":10}]}";

	private static Route route(String stop)
	{
		return Route.of(RouteFile.parse(new Gson(), HEAD + stop + "]}"), TestData.GUIDE);
	}

	private static List<String> words(Route r)
	{
		return r.lines.stream().map(l -> l.kind == Line.Kind.PICKUP ? "get " + l.item : l.kind == Line.Kind.STEP ? "" + l.step.n : l.kind.name()).collect(Collectors.toList());
	}

	/** As the plan of 31 December 2026 has it: castle, Canifis, castle, all in one stop, with the cats and the nettles to get there. */
	private static Route castle()
	{
		return route("{\"n\":1,\"place\":\"Fenkenstrain's Castle\",\"at\":[3549,3555,0],\"travel\":\"Ectophial\",\"pickups\":[" + CATS + ",{\"item\":\"Nettles\",\"how\":\"gather\",\"from\":\"Nettles\",\"at\":[3546,3507,0]}],"
			+ "\"visits\":[{\"quest\":\"The Great Brain Robbery\",\"steps\":\"13-14\"},{\"quest\":\"The Great Brain Robbery\",\"steps\":\"15-16\"},{\"quest\":\"The Great Brain Robbery\",\"steps\":\"17-20\"}]}");
	}

	@Test
	public void theCatsAreMadeAfterRufusHasAskedForThem()
	{
		Route r = castle();
		assertEquals("[TRAVEL, get Nettles, 13, 14, 15, get Wooden cat, 16, 17, 18, 19, 20]", words(r).toString());
		Line cats = r.lines.get(5);
		assertTrue(cats.home);
		assertTrue(cats.text, cats.text.contains(" It is in your own house."));
		assertNull("no path to the castle for it", r.spot(cats));
		assertNull("nor for the step itself", r.spot(r.lines.get(6)));
		assertNotNull("back at the castle there is one", r.spot(r.lines.get(7)));
		assertTrue("Quest Helper sends the player there itself", cats.inQuest);
		assertFalse(r.lines.get(1).home);
	}

	/** The crate stands in the castle: Rufus comes there, and nobody walks to Canifis for the end of it. */
	@Test
	public void rufusComesToTheCastle()
	{
		Route r = castle();
		Spot crate = r.lines.get(7).spot;
		for (int i = 9; i <= 10; i++)
		{
			Spot at = r.lines.get(i).spot;
			assertTrue(r.lines.get(i).text, Math.abs(at.x - crate.x) < 10 && Math.abs(at.y - crate.y) < 10);
		}
	}

	/** The planks and the fur are asked for from the start, also when Quest Helper leads. */
	@Test
	public void theMaterialsAreAskedForInTime()
	{
		Route r = castle();
		Tracker t = new Tracker(r);
		Needs n = Needs.of(t, StockTest.held(StockTest.map(), StockTest.map(), StockTest.map()).have(), t.position(), null);
		List<String> names = n.rows.stream().map(x -> x.name + " " + x.quantity).collect(Collectors.toList());
		assertTrue(names.toString(), names.stream().anyMatch(x -> x.startsWith("Bear fur 10")));
		assertFalse("the cats are made there, not brought", names.toString().contains("Wooden cat"));
	}

	/** What stands after the cats in the plan keeps its own words: its price, its shop, who drops it. */
	@Test
	public void everyLineKnowsItsOwnPickup()
	{
		Route r = route("{\"n\":1,\"place\":\"Castle\",\"at\":[3549,3555,0],\"pickups\":[" + CATS + ",{\"item\":\"Bronze nails\",\"quantity\":9,\"how\":\"shop\",\"from\":\"Razmire Builders Merchants.\",\"price\":2,\"at\":[3488,3296,0]},{\"item\":\"Bones\",\"how\":\"drop\",\"from\":\"Zombie\",\"at\":[3546,3507,0]}],\"visits\":[{\"quest\":\"The Great Brain Robbery\",\"steps\":\"13-16\"}]}");
		assertEquals("[get Bronze nails, get Bones, 13, 14, 15, get Wooden cat, 16]", words(r).toString());
		r.lines.stream().filter(l -> l.kind == Line.Kind.PICKUP).forEach(l -> assertEquals(l.item, l.pickup.item));
		assertEquals(2, r.lines.get(0).pickup.price);
		assertFalse("who drops the bones", r.lines.get(1).prey.isEmpty());
	}

	/** Where the steps of the quest at this stop are done elsewhere, it comes before the first one that uses it. */
	@Test
	public void withoutTheStepItComesBeforeTheFirstUse()
	{
		Route r = route("{\"n\":1,\"place\":\"Castle\",\"at\":[3549,3555,0],\"pickups\":[" + CATS + "],\"visits\":[{\"quest\":\"The Great Brain Robbery\",\"steps\":\"13-15\"},{\"quest\":\"The Great Brain Robbery\",\"steps\":\"17-18\"}]}");
		assertEquals("[13, 14, 15, get Wooden cat, 17, 18]", words(r).toString());
	}

	/** Cold War has the same: the clockwork is made at the crafting table in the house, after Larry has asked for it. */
	@Test
	public void theClockworkOfColdWar()
	{
		Route r = route("{\"n\":1,\"place\":\"Larry\",\"at\":[2707,3734,0],\"visits\":[{\"quest\":\"Cold War\",\"steps\":\"9-12\"}]}");
		assertFalse(r.lines.get(0).home);
		assertTrue(r.lines.get(2).home && r.lines.get(3).home);
		assertNull(r.spot(r.lines.get(3)));
	}
}
