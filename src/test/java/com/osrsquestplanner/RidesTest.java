package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.Test;

/** Who or what to travel with, by the route's own words for a journey: rides.json, and the words that go beside the mark. */
public class RidesTest
{
	private final Rides rides = Rides.load(GSON);

	private static List<String> words(List<Rides.Board> boards)
	{
		return boards.stream().map(b -> b.id + " " + b.words + " @" + b.at.x + "," + b.at.y + " > " + b.choice).collect(Collectors.toList());
	}

	/** A ship has two ends: the journey leaves from the one that the stop is not at. */
	@Test
	public void aShipFromTheSideTheJourneyLeavesFrom()
	{
		assertTrue("rides.json is there: node runelite/scripts/plugin-rides.mjs", rides.size() > 50);
		assertEquals(Arrays.asList("14979 Musa Point Captain Tobias @3029,3217 > Musa Point"), words(rides.boards("Ship: Port Sarim - Musa Point", new Spot(2952, 3150, 0))));
		assertEquals(Arrays.asList("14985 Port Sarim Customs officer @2956,3146 > Port Sarim"), words(rides.boards("Ship: Port Sarim - Musa Point", new Spot(3027, 3217, 0))));
		assertEquals("without a place, both ends", 2, rides.boards("Ship: Port Sarim - Musa Point", null).size());
		assertEquals("Captain Tobias: Musa Point", Mark.board(rides.boards("Ship: Port Sarim - Musa Point", new Spot(2952, 3150, 0)).get(0)).ride);
	}

	/** A fairy ring is entered at any other ring, a glider at any other pilot; a charter ship at the port that the words name. */
	@Test
	public void aNetworkFromAnyOtherStop()
	{
		List<Rides.Board> rings = rides.boards("Fairy ring: AIQ", new Spot(2996, 3114, 0));
		assertTrue(rings.size() > 40);
		assertTrue("never the ring that is the goal", rings.stream().noneMatch(b -> b.at.distance(new Spot(2996, 3114, 0)) <= 20));
		assertEquals("Configure Fairy ring: AIQ", Mark.board(rings.get(0)).ride);
		List<String> pilots = rides.boards("Gnome glider: Grand Tree", null).stream().map(b -> b.words).collect(Collectors.toList());
		assertTrue(pilots.contains("Glider Captain Dalbur") && !pilots.contains("Glider Captain Errdo"));
		assertEquals(Arrays.asList("1330 Charter Trader Crewmember @3038,3192 > Port Tyras"), words(rides.boards("Charter ship: Port Sarim to Port Tyras", null)));
		assertEquals("Travel Renu: Tal Teklan", Mark.board(rides.boards("Quetzal: Tal Teklan", null).get(0)).ride);
	}

	@Test
	public void aTeleportIsNoRide()
	{
		assertTrue(rides.boards("Varrock Teleport", new Spot(3212, 3424, 0)).isEmpty());
		assertFalse(rides.knows("Varrock Teleport"));
		assertFalse(rides.knows(null));
		assertTrue(rides.boards(null, null).isEmpty());
		assertTrue(rides.boards("Fairy ring: no such ring", null).isEmpty());
		assertTrue("a ride, though nobody is known to mark", rides.knows("Ogre boat: Feldip Hills - Karamja"));
		assertTrue(rides.boards("Ogre boat: Feldip Hills - Karamja", null).isEmpty());
	}

	/** What stands beside the mark: the menu option with the name, and what to choose. A ship's menu option is the place it sails to. */
	@Test
	public void theWordsBesideTheMark()
	{
		assertEquals("Captain Tobias: Musa Point", Passage.say("Musa Point Captain Tobias", "Musa Point"));
		assertEquals("Charter Trader Crewmember: Brimhaven", Passage.say("Charter Trader Crewmember", Passage.choice("1: Brimhaven")));
		assertEquals("Travel Rug Merchant: Uzer", Passage.say("Travel Rug Merchant", Passage.choice("1: Uzer")));
		assertEquals("Configure Fairy ring: A I Q", Passage.say("Configure Fairy ring", Passage.choice("A I Q")));
		assertEquals("Travel Holgart", Passage.say("Travel Holgart", ""));
		assertEquals("Captain Tobias: The Pandemonium", Passage.say("The Pandemonium Captain Tobias", "Pandemonium"));
		assertEquals("Travel Mountain Guide: Mount Quidamortem", Passage.say("Travel Mountain Guide", Passage.choice("Mount Quidamortem.")));
		assertEquals("no way of ours is matched with a fairy ring that happens to stand near", 0, rides.boards("Dwarf cart: Grand Exchange - Keldagrim", null).size());
		assertEquals("Use Magic Mushtree: Verdant Valley", Passage.say("Use Magic Mushtree", Passage.choice("2. Verdant Valley")));
		assertEquals("Travel Holgart", new Passage(7789, "Travel Holgart", new Spot(2720, 3301, 0), new Spot(2782, 3273, 0), 1).ride());
		assertEquals("Captain Tobias: Musa Point", new Passage(14979, "Musa Point Captain Tobias", new Spot(3029, 3217, 0), new Spot(2956, 3146, 0), 1, "Musa Point").ride());
		assertNull("a door is no ride", new Passage(1535, "Open Door", new Spot(3200, 3200, 0), new Spot(3201, 3200, 0), 1).ride());
		assertNull("nor are stairs", new Passage(16671, "Climb-up Staircase", new Spot(3200, 3200, 0), new Spot(3200, 3200, 1), 1).ride());
		assertNull("nor the way into a cave", new Passage(1, "Enter Cave", new Spot(3200, 3200, 0), new Spot(3201, 9603, 0), 1).ride());
	}

	/** Of all journeys in the test route that are a ride: how many have somebody or something that we can mark by the route's words alone. */
	@Test
	public void theRidesOfTheTestRoute() throws Exception
	{
		String text = new String(Files.readAllBytes(Paths.get("demo/test-route.txt")), StandardCharsets.UTF_8);
		RouteFile file = RouteFile.parse(GSON, text);
		int all = 0;
		List<String> without = new ArrayList<>();
		for (RouteFile.Stop s : file.stops)
		{
			if (!rides.knows(s.travel))
			{
				continue;
			}
			all++;
			if (rides.boards(s.travel, s.spot()).isEmpty())
			{
				without.add(s.travel);
			}
		}
		assertTrue("rides in the test route: " + all, all >= 100);
		// These three have nobody that the route's words alone name.
		assertTrue("nobody to mark for: " + without, Arrays.asList("Ogre boat: Feldip Hills - Karamja", "Dwarf cart: Ice Mountain - Keldagrim", "Whirlpool: Baxtorian Falls").containsAll(without));
		assertTrue(all + " rides, " + without.size() + " without", without.size() <= 4);
	}
}
