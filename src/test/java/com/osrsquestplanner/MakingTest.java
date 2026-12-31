package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.Test;

/** How a thing is made, in plain words: which item on which, and what a patch, a crate or a bush is worked with. */
public class MakingTest
{
	private static final int WEEDS = 6055;
	private static final int POT = 1931;
	private static final int RAKE = 5341;
	private static final int KNIFE = 946;
	private static final int LOGS = 1511;
	private static final int FLAX = 1779;

	/** One stop in Lumbridge with these things to get before a step of a quest. */
	private static Route route(String... pickups)
	{
		String text = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":[{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3209,3214,1],\"pickups\":["
			+ String.join(",", pickups) + "],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]}]}";
		return Route.of(RouteFile.parse(GSON, text), GUIDE);
	}

	private static Line line(String pickup)
	{
		Line l = route(pickup).lines.get(0);
		assertEquals(Line.Kind.PICKUP, l.kind);
		return l;
	}

	private static String says(String pickup)
	{
		return line(pickup).text;
	}

	@Test
	public void twoThingsInTheHandAreUsedOnEachOther()
	{
		Line l = line("{\"item\":\"Pot of weeds\",\"how\":\"make\",\"uses\":[{\"item\":\"Weeds\"},{\"item\":\"Pot\"}]}");
		assertEquals("Make first", l.title);
		assertEquals("Use the Weeds on the Pot to make a Pot of weeds.", l.text);
		assertEquals(Making.Kind.USE, l.making.kind);
		assertTrue(l.making.numbered);
		assertEquals("first the weeds", 0, l.making.place(WEEDS));
		assertEquals("then the pot", 1, l.making.place(POT));
		assertEquals("nothing else gets a mark", -1, l.making.place(RAKE));
		assertNull("the line says it all: no second line", Goal.onTheSpot(l));
		// A tool and a material: the tool on the material.
		l = line("{\"item\":\"Arrow shaft\",\"quantity\":4,\"how\":\"make\",\"uses\":[{\"item\":\"Logs\"}],\"tools\":[\"Knife\"]}");
		assertEquals("Use the Knife on the Logs to make 4 Arrow shaft.", l.text);
		assertEquals(0, l.making.place(KNIFE));
		assertEquals(1, l.making.place(LOGS));
		// What the route says the pickup needs still follows.
		assertEquals("Use the Knife on the Logs to make an Arrow shaft. Needs 5 Fletching.",
			says("{\"item\":\"Arrow shaft\",\"how\":\"make\",\"uses\":[{\"item\":\"Logs\"}],\"tools\":[\"Knife\"],\"needs\":[\"5 Fletching\"]}"));
		// An older route that names neither: the item's own recipe.
		assertEquals("Use the Knife on the Lemon to make Lemon slices.", says("{\"item\":\"Lemon slices\",\"how\":\"make\"}"));
		assertEquals("Use the Redberries on the Pie shell to make an Uncooked berry pie.", says("{\"item\":\"Uncooked berry pie\",\"how\":\"make\"}"));
	}

	@Test
	public void atAPlaceTheThingIsUsedOnItOrTheMenuOptionIsNamed()
	{
		Line l = line("{\"item\":\"Bow string\",\"quantity\":4,\"how\":\"make\",\"from\":\"Spinning wheel\",\"at\":[3209,3213,1],\"uses\":[{\"item\":\"Flax\",\"quantity\":4}]}");
		assertEquals("Use the Flax on the Spinning wheel to make 4 Bow string.", l.text);
		assertEquals(Making.Kind.USE, l.making.kind);
		assertFalse("the wheel is no item: no first and second", l.making.numbered);
		assertEquals(0, l.making.place(FLAX));
		assertTrue("nothing more to say at the wheel", l.says);
		// A tool as well.
		assertEquals("Use the Flax on the Spinning wheel to make a Bow string. You also need the Knife.",
			says("{\"item\":\"Bow string\",\"how\":\"make\",\"from\":\"Spinning wheel\",\"uses\":[{\"item\":\"Flax\"}],\"tools\":[\"Knife\"]}"));
		// Two things at a furnace: which of them goes on it, or which option of its menu, nobody told us.
		l = line("{\"item\":\"Bronze bar\",\"how\":\"make\",\"from\":\"Furnace\",\"uses\":[{\"item\":\"Copper ore\"},{\"item\":\"Tin ore\"}]}");
		assertEquals("Make a Bronze bar at the Furnace. You need: Copper ore and Tin ore.", l.text);
		assertEquals(Making.Kind.NEED, l.making.kind);
		assertTrue("Smelt is not the option for glass or a ring: it is not named", l.says);
		// With nothing known but the place, the option of its menu is still said on the way.
		Line bare = line("{\"item\":\"Feather\",\"how\":\"make\",\"from\":\"Furnace\",\"at\":[3225,3255,0]}");
		assertEquals("Make a Feather at the Furnace.", bare.text);
		assertFalse(bare.says);
		assertTrue("both are outlined, without a number", l.making.place(GUIDE.itemIds("Tin ore")[0]) >= 0 && !l.making.numbered);
		// A person, from the item's recipe at that place: the amounts for the whole pickup.
		assertEquals(Making.Kind.OPTION, line("{\"item\":\"Red dye\",\"how\":\"make\",\"from\":\"Aggie\"}").making.kind);
		assertEquals("Talk to Aggie to make 2 Red dye. You need: 6 Redberries and 10 Coins.", says("{\"item\":\"Red dye\",\"quantity\":2,\"how\":\"make\",\"from\":\"Aggie\"}"));
		// A place the plugin knows nothing about: as the route has it.
		l = line("{\"item\":\"Leather\",\"how\":\"make\",\"from\":\"Shed of nobody\",\"uses\":[{\"item\":\"Cowhide\"}]}");
		assertEquals("Make Leather at: Shed of nobody. You need: Cowhide.", l.text);
		assertEquals(Making.Kind.NEED, l.making.kind);
	}

	@Test
	public void anOrderIsNeverMadeUp()
	{
		Line l = line("{\"item\":\"Leather gloves\",\"how\":\"make\",\"uses\":[{\"item\":\"Leather\"},{\"item\":\"Thread\"}],\"tools\":[\"Needle\"]}");
		assertEquals("Make Leather gloves. You need: Leather, Thread and Needle.", l.text);
		assertEquals(Making.Kind.NEED, l.making.kind);
		assertFalse(l.making.numbered);
		assertTrue("all three are outlined", l.making.place(GUIDE.itemIds("Needle")[0]) >= 0 && l.making.place(GUIDE.itemIds("Thread")[0]) >= 0);
		// A spell: which one, the recipe does not say.
		assertEquals("Make a Bow string. You need: 5 Flax, 2 Nature rune, Astral rune and 5 Air rune.",
			says("{\"item\":\"Bow string\",\"how\":\"make\",\"uses\":[{\"item\":\"Flax\",\"quantity\":5},{\"item\":\"Nature rune\",\"quantity\":2},{\"item\":\"Astral rune\"},{\"item\":\"Air rune\",\"quantity\":5}]}"));
		// One thing alone, and nothing known at all.
		assertEquals("Make a Feather. You need: Rope.", says("{\"item\":\"Feather\",\"how\":\"make\",\"uses\":[{\"item\":\"Rope\"}]}"));
		l = line("{\"item\":\"Feather\",\"how\":\"make\"}");
		assertEquals("Make a Feather.", l.text);
		assertEquals("Make it here. Press Done when you have it.", Goal.onTheSpot(l));
	}

	@Test
	public void oneWayOfSeveralStaysAnExample()
	{
		Line l = line("{\"item\":\"Soft clay\",\"how\":\"make\"}");
		assertTrue(l.guess);
		assertEquals("For example: use the Clay on the Bucket of water to make Soft clay.", l.text);
		// Not asked for in the list: nobody knows which way it will be.
		Tracker t = new Tracker(route("{\"item\":\"Soft clay\",\"how\":\"make\"}"));
		Shown s = Shown.of(t, new Bag(), null);
		assertEquals(Collections.singletonList("Soft clay"), s.needs.stream().map(n -> n.name).collect(Collectors.toList()));
		assertSame("the outline in the inventory is dashed for it", l.guess, ItemsOverlay.made(s).guess);
	}

	@Test
	public void aChainIsOneLineForEachHalfProductInOrder()
	{
		Route r = route("{\"item\":\"Arrow shaft\",\"quantity\":15,\"how\":\"make\",\"uses\":[{\"item\":\"Logs\"}],\"tools\":[\"Knife\"]}",
			"{\"item\":\"Headless arrow\",\"quantity\":15,\"how\":\"make\",\"uses\":[{\"item\":\"Arrow shaft\",\"quantity\":15},{\"item\":\"Feather\",\"quantity\":15}]}");
		assertEquals("Use the Knife on the Logs to make 15 Arrow shaft.", r.lines.get(0).text);
		assertEquals("Use the Arrow shaft on the Feather to make 15 Headless arrow.", r.lines.get(1).text);
		assertEquals(Line.Kind.STEP, r.lines.get(2).kind);
	}

	@Test
	public void theBoxAndTheInventoryFollowTheLine()
	{
		Route r = route("{\"item\":\"Pot of weeds\",\"how\":\"make\",\"quests\":[\"Rune Mysteries\"],\"uses\":[{\"item\":\"Weeds\"},{\"item\":\"Pot\"}]}");
		Tracker t = new Tracker(r);
		Bag bag = new Bag();
		bag.carried(Collections.singletonMap(WEEDS, 1));
		Shown s = Shown.of(t, bag, null);
		assertEquals("Make first", s.title);
		assertEquals("for a quest, with or without Quest Helper, the line is the same", "Use the Weeds on the Pot to make a Pot of weeds.", s.words());
		assertEquals(Arrays.asList("Pot of weeds", "Weeds", "Pot"), s.needs.stream().map(Shown.Need::label).collect(Collectors.toList()));
		assertEquals(Arrays.asList(Bag.Have.MISSING, Bag.Have.CARRIED, Bag.Have.MISSING), s.needs.stream().map(n -> n.have).collect(Collectors.toList()));
		Line made = ItemsOverlay.made(s);
		assertSame(r.lines.get(0), made);
		assertEquals(0, made.making.place(WEEDS));
		assertEquals(1, made.making.place(POT));
		// On a step, nothing of this.
		t.jump(1);
		assertNull(ItemsOverlay.made(Shown.of(t, bag, null)));
	}

	@Test
	public void aPatchIsRakedWithARake()
	{
		Line l = line("{\"item\":\"Weeds\",\"quantity\":3,\"how\":\"gather\",\"from\":\"Herbs (Miscellania)\",\"at\":[2527,3849,0]}");
		assertEquals("Get first", l.title);
		assertEquals("Rake the patch for 3 Weeds. You need the Rake.", l.text);
		assertTrue(l.says);
		assertNotNull("the patch is what gets the outline", l.seller);
		assertTrue(Arrays.stream(l.seller.objects).anyMatch(o -> o == 15080));
		assertEquals("Rake", l.seller.option);
		assertTrue("no monster to kill", l.prey.isEmpty());
		assertNull(l.making);
		assertEquals(1, l.uses.size());
		assertTrue(l.uses.get(0).tool);
		assertArrayEquals(new int[]{RAKE}, l.uses.get(0).ids);
		// The rake in the list, with where it is.
		Tracker t = new Tracker(route("{\"item\":\"Weeds\",\"quantity\":3,\"how\":\"gather\",\"from\":\"Herbs (Miscellania)\",\"at\":[2527,3849,0]}"));
		Bag bag = new Bag();
		assertEquals(Arrays.asList(Bag.Have.MISSING, Bag.Have.MISSING), Shown.of(t, bag, null).needs.stream().map(n -> n.have).collect(Collectors.toList()));
		bag.bank(Collections.singletonMap(RAKE, 1));
		Shown s = Shown.of(t, bag, null);
		assertEquals(Arrays.asList("3 Weeds", "Rake (tool)"), s.needs.stream().map(Shown.Need::label).collect(Collectors.toList()));
		assertEquals(Bag.Have.BANK, s.needs.get(1).have);
		bag.carried(Collections.singletonMap(RAKE, 1));
		assertEquals(Bag.Have.CARRIED, Shown.of(t, bag, null).needs.get(1).have);
		// The route names the rake itself: not twice. And a patch that is listed as a "drop", or that the plugin does not know.
		l = line("{\"item\":\"Weeds\",\"how\":\"drop\",\"from\":\"Weedy patch\",\"tools\":[\"Rake\"]}");
		assertEquals("Rake the patch for Weeds. You need the Rake.", l.text);
		assertEquals(1, l.uses.size());
		assertTrue(Arrays.stream(l.seller.objects).anyMatch(o -> o == 15063));
		assertTrue(l.prey.isEmpty());
		l = line("{\"item\":\"Weeds\",\"how\":\"gather\",\"from\":\"Some patch of ours\"}");
		assertEquals("Rake the patch for Weeds. You need the Rake.", l.text);
		assertEquals("no numbers for it: a patch that can be raked is known by its menu", "Rake", l.seller.works);
		assertEquals(0, l.seller.objects.length);
		assertNull("said in the line: no second line", Goal.onTheSpot(l));
		// Weeds bought or found on the ground take no rake.
		assertTrue(line("{\"item\":\"Weeds\",\"how\":\"spawn\",\"at\":[3200,3200,0]}").uses.isEmpty());
	}

	@Test
	public void aCrateIsSearchedAndABushIsPickedFrom()
	{
		Line l = line("{\"item\":\"Goblin mail\",\"quantity\":2,\"how\":\"drop\",\"from\":\"Crate (Goblin Temple)\"}");
		assertEquals("Search the Crate for 2 Goblin mail.", l.text);
		assertArrayEquals(new int[]{43086}, l.seller.objects);
		assertTrue("a crate is no monster", l.prey.isEmpty());
		assertTrue(l.says);
		assertEquals("Pick Cadava berries from the Cadava bush.", says("{\"item\":\"Cadava berries\",\"how\":\"drop\",\"from\":\"Cadava bush (wild)\"}"));
		assertEquals("Pick 5 Flax.", says("{\"item\":\"Flax\",\"quantity\":5,\"how\":\"gather\",\"from\":\"Flax\"}"));
		assertEquals("Chop down the Oak tree for 6 Oak logs. You need the Bronze axe.", says("{\"item\":\"Oak logs\",\"quantity\":6,\"how\":\"gather\",\"from\":\"Oak tree\",\"tools\":[\"Bronze axe\"]}"));
		// A monster stays a monster, and what the plugin does not know stays as the route has it.
		l = line("{\"item\":\"Feather\",\"how\":\"drop\",\"from\":\"Chicken\"}");
		assertEquals("Get Feather, dropped by Chicken.", l.text);
		assertFalse(l.prey.isEmpty());
		assertNull(l.seller);
		assertEquals("Get Feather from Nowhere at all.", says("{\"item\":\"Feather\",\"how\":\"gather\",\"from\":\"Nowhere at all\"}"));
	}

	@Test
	public void aNameReadsAsAThing()
	{
		assertEquals("a Pot of weeds", Making.what("Pot of weeds", 1));
		assertEquals("an Arrow shaft", Making.what("Arrow shaft", 1));
		assertEquals("4 Bow string", Making.what("Bow string", 4));
		assertEquals("Weeds", Making.what("Weeds", 1));
		assertEquals("Soft clay", Making.what("Soft clay", 1));
		assertEquals("a Guam potion (unf)", Making.what("Guam potion (unf)", 1));
		assertEquals("Furnace", Making.plain("Furnace (Elemental Workshop)"));
	}

	/** The whole test route and every recipe of the plugin: how many say which item to use on which. Printed, since both change. */
	@Test
	public void theTestRouteAndTheRecipes() throws Exception
	{
		String text = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("demo/test-route.txt")), java.nio.charset.StandardCharsets.UTF_8);
		Route r = Route.of(RouteFile.parse(GSON, text.trim()), GUIDE);
		Map<String, Integer> n = new TreeMap<>();
		TreeSet<String> lines = new TreeSet<>();
		for (Line l : r.lines)
		{
			if (l.kind != Line.Kind.PICKUP)
			{
				continue;
			}
			if (l.making != null)
			{
				n.merge("make lines", 1, Integer::sum);
				n.merge("make " + kind(l.making, l.from) + (l.guess ? ", as an example" : ""), 1, Integer::sum);
				assertTrue(l.text, l.text.startsWith("Use the ") || l.text.startsWith("Choose ") || l.text.startsWith("Talk to ") || l.text.startsWith("Make ") || l.text.startsWith("For example: "));
				lines.add("MAKE " + l.making.kind + " " + l.text);
			}
			else if (l.gather || !l.uses.isEmpty() || (l.seller != null && l.prey.isEmpty() && !l.title.equals("Buy first")))
			{
				n.merge("gathered or out of a thing", 1, Integer::sum);
				n.merge(l.says ? "says what to do with the thing" : l.seller != null ? "thing or person known, no sentence" : "as the route has it", 1, Integer::sum);
				n.merge(l.uses.isEmpty() ? "no tool named" : "tool named", 1, Integer::sum);
				lines.add("GET " + l.text);
			}
		}
		System.out.println("MAKING, test route: " + n);
		lines.forEach(x -> System.out.println("MAKING LINE " + x));
		Map<String, Integer> all = new TreeMap<>();
		for (String item : GUIDE.made())
		{
			for (Guide.Make way : GUIDE.ways(item, null, true))
			{
				List<Line.Use> uses = new ArrayList<>();
				way.uses.forEach(u -> uses.add(new Line.Use(u.item, GUIDE.itemIds(u.item), u.quantity, false)));
				way.tools.forEach(tool -> uses.add(new Line.Use(tool, GUIDE.itemIds(tool), 1, true)));
				Making m = Making.of(item, 1, uses, way.at == null ? "" : way.at, GUIDE.station(way.at), false);
				all.merge("ways", 1, Integer::sum);
				all.merge(kind(m, way.at == null ? "" : way.at), 1, Integer::sum);
			}
		}
		System.out.println("MAKING, recipes of the plugin: " + GUIDE.made().size() + " items " + all);
		assertTrue(n.getOrDefault("make lines", 0) > 100);
	}

	private static String kind(Making m, String from)
	{
		return m.kind == Making.Kind.USE ? (from.isEmpty() ? "use A on B" : "use A on a thing there") : m.kind == Making.Kind.OPTION ? "menu option" : "only what it takes";
	}
}
