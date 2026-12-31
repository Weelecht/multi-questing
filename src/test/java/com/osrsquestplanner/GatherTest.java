package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.stream.Collectors;
import org.junit.Test;

/** Something gathered with a tool: what the line says, what is outlined, the tool in the list, and the route's one line on how. */
public class GatherTest
{
	private static final int RAKE = 5341;
	private static final int LEATHER_GLOVES = 1059;
	private static final String RAKE_HINT = "Rake a patch that has weeds in it: a patch where something grows, or one that was raked a moment ago, gives none.";

	private static Route route(String... pickups)
	{
		String text = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":[{\"n\":1,\"place\":\"Ardougne\",\"at\":[2662,3374,0],\"pickups\":["
			+ String.join(",", pickups) + "],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]}]}";
		return Route.of(RouteFile.parse(GSON, text), GUIDE);
	}

	private static Line line(String pickup)
	{
		Line l = route(pickup).lines.get(0);
		assertEquals(Line.Kind.PICKUP, l.kind);
		return l;
	}

	/** An allotment has no numbers in the wiki copy, and one for each thing that grows in it: the patch to rake is known by its menu. */
	@Test
	public void anAllotmentIsKnownByItsMenu()
	{
		String allotment = "{\"item\":\"Weeds\",\"quantity\":3,\"how\":\"gather\",\"from\":\"Allotment patch\",\"at\":[2667,3375,0],\"tools\":[\"Rake\"],\"hint\":\"" + RAKE_HINT + "\"}";
		Line l = line(allotment);
		assertEquals("Rake the patch for 3 Weeds. You need the Rake.", l.text);
		assertTrue(l.says);
		assertNotNull("something to outline, also without a number", l.seller);
		assertEquals(0, l.seller.objects.length);
		assertEquals(0, l.seller.npcs.length);
		assertEquals("Rake", l.seller.works);
		assertEquals("Rake", l.seller.option);
		assertTrue(l.spot.same(new Spot(2667, 3375, 0)));
		assertEquals(1, l.uses.size());
		assertArrayEquals(new int[]{RAKE}, l.uses.get(0).ids);
		// Only a patch that can be raked right now.
		assertTrue(Scene.offers(new String[]{null, "Rake", "Inspect", "Guide"}, "Rake"));
		assertFalse("something grows there", Scene.offers(new String[]{"Harvest", "Inspect", "Guide"}, "Rake"));
		assertFalse(Scene.offers(null, "Rake"));
		assertFalse(Scene.offers(new String[]{"Rake"}, null));
		// The route's line on how, once, under the step; and the rake in the list.
		Tracker t = new Tracker(route(allotment));
		Bag bag = new Bag();
		bag.bank(Collections.singletonMap(RAKE, 1));
		Shown s = Shown.of(t, bag, null);
		assertEquals(RAKE_HINT, s.hint());
		assertEquals(Arrays.asList("3 Weeds", "Rake (tool)"), s.needs.stream().map(Shown.Need::label).collect(Collectors.toList()));
		assertEquals(Bag.Have.BANK, s.needs.get(1).have);
		t.jump(1);
		assertNull("not at the step after it", Shown.of(t, bag, null).hint());
		assertNull("an empty line is none", line("{\"item\":\"Weeds\",\"how\":\"gather\",\"from\":\"Allotment patch\",\"hint\":\"  \"}").hint);
		// A patch with numbers: those with weeds, and by its menu as well. The raked one is left out.
		l = line("{\"item\":\"Weeds\",\"how\":\"gather\",\"from\":\"Weedy patch\",\"tools\":[\"Rake\"]}");
		assertArrayEquals(new int[]{15063, 15064, 15065}, l.seller.objects);
		assertEquals("Rake", l.seller.works);
		assertNull("the plugin's own list is not changed for it", GUIDE.thing("Weedy patch").works);
		for (String patch : new String[]{"Herbs (Miscellania)", "Flax (Miscellania)", "Weedy patch"})
		{
			assertEquals(patch, "Rake", GUIDE.thing(patch).option);
			assertEquals(patch, 3, GUIDE.thing(patch).objects.length);
		}
	}

	@Test
	public void aToolThatMustBeWornSaysWear()
	{
		String nettles = "{\"item\":\"Nettles\",\"quantity\":2,\"how\":\"gather\",\"from\":\"Nettles (scenery)\",\"tools\":[\"Gloves\"],\"worn\":true,\"hint\":\"Wear the gloves: without them you get no nettles and are stung.\"}";
		Line l = line(nettles);
		assertEquals("Pick 2 Nettles. Wear the Gloves.", l.text);
		assertTrue(l.uses.get(0).tool && l.uses.get(0).worn);
		assertTrue("any gloves are gloves", Arrays.stream(l.uses.get(0).ids).anyMatch(i -> i == LEATHER_GLOVES) && l.uses.get(0).ids.length > 5);
		assertTrue(l.seller.objects.length > 0);
		assertEquals("the same nettles under the other name of the item data", l.seller.objects.length, line(nettles.replace("Nettles (scenery)", "Nettles (for Nettles)")).seller.objects.length);
		Tracker t = new Tracker(route(nettles));
		Bag bag = new Bag();
		Shown s = Shown.of(t, bag, null);
		assertEquals(Arrays.asList("2 Nettles", "Gloves (wear)"), s.needs.stream().map(Shown.Need::label).collect(Collectors.toList()));
		assertEquals(Bag.Have.MISSING, s.needs.get(1).have);
		assertFalse(s.needs.get(1).wear);
		// In the bag is not enough.
		bag.carried(Collections.singletonMap(LEATHER_GLOVES, 1));
		Shown.Need gloves = Shown.of(t, bag, null).needs.get(1);
		assertTrue(gloves.wear);
		assertEquals("put it on", gloves.state(true));
		assertEquals("not the colour of something that is ready", Bag.Have.NOTED, gloves.look());
		assertFalse("the box is drawn again when they are put on", Shown.of(t, bag, null).same(s));
		bag.carried(Collections.emptyMap());
		bag.worn(Collections.singletonMap(LEATHER_GLOVES, 1));
		gloves = Shown.of(t, bag, null).needs.get(1);
		assertFalse(gloves.wear);
		assertEquals("wearing", gloves.state(true));
		assertEquals(Bag.Have.CARRIED, gloves.look());
		// A tool that is only carried is not asked to be worn.
		assertFalse(line("{\"item\":\"Oak logs\",\"how\":\"gather\",\"from\":\"Oak tree\",\"tools\":[\"Axe\"]}").uses.get(0).worn);
	}

	@Test
	public void fishingMiningAndShearingSayWhatWith()
	{
		Line l = line("{\"item\":\"Raw salmon\",\"quantity\":3,\"how\":\"gather\",\"from\":\"Rod Fishing spot (lure, bait)\",\"at\":[3239,3241,0],\"tools\":[\"Fly fishing rod\"],\"uses\":[{\"item\":\"Feather\",\"quantity\":3}],\"needs\":[\"30 Fishing\"]}");
		assertEquals("Fish 3 Raw salmon with the Fly fishing rod and the Feather. Needs 30 Fishing.", l.text);
		assertTrue(l.says);
		assertTrue("the spot is outlined: a fishing spot is a person to the game", l.seller.npcs.length > 5 && l.seller.objects.length == 0);
		assertNull("it has a menu option for each way to fish, so none is named", l.seller.option);
		assertEquals(Arrays.asList("Fly fishing rod", "Feather"), l.uses.stream().map(u -> u.name).collect(Collectors.toList()));
		assertEquals("the bait for all three", 3, l.uses.get(1).quantity);
		assertFalse(l.uses.get(1).tool);
		Tracker t = new Tracker(route("{\"item\":\"Raw salmon\",\"quantity\":3,\"how\":\"gather\",\"from\":\"Rod Fishing spot (lure, bait)\",\"tools\":[\"Fly fishing rod\"],\"uses\":[{\"item\":\"Feather\",\"quantity\":3}]}"));
		assertEquals(Arrays.asList("3 Raw salmon", "Fly fishing rod (tool)", "3 Feather"), Shown.of(t, new Bag(), null).needs.stream().map(Shown.Need::label).collect(Collectors.toList()));
		assertEquals("Fish Raw shrimps with the Small fishing net.", line("{\"item\":\"Raw shrimps\",\"how\":\"gather\",\"from\":\"Fishing spot (small net, bait)\",\"tools\":[\"Small fishing net\"]}").text);
		// A route from before the tools were known keeps its words, and the spot is outlined all the same.
		l = line("{\"item\":\"Raw salmon\",\"how\":\"gather\",\"from\":\"Rod Fishing spot (lure, bait)\",\"at\":[3239,3241,0]}");
		assertEquals("Get Raw salmon from Rod Fishing spot (lure, bait).", l.text);
		assertFalse(l.says);
		assertTrue(l.seller.npcs.length > 5);
		assertTrue(l.uses.isEmpty());
		// Sheep.
		l = line("{\"item\":\"Wool\",\"quantity\":2,\"how\":\"gather\",\"from\":\"Sheep\",\"tools\":[\"Shears\"]}");
		assertEquals("Shear the Sheep for 2 Wool with the Shears.", l.text);
		assertTrue(l.seller.npcs.length > 5);
		assertEquals("Get 2 Wool from Sheep.", line("{\"item\":\"Wool\",\"quantity\":2,\"how\":\"gather\",\"from\":\"Sheep\"}").text);
		// Rune essence: the rocks, under the name of the rock and under that of the mine in an older route.
		l = line("{\"item\":\"Rune essence\",\"quantity\":25,\"how\":\"gather\",\"from\":\"Rune Essence (rock)\",\"tools\":[\"Pickaxe\"]}");
		assertEquals("Mine 25 Rune essence. You need the Pickaxe.", l.text);
		assertTrue("any pickaxe is a pickaxe", l.uses.get(0).ids.length > 5 && Arrays.stream(l.uses.get(0).ids).anyMatch(i -> i == 1265));
		assertArrayEquals(new int[]{34773}, l.seller.objects);
		l = line("{\"item\":\"Pure essence\",\"quantity\":20,\"how\":\"gather\",\"from\":\"Rune essence mine\"}");
		assertEquals("Mine 20 Pure essence.", l.text);
		assertArrayEquals(new int[]{34773}, l.seller.objects);
		// The pickaxe that the route would buy for it: any pickaxe serves, so one in the bank is taken out and none is bought.
		Route r = route("{\"item\":\"Bronze pickaxe\",\"stock\":1,\"how\":\"shop\",\"from\":\"Bob's Brilliant Axes.\"}",
			"{\"item\":\"Rune essence\",\"quantity\":25,\"how\":\"gather\",\"from\":\"Rune Essence (rock)\",\"tools\":[\"Pickaxe\"]}", "{\"item\":\"Rake\",\"stock\":1,\"how\":\"shop\"}",
			"{\"item\":\"Weeds\",\"how\":\"gather\",\"from\":\"Weedy patch\",\"tools\":[\"Rake\"]}");
		Line buy = r.lines.get(0);
		assertTrue("a rune pickaxe serves as well", Arrays.stream(buy.has()).anyMatch(i -> i == 1275) && Arrays.stream(buy.has()).anyMatch(i -> i == 1265));
		Bag bag = new Bag();
		assertEquals(1, buy.toGet(bag.owned(buy.has()), bag.carried(buy.has())));
		bag.bank(Collections.singletonMap(1275, 1));
		assertEquals("nothing to buy", 0, buy.toGet(bag.owned(buy.has()), bag.carried(buy.has())));
		Tracker dig = new Tracker(r);
		dig.jump(1);
		Shown.Need pick = Shown.of(dig, bag, null).needs.get(1);
		assertEquals("Pickaxe (tool)", pick.label());
		assertEquals("the one in the bank is to take out, not missing", Bag.Have.BANK, pick.have);
		assertArrayEquals("a rake is a rake: nothing else serves", new int[]{5341}, r.lines.get(2).has());
		bag.bank(Collections.singletonMap(5341, 1));
		assertEquals(0, r.lines.get(2).toGet(bag.owned(r.lines.get(2).has()), bag.carried(r.lines.get(2).has())));
		dig.jump(3);
		assertEquals(Bag.Have.BANK, Shown.of(dig, bag, null).needs.get(1).have);
		// A tool with a name of its own is that item, and a name nobody knows has no numbers.
		assertArrayEquals(new int[]{311}, GUIDE.toolIds("Harpoon"));
		assertArrayEquals(new int[]{RAKE}, GUIDE.toolIds("Rake"));
		assertEquals(0, GUIDE.toolIds("Thing of nobody").length);
		assertEquals(0, GUIDE.toolIds(null).length);
	}
}
