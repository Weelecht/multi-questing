package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Test;
import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * What is made and what is worn: someone who has the product of a step needs neither that step nor its materials, and something to wear
 * says "wearing" or "put it on". The first tests follow the start of Song of the Elves as a player met it on 30 December 2026: the
 * Ardougne knight disguise was made and worn, and the plugin went on asking for the steel full helm, the dyes and the silk.
 */
public class MadeTest
{
	static final int STEEL_HELM = 1157;
	static final int STEEL_BODY = 1119;
	static final int STEEL_LEGS = 1069;
	static final int RED_DYE = 1763;
	static final int PURPLE_DYE = 1773;
	static final int SILK = 950;
	static final int HELM = 23785;
	static final int BODY = 23787;
	static final int TABARD = 23791;
	static final String SOTE = "Song of the Elves";
	static final String DISGUISE = "Ardougne knight disguise";

	private static final String HEAD = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":[";

	private static String take(String item)
	{
		return "{\"item\":\"" + item + "\",\"quantity\":1,\"stop\":1,\"quest\":\"" + SOTE + "\"}";
	}

	/**
	 * Stop 1, East Ardougne: a bank on the way in (the steel pieces, purple dye and silk are in the plan's list), red dye to buy, and
	 * steps 1 to 10 of Song of the Elves, which the route does in one go. Stop 2: another quest.
	 */
	private static final String ROUTE = HEAD
		+ "{\"n\":1,\"place\":\"East Ardougne\",\"at\":[2615,3332,0],\"bank\":true,\"banks\":[{\"name\":\"Ardougne north bank\",\"at\":[2615,3332,0],\"when\":\"way\",\"take\":["
		+ take("Steel full helm") + "," + take("Steel platebody") + "," + take("Steel platelegs") + "," + take("Purple dye") + "," + take("Silk") + "]}],"
		+ "\"pickups\":[{\"item\":\"Red dye\",\"quantity\":1,\"stock\":1,\"how\":\"shop\",\"from\":\"Aggie\",\"at\":[2610,3330,0],\"quests\":[\"" + SOTE + "\"]}],"
		+ "\"visits\":[{\"quest\":\"" + SOTE + "\",\"steps\":\"1-10\"}]},"
		+ "{\"n\":2,\"place\":\"Wizards' Tower\",\"at\":[3104,3164,0],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]}]}";

	private final TestData.Game game = new TestData.Game();
	private final Bag bag = new Bag();
	private final Route route = Route.of(RouteFile.parse(GSON, ROUTE), GUIDE);
	private final Tracker tracker = new Tracker(route);

	private static int[] ids(int... ids)
	{
		return ids;
	}

	/** What the game shows: in the inventory, worn, and in the bank. The same for the plan (Facts) and for the lists (Bag). */
	private void have(int[] inventory, int[] worn, int[] bank)
	{
		have(game, bag, inventory, worn, bank);
	}

	private static void have(TestData.Game game, Bag bag, int[] inventory, int[] worn, int[] bank)
	{
		Map<Integer, Integer> c = new HashMap<>();
		Map<Integer, Integer> w = new HashMap<>();
		Map<Integer, Integer> b = new HashMap<>();
		game.bag.clear();
		game.worn.clear();
		for (int id : inventory)
		{
			c.merge(id, 1, Integer::sum);
			game.bag.merge(id, 1, Integer::sum);
		}
		for (int id : worn)
		{
			w.merge(id, 1, Integer::sum);
			game.bag.merge(id, 1, Integer::sum);
			game.worn.add(id);
		}
		for (int id : bank)
		{
			b.merge(id, 1, Integer::sum);
		}
		game.bank = b;
		bag.carried(c);
		bag.worn(w);
		bag.bank(b);
	}

	private static int line(Route r, String quest, int step)
	{
		for (int i = 0; i < r.lines.size(); i++)
		{
			Line l = r.lines.get(i);
			if (l.step != null && l.title.equals(quest) && l.step.n == step)
			{
				return i;
			}
		}
		throw new AssertionError(quest + " step " + step + " is not in the route");
	}

	/** The list of the box while Quest Helper guides the part that this step is in: "Bring:", one thing a line. */
	private static List<String> bring(Tracker t, Bag bag, String quest, int step)
	{
		t.standAt(line(t.route, quest, step));
		Shown s = Shown.of(t, bag, null, new Shown.Lead(true, null, false, null, false, null), null, false);
		assertNotNull("the part view: one list for the whole part", s.until);
		return s.needs.stream().map(n -> n.label() + ": " + n.state(true)).collect(Collectors.toList());
	}

	private List<String> bring()
	{
		return bring(tracker, bag, SOTE, 1);
	}

	private static List<String> rows(Needs n)
	{
		return n.rows.stream().map(r -> r.name).sorted().collect(Collectors.toList());
	}

	private static List<String> list(String... s)
	{
		return new ArrayList<>(java.util.Arrays.asList(s));
	}

	// Song of the Elves, step by step.

	@Test
	public void withTheMaterialsEveryOneOfThemIsAskedFor()
	{
		have(ids(STEEL_HELM, RED_DYE, PURPLE_DYE, SILK, STEEL_BODY, STEEL_LEGS), ids(), ids());
		assertEquals(list("Steel full helm: have", "Red dye: have", "Purple dye: have", "Silk: have", "Steel platebody: have",
			DISGUISE + ": wearing 0 of 3, put on the platelegs; helm and platebody in the quest"), bring());
		tracker.look(game);
		assertFalse("nothing is made yet", tracker.proven(route.lines.get(line(route, SOTE, 4)), game));
	}

	@Test
	public void theHelmTakesTheSteelFullHelmAndTheRedDyeOffEveryList()
	{
		// All of it waits in the bank: the bank visit lists the five things of the plan.
		have(ids(), ids(), ids(STEEL_HELM, PURPLE_DYE, SILK, STEEL_BODY, STEEL_LEGS));
		assertEquals(list("Purple dye", "Silk", "Steel full helm", "Steel platebody", "Steel platelegs"), rows(Needs.of(tracker, Needs.have(game), 0, null)));
		tracker.look(game);
		assertEquals("the red dye is still to buy", 1, tracker.toGet().size());

		// The helm is made: red dye on the steel full helm.
		have(ids(HELM), ids(), ids(PURPLE_DYE, SILK, STEEL_BODY, STEEL_LEGS));
		Needs made = Needs.of(tracker, Needs.have(game), 0, null);
		assertEquals("the list does not name the steel full helm any more", list("Ardougne knight helm", "Purple dye", "Silk", "Steel platebody", "Steel platelegs"), rows(made));
		assertEquals("the helm is with the player: four things to take out", 4, made.toTake(true).size());
		tracker.look(game);
		assertTrue("nothing is bought for a helm that is made", tracker.toGet().isEmpty());
		assertTrue("the step that makes it is behind the player", tracker.proven(route.lines.get(line(route, SOTE, 4)), game));
		assertFalse("and proves no other step", tracker.proven(route.lines.get(line(route, SOTE, 3)), game));
		assertFalse(tracker.proven(route.lines.get(line(route, SOTE, 5)), game));
		have(ids(HELM, PURPLE_DYE, SILK, STEEL_BODY, STEEL_LEGS), ids(), ids());
		assertEquals(list("Purple dye: have", "Silk: have", "Steel platebody: have", DISGUISE + ": wearing 0 of 3, put on the helm and platelegs; platebody in the quest"), bring());
	}

	@Test
	public void theTabardTakesTheDyeAndTheSilkOffAndIsItselfToBring()
	{
		have(ids(HELM, TABARD, STEEL_BODY, STEEL_LEGS), ids(), ids());
		assertEquals(list("Steel platebody: have", "Ardougne knight tabard: have", DISGUISE + ": wearing 0 of 3, put on the helm and platelegs; platebody in the quest"), bring());
		// A half product that was put into the bank is to take out again.
		have(ids(HELM, STEEL_BODY, STEEL_LEGS), ids(), ids(TABARD));
		assertTrue(bring().contains("Ardougne knight tabard: in bank"));
		assertTrue("the bank visit lists it", rows(Needs.of(tracker, Needs.have(game), 0, null)).contains("Ardougne knight tabard"));
	}

	@Test
	public void thePlatebodyProvesTheTabardThatWentIntoIt()
	{
		have(ids(HELM, BODY, STEEL_LEGS), ids(), ids());
		for (int step : new int[]{4, 5, 6})
		{
			assertTrue("step " + step, tracker.proven(route.lines.get(line(route, SOTE, step)), game));
		}
		assertEquals("nothing but the disguise is left on the list", list(DISGUISE + ": put it on"), bring());
		assertTrue("and nothing is left for the bank visit to take out", rows(Needs.of(tracker, Needs.have(game), 0, null)).stream().allMatch(r -> r.startsWith("Ardougne knight") || r.equals("Steel platelegs")));
	}

	@Test
	public void wornIsShownAsWorn()
	{
		have(ids(), ids(HELM, BODY, STEEL_LEGS), ids());
		assertEquals(list(DISGUISE + ": wearing"), bring());
		Shown s = Shown.of(tracker, bag, null, new Shown.Lead(true, null, false, null, false, null), null, false);
		assertEquals("green", Bag.Have.CARRIED, s.needs.get(0).look());
		Needs n = Needs.of(tracker, Needs.have(game), tracker.position(), null);
		assertTrue("nothing to take out, nothing missing", n.toTake(true).isEmpty() && n.missing().isEmpty());
	}

	@Test
	public void aPieceTakenOffComesBackAtOnce()
	{
		have(ids(), ids(HELM, BODY, STEEL_LEGS), ids());
		Shown before = Shown.of(tracker, bag, null, new Shown.Lead(true, null, false, null, false, null), null, false);
		have(ids(STEEL_LEGS), ids(HELM, BODY), ids());
		assertEquals(list(DISGUISE + ": wearing 2 of 3, put on the platelegs"), bring());
		Shown after = Shown.of(tracker, bag, null, new Shown.Lead(true, null, false, null, false, null), null, false);
		assertEquals("yellow", Bag.Have.NOTED, after.needs.get(0).look());
		assertFalse("the box is drawn again", after.same(before));
	}

	@Test
	public void inTheBankItSaysSoAndIsToTakeOut()
	{
		have(ids(), ids(), ids(HELM, BODY, STEEL_LEGS));
		assertEquals(list(DISGUISE + ": in bank"), bring());
		for (int step : new int[]{4, 5, 6})
		{
			assertTrue("made is made, wherever it lies", tracker.proven(route.lines.get(line(route, SOTE, step)), game));
		}
		Needs n = Needs.of(tracker, Needs.have(game), 0, null);
		assertEquals("the bank visit hands out the three pieces, and none of the materials", list("Ardougne knight helm", "Ardougne knight platebody", "Steel platelegs"), rows(n));
		assertEquals(3, n.toTake(true).size());
	}

	@Test
	public void inOurOwnStepViewTheWordsAreTheSame()
	{
		have(ids(STEEL_LEGS), ids(HELM, BODY), ids());
		tracker.standAt(line(route, SOTE, 7));
		Shown s = Shown.of(tracker, bag, null);
		assertNull("one step, in our own words", s.until);
		assertEquals(list(DISGUISE + ": wearing 2 of 3, put on the platelegs"), s.needs.stream().map(n -> n.label() + ": " + n.state(true)).collect(Collectors.toList()));
		// The step that makes the helm, for someone who has it: nothing to bring for it.
		tracker.standAt(line(route, SOTE, 4));
		assertTrue(Shown.of(tracker, bag, null).needs.isEmpty());
	}

	@Test
	public void whatWasMadeAndHandedInDoesNotBringItsMaterialsBack()
	{
		int four = line(route, SOTE, 4);
		// Ticked by hand, with nothing to show for it: the list of the part stays as it is, whatever our own count of the steps says.
		have(ids(), ids(), ids());
		tracker.standAt(four);
		tracker.done();
		assertTrue(bring().toString(), bring().contains("Steel full helm: missing") && bring().contains("Red dye: missing"));
		// The game showed the helm once. Later it is gone (handed in, or used for something the table does not know).
		have(ids(HELM), ids(), ids());
		tracker.look(game);
		have(ids(), ids(), ids());
		tracker.look(game);
		List<String> after = bring();
		assertFalse(after.toString(), after.stream().anyMatch(x -> x.startsWith("Steel full helm") || x.startsWith("Red dye")));
		assertTrue("what is still to make is still asked for", after.contains("Purple dye: missing") && after.contains("Steel platebody: missing"));
	}

	// A product made too early, or one from before the quest.

	@Test
	public void aProductFromBeforeTheQuestProvesItsOwnStepOnly()
	{
		have(ids(HELM), ids(), ids());
		tracker.look(game);
		tracker.catchUp(game, true, true);
		tracker.catchUp(game, true, true);
		assertEquals("the quest is not begun: the plan stays where it is", Tracker.Tick.OPEN, tracker.tick(line(route, SOTE, 1)));
		assertEquals(Tracker.Tick.OPEN, tracker.tick(line(route, SOTE, 3)));
		assertTrue("its own step is passed over", tracker.proven(route.lines.get(line(route, SOTE, 4)), game));
		assertTrue(tracker.todo(line(route, SOTE, 4)) > line(route, SOTE, 4));
		assertEquals("the first step is still the next thing to do after the bank", line(route, SOTE, 1), tracker.todo(line(route, SOTE, 1)));
	}

	@Test
	public void theHelmGoneAgainBringsItsStepBack()
	{
		have(ids(HELM), ids(), ids());
		tracker.look(game);
		int four = line(route, SOTE, 4);
		assertTrue(tracker.todo(four) > four);
		have(ids(), ids(), ids());
		tracker.look(game);
		assertEquals("dropped: to make again", four, tracker.todo(four));
	}

	// Two other disguises.

	@Test
	public void theDesertDisguiseOfTheFeud()
	{
		Route r = TestData.route(TestData.visit("The Feud", "1-4"));
		Tracker t = new Tracker(r);
		TestData.Game g = new TestData.Game();
		Bag b = new Bag();
		have(g, b, ids(4591, 4593), ids(), ids());
		List<String> with = bring(t, b, "The Feud", 1);
		assertTrue(with.toString(), with.contains("Kharidian headpiece: have") && with.contains("Fake beard: have"));
		have(g, b, ids(), ids(4611), ids());
		List<String> made = bring(t, b, "The Feud", 1);
		assertFalse(made.toString(), made.stream().anyMatch(x -> x.startsWith("Kharidian headpiece") || x.startsWith("Fake beard")));
		assertTrue("combining the two is behind the player", t.proven(r.lines.get(line(r, "The Feud", 2)), g));
		assertFalse(t.proven(r.lines.get(line(r, "The Feud", 1)), g));
	}

	@Test
	public void theMournerTrousersOfMourningsEnd()
	{
		String quest = "Mourning's End Part I";
		Route r = TestData.route(TestData.visit(quest, "12-16"));
		Tracker t = new Tracker(r);
		TestData.Game g = new TestData.Game();
		Bag b = new Bag();
		have(g, b, ids(6066, 948, 950, 950), ids(), ids());
		List<String> with = bring(t, b, quest, 12);
		assertTrue(with.toString(), with.contains("Bear fur: have") && with.contains("2 Silk: have"));
		// Mended and worn with the rest of the outfit.
		have(g, b, ids(), ids(1506, 6065, 6067, 6068, 6069, 6070), ids());
		assertEquals(list("Mourner gear: wearing"), bring(t, b, quest, 12));
		assertTrue(t.proven(r.lines.get(line(r, quest, 12)), g));
		// The gloves in the bank, the cloak in the inventory.
		have(g, b, ids(6070), ids(1506, 6065, 6067, 6069), ids(6068));
		assertEquals(list("Mourner gear: wearing 4 of 6, gloves in bank; put on the cloak"), bring(t, b, quest, 12));
	}

	// Amounts, and what stays as it was.

	@Test
	public void twoThingsFromTheSameMaterialAreCounted()
	{
		String dye = "{\"name\":\"Red dye\",\"quantity\":1,\"ids\":[" + RED_DYE + "]}";
		String file = "{\"format\":\"osrs-quest-planner-guide\",\"version\":1,\"quests\":[{\"name\":\"Made up\",\"steps\":["
			+ "{\"n\":1,\"text\":\"Dye a cape.\",\"items\":[" + dye + "],\"makes\":[{\"name\":\"Red cape\",\"ids\":[1007],\"from\":[" + dye + "]}]},"
			+ "{\"n\":2,\"text\":\"Dye a hat.\",\"items\":[" + dye + "],\"makes\":[{\"name\":\"Red hat\",\"ids\":[2910],\"from\":[" + dye + "]}]},"
			+ "{\"n\":3,\"text\":\"Dye another cape.\",\"items\":[" + dye + "],\"makes\":[{\"name\":\"Red cape\",\"ids\":[1007],\"from\":[" + dye + "]}]}]}]}";
		Guide guide = Guide.read(GSON, new java.io.StringReader(file));
		Route r = Route.of(RouteFile.parse(GSON, TestData.text(TestData.visit("Made up", "1-3"))), guide);
		TestData.Game g = new TestData.Game();
		g.bag.put(1007, 1);
		Made made = Made.of(r, Needs.have(g));
		Line one = r.lines.get(line(r, "Made up", 1));
		Line two = r.lines.get(line(r, "Made up", 2));
		Line three = r.lines.get(line(r, "Made up", 3));
		assertTrue("the first cape is made", made.proven(one));
		assertFalse("the hat is not", made.proven(two));
		assertFalse("one cape is one cape: the second is still to make", made.proven(three));
		assertTrue("one red dye is used up", made.items(one).isEmpty());
		assertEquals("the others are still to bring", 1, made.items(two).size());
		assertEquals(1, made.items(three).size());
		assertEquals(1, made.spent("Made up", ids(RED_DYE)));
		g.bag.put(1007, 2);
		g.bag.put(2910, 1);
		Made all = Made.of(r, Needs.have(g));
		assertTrue(all.proven(one) && all.proven(two) && all.proven(three));
		assertEquals("three dyes went into three things", 3, all.spent("Made up", ids(RED_DYE)));
	}

	@Test
	public void forSomeoneWhoHasNothingEveryListIsAsItWas()
	{
		Route all = Route.of(RouteFile.parse(GSON, TestData.everything()), GUIDE);
		TestData.Game g = new TestData.Game();
		g.bank = new HashMap<>();
		Made made = Made.of(all, Needs.have(g));
		int steps = 0;
		for (Line l : all.lines)
		{
			if (l.step == null)
			{
				continue;
			}
			steps++;
			assertFalse(l.title + " " + l.step.n, made.proven(l));
			List<Guide.Item> now = made.items(l);
			assertEquals(l.title + " " + l.step.n, l.step.items.size(), now.size());
			for (int i = 0; i < now.size(); i++)
			{
				assertTrue(l.title + " " + l.step.n, now.get(i) == l.step.items.get(i));
			}
		}
		assertTrue(steps > 6000);
	}

	@Test
	public void goblinMailCountsInEveryColour()
	{
		String quest = "Goblin Diplomacy";
		Route r = TestData.route(TestData.visit(quest, "1-8"));
		Tracker t = new Tracker(r);
		TestData.Game g = new TestData.Game();
		Bag b = new Bag();
		int[] mail = ids(288);
		have(g, b, ids(288, 288, 288), ids(), ids());
		assertEquals(3, Made.of(r, Needs.have(g)).withForms(quest, mail));
		// One dyed orange: still three mails, and the dyeing is not done.
		have(g, b, ids(288, 288, 286), ids(), ids());
		assertEquals(3, Made.of(r, Needs.have(g)).withForms(quest, mail));
		assertFalse("both colours are needed", t.proven(r.lines.get(line(r, quest, 6)), g));
		// Brown, orange and blue, one of them in the bank.
		have(g, b, ids(288, 286), ids(), ids(287));
		Made made = Made.of(r, Needs.have(g));
		assertEquals(3, made.withForms(quest, mail));
		assertEquals(1, made.withForms(quest, ids(286)));
		assertTrue(t.proven(r.lines.get(line(r, quest, 6)), g));
		assertEquals("two mails and the dye went into the colours", 2, made.spent(quest, mail));
		assertEquals(0, Made.NONE.withForms(quest, mail));
		assertEquals("a quest that is not in the route: what is there as it is", 1, made.withForms("No such quest", mail));
	}

	/**
	 * How many quests and steps make something, and how many of the lists get shorter for someone who has every such thing: in a route
	 * with every quest, and in the test route (demo/test-route.txt). Written to made.txt beside parts.txt.
	 */
	@Test
	public void counts() throws Exception
	{
		TestData.Game has = new TestData.Game();
		has.bank = new HashMap<>();
		Map<Integer, Integer> all = new HashMap<>();
		int makers = 0;
		int things = 0;
		int quests = 0;
		int wearSteps = 0;
		java.util.Set<String> sets = new java.util.TreeSet<>();
		for (Guide.Quest q : GUIDE.quests())
		{
			boolean any = false;
			for (Guide.Step s : q.all())
			{
				for (Guide.Product m : s.makes)
				{
					has.bag.merge(m.ids[0], m.quantity, Integer::sum);
					all.merge(m.ids[0], m.quantity, Integer::sum);
				}
				things += s.makes.size();
				makers += s.makes.isEmpty() ? 0 : 1;
				any |= !s.makes.isEmpty();
				wearSteps += s.items.stream().anyMatch(i -> i.wear) ? 1 : 0;
				s.items.stream().filter(i -> i.set != null).forEach(i -> sets.add(q.name + ": " + i.set));
			}
			quests += any ? 1 : 0;
		}
		Bag nothing = new Bag();
		Bag full = new Bag();
		full.carried(all);
		StringBuilder text = new StringBuilder(quests + " quests have " + makers + " steps that make something, " + things + " things in all. Steps that want something worn: " + wearSteps
			+ ". Things worn together, as one line: " + sets.size() + ".\n");
		int shorterInTest = 0;
		String[][] routes = {{"A route with every quest in one part", TestData.everything()},
			{"The test route", new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("demo/test-route.txt")), java.nio.charset.StandardCharsets.UTF_8).trim()}};
		for (String[] one : routes)
		{
			Route r = Route.of(RouteFile.parse(GSON, one[1]), GUIDE);
			Tracker t = new Tracker(r);
			Made made = Made.of(r, Needs.have(has));
			Shown.Lead lead = new Shown.Lead(true, null, false, null, false, null);
			int steps = 0;
			int proven = 0;
			int parts = 0;
			int shorter = 0;
			int pickups = 0;
			int needless = 0;
			int banks = 0;
			int bankShorter = 0;
			for (int i = 0; i < r.lines.size(); i++)
			{
				Line l = r.lines.get(i);
				if (l.kind == Line.Kind.PICKUP)
				{
					pickups++;
					needless += made.needless(l) ? 1 : 0;
				}
				if (l.kind == Line.Kind.BANK)
				{
					banks++;
					bankShorter += Needs.of(t, Needs.have(full), i, null).rows.size() < Needs.of(t, Needs.have(nothing), i, null).rows.size() ? 1 : 0;
				}
				if (l.step == null)
				{
					continue;
				}
				steps++;
				proven += made.proven(l) ? 1 : 0;
				if (r.startOfRun(i) == i)
				{
					parts++;
					t.standAt(i);
					java.util.function.Function<Bag, Long> asked = b -> Shown.of(t, b, null, lead, null, false).needs.stream().filter(n -> n.pieces.isEmpty()).count();
					shorter += asked.apply(full) < asked.apply(nothing) ? 1 : 0;
				}
			}
			text.append(one[0]).append(": ").append(steps).append(" steps of quests in ").append(parts).append(" parts. With every such thing in hand ").append(proven)
				.append(" steps are passed over, the list to bring gets shorter in ").append(shorter).append(" parts, ").append(needless).append(" of ").append(pickups)
				.append(" things to get are needless, and ").append(bankShorter).append(" of ").append(banks).append(" bank visits list less.\n");
			shorterInTest = shorter;
		}
		text.append(String.join("\n", sets)).append("\n");
		java.io.File out = new java.io.File(System.getProperty("pictures", "build/pictures")).getParentFile();
		out.mkdirs();
		java.nio.file.Files.write(new java.io.File(out, "made.txt").toPath(), text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
		assertTrue(text.toString(), makers >= 80 && things >= 90 && quests >= 55 && shorterInTest > 0 && sets.stream().noneMatch(s -> s.endsWith(": To wear")));
	}
}
