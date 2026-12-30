package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static com.osrsquestplanner.TestData.route;
import static com.osrsquestplanner.TestData.text;
import static com.osrsquestplanner.TestData.visit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Random;
import org.junit.Test;

/** Reading a route, and moving through it. */
public class RouteTest
{
	private static final int RUNE_MYSTERIES = 63;

	@Test
	public void saysWhatIsWrongWithTheText()
	{
		refuses("", "empty");
		refuses("hello", "does not hold a route");
		refuses("[1,2]", "does not hold a route");
		refuses("null", "does not hold a route");
		refuses("{\"format\":\"osrs-quest-planner-route\",\"version\":1}", "route-for-plugin.txt");
		refuses("{\"format\":\"osrs-quest-planner-route\",\"version\":3}", "newer version");
		refuses("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[]}", "no stops");
		String good = text(visit("Rune Mysteries", "1-4"));
		refuses(good.substring(0, good.length() - 9), "damaged");
		refuses(text(visit("Rune Mysteries", "4-1")), "range of steps");
		refuses(text(visit("Rune Mysteries", "1-2000000000")), "range of steps");
		refuses(text(visit("Rune Mysteries", "x")), "step number");
	}

	/** The route in the demo folder, for people without the planner: it loads, says that it is a test, and the plugin knows its steps. */
	@Test
	public void theTestRouteLoads() throws Exception
	{
		String text = new String(Files.readAllBytes(Paths.get("demo/test-route.txt")), StandardCharsets.UTF_8);
		RouteFile file = RouteFile.parse(GSON, text.trim());
		assertTrue(file.name, file.name.startsWith("TEST ROUTE (mock"));
		assertEquals("made with the quest steps in the plugin", GUIDE.stamp, file.guide);
		Route route = Route.of(file, GUIDE);
		assertEquals(file.stops.size(), route.stops());
		assertTrue("lines: " + route.lines.size(), route.lines.size() > 1000);
	}

	private static void refuses(String text, String words)
	{
		try
		{
			RouteFile.parse(GSON, text);
		}
		catch (IllegalArgumentException e)
		{
			assertTrue(e.getMessage(), e.getMessage().contains(words));
			return;
		}
		fail("read " + text);
	}

	/** Whatever the clipboard holds, the player gets a route or a sentence, never an error. */
	@Test
	public void damagedTextNeverBreaksIt()
	{
		String good = text(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1-5"));
		String signs = "{}[]\",:0-9";
		Random random = new Random(5);
		for (int i = 0; i < 20_000; i++)
		{
			StringBuilder b = new StringBuilder(good);
			for (int k = random.nextInt(4); k >= 0; k--)
			{
				int at = random.nextInt(b.length());
				switch (random.nextInt(3))
				{
					case 0:
						b.deleteCharAt(at);
						break;
					case 1:
						b.setCharAt(at, signs.charAt(random.nextInt(signs.length())));
						break;
					default:
						b.insert(at, good, 0, random.nextInt(20));
				}
			}
			try
			{
				Tracker t = new Tracker(Route.of(RouteFile.parse(GSON, b.toString()), GUIDE));
				t.advance(new TestData.Game());
				Shown.of(t, new Bag(), null);
			}
			catch (IllegalArgumentException e)
			{
				if (e.getMessage() == null)
				{
					throw new AssertionError("no words for " + b, e);
				}
			}
		}
	}

	@Test
	public void readsAVeryLongRoute()
	{
		String all = TestData.everything();
		long start = System.nanoTime();
		Route r = Route.of(RouteFile.parse(GSON, all), GUIDE);
		assertEquals(GUIDE.quests().size(), r.stops());
		assertTrue(r.lines.size() > 6000);
		assertNull(r.notice);
		Tracker t = new Tracker(r);
		TestData.Game game = new TestData.Game();
		GUIDE.quests().stream().filter(q -> q.id != null).forEach(q -> game.finished.add(q.id));
		t.advance(game);
		assertTrue(t.advance(game));
		String packed = Packed.pack(all);
		assertEquals(all, Packed.unpack(packed));
		assertTrue("saved size " + packed.length(), packed.length() < 60_000);
		assertTrue("took too long", System.nanoTime() - start < 5_000_000_000L);
	}

	@Test
	public void anUnknownStepShowsItsNumberAndNothingElse()
	{
		Route r = route(visit("No Such Quest", "3"), visit("Rune Mysteries", "99"));
		assertTrue(r.lines.get(0).text.startsWith("Step 3."));
		assertNull(r.lines.get(1).spot);
		assertTrue(r.notice.contains("2 of the steps"));
		assertTrue(r.lines.get(0).helpers.isEmpty());
	}

	@Test
	public void saysTheNextThingInFewWords()
	{
		assertEquals("Talk to the Guildmaster in the Champions' Guild", Next.brief("Talk to the Guildmaster in the Champions' Guild. Make sure you get the maze key."));
		assertEquals("Kill Gorad and take his tooth", Next.brief("Kill Gorad and take his tooth (be sure to have room (one slot) in your inventory)."));
		assertEquals("Use the spade on the pile of rocks to uncover a brazier", Next.brief("Use the spade on the pile of rocks to uncover a brazier, then use the chisel on it to obtain a fire orb."));
		// In the middle of a list, or of a sentence, dots say that there is more.
		assertTrue(Next.brief("Grab the 6 wooden planks, 10 coins, a hammer, all the steel weapons and nails, and fill your pouch.").endsWith("..."));
		assertTrue(Next.brief("Bucket of milk: use a bucket (found in the cellar) on a dairy cow in the Lumbridge cow field.").startsWith("Bucket of milk: use a bucket on"));
		assertEquals("Talk to Dr. Harlow", Next.brief("Talk to Dr. Harlow. He is drunk."));
		assertEquals("(near the swamp)", Next.brief("(near the swamp)"));
		for (Guide.Quest q : GUIDE.quests())
		{
			for (int n = 1; n <= q.steps(); n++)
			{
				Guide.Step s = q.step(n);
				String b = s == null ? "none" : Next.brief(s.text);
				assertTrue(q.name + " " + n + ": " + b, b.length() <= 60 && (!b.isEmpty() || s.text.trim().isEmpty()));
			}
		}
	}

	private static Next next(Tracker t, boolean helper, Guide.Step theirs)
	{
		return Shown.of(t, new Bag(), null, new Shown.Lead(helper, null, false, null, false, null), theirs).next;
	}

	/** Every orange warning is followed by the red part, and nothing dangerous comes without a warning. */
	@Test
	public void warnsOneStepBefore()
	{
		Tracker t = new Tracker(route(visit("Dragon Slayer I", "1-30"), visit("Priest in Peril", "1-20")));
		TestData.Game game = new TestData.Game();
		int warned = 0;
		for (Next n = next(t, false, null); n != null; n = next(t, false, null))
		{
			t.done();
			t.look(game);
			Shown s = Shown.of(t, new Bag(), null);
			assertEquals(s.text, n.danger, s.fight || !s.foes.isEmpty());
			warned += n.danger ? 1 : 0;
		}
		assertTrue(warned > 2);
	}

	@Test
	public void warnsBeforeTheJourney()
	{
		Tracker t = new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":["
			+ "{\"n\":1,\"place\":\"One\",\"at\":[3200,3200,0],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]},"
			+ "{\"n\":2,\"place\":\"Two\",\"at\":[3300,3300,0],\"travel\":\"a teleport\",\"visits\":[{\"quest\":\"Dragon Slayer I\",\"steps\":\"28\"}]}]}"), GUIDE));
		Next n = next(t, false, null);
		assertTrue(n.danger && n.fight);
		assertEquals("Go to Two: a teleport", n.way);
		assertTrue(n.action, n.action.startsWith("Dragon Slayer I: "));
		assertTrue(n.foes, n.foes.startsWith("Elvarg (level 83)"));
	}

	/**
	 * While Quest Helper guides: the monsters of the whole part are in the box from its first step on, and what comes next is always what
	 * comes after the part, whichever step of it Quest Helper shows.
	 */
	@Test
	public void warnsForAWholePartOfQuestHelper()
	{
		Tracker t = new Tracker(route(visit("Priest in Peril", "3-20"), visit("Rune Mysteries", "1")));
		int fight = 0;
		while (!Next.dangerous(t.route.lines.get(fight)))
		{
			fight++;
		}
		assertTrue(fight > 1);
		Next far = next(t, true, null);
		assertFalse(far.danger);
		assertTrue(far.action, far.action.startsWith("Rune Mysteries: "));
		Next bare = next(new Tracker(route(visit("Priest in Peril", "1-2"))), false, null);
		assertTrue(bare.danger && bare.fight);
		assertEquals("not twice that it is a fight", "", bare.action);
		Next near = next(t, true, t.route.lines.get(fight - 1).step);
		assertFalse("the same when Quest Helper is one step before the fight", near.danger);
		assertEquals(far.action, near.action);
		Shown part = Shown.of(t, new Bag(), null, new Shown.Lead(true, null, false, null, false, null), null);
		assertTrue("the fight of this part is in the box from the start", part.fight);
		assertTrue(part.foes.containsAll(t.route.lines.get(fight).step.foes));
	}

	/**
	 * While Quest Helper guides, the box is about the whole part of the quest. Our own count of the steps inside it changes nothing in it:
	 * not the number, not the items, not the monsters, not what comes next.
	 */
	@Test
	public void thePlanDoesNotChangeInsideAPart()
	{
		for (String[] part : new String[][]{visit("Dragon Slayer I", "6-28"), visit("Priest in Peril", "3-20"), visit("Pandemonium", "1-18"), visit("Cook's Assistant", "1-5")})
		{
			Tracker t = new Tracker(route(visit("Rune Mysteries", "1"), part, visit("Rune Mysteries", "2-3")));
			TestData.Game game = new TestData.Game();
			t.done();
			Shown.Lead lead = new Shown.Lead(true, part[0], true, null, false, null, false, null);
			Shown first = Shown.of(t, new Bag(), null, lead, null);
			assertNotNull(first.until);
			int end = t.route.endOfRun(t.position());
			while (t.position() < end - 1)
			{
				t.done();
				t.look(game);
				Shown s = Shown.of(t, new Bag(), null, lead, t.current().step);
				assertEquals(part[0], first.number, s.number);
				assertEquals(first.until, s.until);
				assertEquals(first.place, s.place);
				assertEquals(first.fight, s.fight);
				assertEquals(first.foes, s.foes);
				assertEquals(names(first.needs), names(s.needs));
				assertTrue(part[0] + " step " + t.current().step.n, first.next == null ? s.next == null : first.next.same(s.next));
			}
			assertEquals("2.1", first.number);
		}
	}

	/** A step of the route with made-up items in place of its own, so that the test does not depend on the quest data. */
	private static void give(Line l, String... items)
	{
		Guide.Step s = GSON.fromJson("{\"chat\":[],\"foes\":[],\"notes\":[],\"npcs\":[],\"objects\":[],\"take\":[]}", Guide.Step.class);
		s.n = l.step.n;
		s.text = l.step.text;
		s.items = java.util.Arrays.stream(items).map(i -> GSON.fromJson(i, Guide.Item.class)).collect(java.util.stream.Collectors.toList());
		l.step = s;
	}

	private static java.util.List<String> names(java.util.List<Shown.Need> needs)
	{
		return needs.stream().map(n -> n.name).collect(java.util.stream.Collectors.toList());
	}

	/**
	 * A saw that lies in the quest's own village is not something to bring. While Quest Helper guides we ask only for what has to be brought,
	 * for the whole part and for the stop after it. Our own steps name everything, but never call "missing" what the quest hands out.
	 */
	@Test
	public void asksOnlyForWhatTheQuestDoesNotHandOut()
	{
		Tracker t = new Tracker(route(visit("Rune Mysteries", "1-2"), visit("Cook's Assistant", "1-2")));
		give(t.route.lines.get(0), "{\"name\":\"Saw\",\"quantity\":1,\"ids\":[8794],\"here\":true}", "{\"name\":\"Steel bar\",\"quantity\":1,\"ids\":[2353]}");
		give(t.route.lines.get(1), "{\"name\":\"Nails\",\"quantity\":6,\"ids\":[4819],\"here\":true}");
		give(t.route.lines.get(2), "{\"name\":\"Rope\",\"quantity\":2,\"ids\":[954]}", "{\"name\":\"Crowbar\",\"quantity\":1,\"ids\":[31984],\"here\":true}");
		give(t.route.lines.get(3), "{\"name\":\"Egg\",\"quantity\":1,\"ids\":[1944]}");

		Shown ours = Shown.of(t, new Bag(), null);
		assertEquals(Shown.ITEMS, ours.itemsHeading());
		assertEquals(java.util.Arrays.asList("Saw", "Steel bar"), names(ours.needs));
		assertEquals(Shown.IN_QUEST, ours.needs.get(0).state(true));
		assertEquals("not shown as missing", Bag.Have.UNKNOWN, ours.needs.get(0).look());
		assertEquals("missing", ours.needs.get(1).state(true));
		assertEquals(Bag.Have.MISSING, ours.needs.get(1).look());
		assertNull("the next step only needs what the quest hands out", ours.next.items());

		Shown theirs = Shown.of(t, new Bag(), null, new Shown.Lead(true, "Rune Mysteries", false, null, false, null), null);
		assertEquals(Shown.BRING, theirs.itemsHeading());
		assertEquals("of the whole part, without the saw and the nails", java.util.Arrays.asList("Steel bar"), names(theirs.needs));
		assertTrue(theirs.next.stop);
		assertEquals("everything to bring for the next stop", "2 Rope, Egg", theirs.next.items());
	}

	/**
	 * The route gets a saw first, although it lies where the quest itself sends you: with Quest Helper as the guide that errand is left out,
	 * and what is got only to make such a thing as well. More than the quest hands out is still fetched, and our own steps fetch everything.
	 */
	@Test
	public void leavesToQuestHelperWhatTheQuestHandsOut()
	{
		String pickups = "{\"item\":\"Saw\",\"quantity\":1,\"stock\":1,\"how\":\"spawn\"},{\"item\":\"Bowl\",\"quantity\":1,\"how\":\"spawn\",\"parts\":[{\"item\":\"Bowl of water\",\"stock\":1}]},"
			+ "{\"item\":\"Bowl of water\",\"quantity\":1,\"how\":\"make\"},{\"item\":\"Plank\",\"quantity\":5,\"how\":\"shop\"},{\"item\":\"Egg\",\"quantity\":1,\"how\":\"spawn\"}";
		Tracker t = new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":["
			+ "{\"n\":1,\"place\":\"One\",\"at\":[3200,3200,0],\"pickups\":[" + pickups + "],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]}]}"), GUIDE));
		Line step = t.route.lines.get(t.route.lines.size() - 1);
		give(step, "{\"name\":\"Saw\",\"quantity\":1,\"ids\":" + java.util.Arrays.toString(GUIDE.itemIds("Saw")) + ",\"here\":true}", "{\"name\":\"Bowl of water\",\"quantity\":1,\"ids\":" + java.util.Arrays.toString(GUIDE.itemIds("Bowl of water")) + ",\"here\":true}",
			"{\"name\":\"Plank\",\"quantity\":2,\"ids\":" + java.util.Arrays.toString(GUIDE.itemIds("Plank")) + ",\"here\":true}", "{\"name\":\"Egg\",\"quantity\":1,\"ids\":" + java.util.Arrays.toString(GUIDE.itemIds("Egg")) + "}");
		t.route.findHandedOut();
		assertEquals("saw, bowl, bowl of water: yes. Five planks are more than the quest has, and the egg is to bring", java.util.Arrays.asList(true, true, true, false, false),
			t.route.lines.stream().filter(l -> l.kind == Line.Kind.PICKUP).map(l -> l.inQuest).collect(java.util.stream.Collectors.toList()));
		TestData.Game game = new TestData.Game();
		t.look(game);
		assertEquals("our own steps fetch everything", "Saw", t.current().item);
		t.guided(true);
		assertTrue(moves(t, game));
		assertEquals("with Quest Helper the route goes on to what has to be brought", "Plank", t.current().item);
		assertEquals("nothing is ticked for it", 0, t.count(Tracker.Tick.DONE));
		assertEquals(java.util.Arrays.asList("Egg", null), t.ahead(t.position(), 9).stream().map(l -> l.item).collect(java.util.stream.Collectors.toList()));
		t.guided(false);
		t.look(game);
		assertEquals("and comes back for it when the player switches to our own steps", 5, t.ahead(-1, 9).stream().filter(l -> l.kind == Line.Kind.PICKUP).count());
	}

	/** While Quest Helper guides, the signs on the maps are for the plan: where each later part of a quest begins, not every step in it. */
	@Test
	public void thePlanLeavesOutTheStepsInsideAQuest()
	{
		Tracker t = new Tracker(route(visit("Dragon Slayer I", "1-4"), visit("Cook's Assistant", "1-3"), visit("Dragon Slayer I", "5-6")));
		java.util.List<Line> plan = t.aheadParts(5);
		assertEquals(2, plan.size());
		assertEquals("Cook's Assistant", plan.get(0).title);
		assertEquals(1, plan.get(0).step.n);
		assertEquals("Dragon Slayer I", plan.get(1).title);
		assertEquals(5, plan.get(1).step.n);
		assertEquals("our own steps show each one", 5, t.ahead(t.position(), 5).size());
		assertEquals(2, t.ahead(t.position(), 5).get(0).step.n);
	}

	@Test
	public void saysInShortWhatASignOnTheMapIs()
	{
		Spot at = new Spot(3300, 3200, 0);
		Spot here = new Spot(3200, 3200, 0);
		Line down = made("Climb down the ladder (bring a light). It is dark there.", null, at);
		down.step.items = java.util.Arrays.asList(GSON.fromJson("{\"name\":\"Rope\",\"quantity\":2,\"ids\":[954]}", Guide.Item.class));
		java.util.TreeMap<Integer, Line> one = new java.util.TreeMap<>();
		one.put(2, down);
		String said = Hint.of(one, at, here).replaceAll("<col=[^>]*>|</col>", "");
		assertEquals("2. Climb down the ladder</br>Bring: 2 Rope</br>100 tiles east", said);
		down.step.items = java.util.Arrays.asList(GSON.fromJson("{\"name\":\"Rope\",\"quantity\":2,\"ids\":[954],\"here\":true}", Guide.Item.class));
		assertEquals("found there: nothing to bring", "2. Climb down the ladder</br>100 tiles east", Hint.of(one, at, here).replaceAll("<col=[^>]*>|</col>", ""));
		down.step.items = java.util.Arrays.asList(GSON.fromJson("{\"name\":\"Rope\",\"quantity\":2,\"ids\":[954]}", Guide.Item.class));
		Line egg = eggs(egg(2, 0), egg(1, 0)).route.lines.get(0);
		one.put(3, egg);
		said = Hint.of(one, new Spot(3300, 3200, 1, false, "tower", null), here).replaceAll("<col=[^>]*>|</col>", "");
		assertEquals("2. Climb down the ladder</br>3. Take 2 Egg</br>About here. 100 tiles east, on a floor above", said);
		assertFalse("before signing in", Hint.of(one, at, null).contains("tiles"));
	}

	private static String deed(String text, String npc)
	{
		Deed d = Deed.of(text, npc);
		return d == null ? "none" : d.kind + (d.passage ? " through" : "");
	}

	@Test
	public void readsWhatFinishesAStep()
	{
		assertEquals("TALK", deed("Talk to Tenzing.", "Tenzing"));
		assertEquals("TALK", deed("Go to the pub and talk to him again to give him 20 fish.", "Tenzing"));
		assertEquals("TALK", deed("Talk to Denulth, who will give you a certificate.", "Denulth"));
		assertEquals("another one at the end", "none", deed("Speak to Duffy and then talk to Gnosi.", "Duffy"));
		assertEquals("several", "none", deed("Talk to all 3 students again.", "Student"));
		assertEquals("several", "none", deed("Speak to Constantinius, Cozyac, Pavo and Xocotla.", "Constantinius"));
		assertEquals("GO", deed("Head to the exam centre just south of the digsite.", null));
		assertEquals("GO through", deed("Read the note, then climb down the trap door.", null));
		assertEquals("more to do there", "none", deed("Return to the shining pool and bury the corpse.", null));
		assertEquals("none", deed("Climb down the stairs and defeat the two mages.", null));
		assertEquals("none", deed("Once grown, give them to Elstan for the seeds.", "Elstan"));
		assertEquals("none", deed("Make sure to speak to them both.", null));
		Deed take = Deed.of("Search the gun locker and take a cannon barrel.", null);
		assertEquals(1, take.asks("Cannon barrel"));
		assertEquals("another item", 0, take.asks("Cannon"));
		assertEquals("another item", 0, Deed.of("Take a bucket of milk.", null).asks("Bucket"));
		assertEquals(2, Deed.of("Take 2 onions from the farm.", null).asks("Onion"));
		assertEquals("brings it somewhere", 0, Deed.of("Take the lumber order to the king.", null).asks("Lumber order"));
		assertEquals("how many?", 0, Deed.of("Collect feathers from the floor.", null).asks("Feather"));
		assertEquals(1, Deed.of("Use a rope on the tree.", null).asks("Rope"));
		assertEquals("not the thing it is used on", 0, Deed.of("Use the hammer on the rope bridge.", null).asks("Rope"));
	}

	private static Line made(String text, String npc, Spot spot)
	{
		Line l = new Line(Line.Kind.STEP, 0, 0, "Made up", text, spot, text);
		l.step = GSON.fromJson("{\"chat\":[],\"foes\":[]}", Guide.Step.class);
		l.step.npc = npc;
		return l;
	}

	private static Doing.Sight sight(int x, String speaker)
	{
		Doing.Sight s = new Doing.Sight();
		s.here = new Spot(x, 3200, 0);
		s.speaker = speaker;
		s.talking = speaker != null;
		return s;
	}

	/** Ticks of silence at one place. */
	private static String silence(Doing d, Line l, int x)
	{
		String why = null;
		for (int i = 0; i <= Doing.OVER; i++)
		{
			why = d.tick(l, null, sight(x, null));
		}
		return why;
	}

	@Test
	public void aTalkIsDoneWhenItEnds()
	{
		Line l = made("Talk to Martin.", "Martin", null);
		Doing d = new Doing();
		assertNull(silence(d, l, 3200));
		assertNull(d.tick(l, null, sight(3200, "Martin the Master Gardener")));
		assertNull("still talking", d.tick(l, null, sight(3200, "Me")));
		assertNotNull(silence(d, l, 3200));

		d.clear();
		silence(d, l, 3200);
		d.tick(l, null, sight(3200, "Someone else"));
		assertNull("another person", silence(d, l, 3200));

		d.tick(l, null, sight(3200, "Martin"));
		assertNull("walked away", silence(d, l, 3201));
		d.tick(l, null, sight(3201, "Martin"));
		assertNotNull("came back and heard it all", silence(d, l, 3201));

		d.clear();
		d.tick(l, null, sight(3200, null));
		d.tick(l, null, sight(3200, "Martin"));
		assertNotNull("taken somewhere else at the end", silence(d, l, 3900));
	}

	@Test
	public void oneTalkIsNotTwoSteps()
	{
		Line again = made("Talk to Martin again.", "Martin", null);
		Doing d = new Doing();
		assertNull(d.tick(again, null, sight(3200, "Martin")));
		assertNull("that was the step before", silence(d, again, 3200));
		d.tick(again, null, sight(3200, "Martin"));
		assertNotNull(silence(d, again, 3200));
	}

	@Test
	public void placesItemsAndTheQuestsNumber()
	{
		Doing d = new Doing();
		Line go = made("Go to the tower.", null, new Spot(3300, 3200, 0));
		assertNull(d.tick(go, null, sight(3290, null)));
		assertNotNull(d.tick(go, null, sight(3297, null)));
		Line about = made("Go to the tower.", null, new Spot(3300, 3200, 0, false, "tower", null));
		assertNull("only about there", d.tick(about, null, sight(3300, null)));
		assertNotNull("the next step is somewhere else, and you are there", d.tick(about, made("Pull the lever.", null, new Spot(3340, 3200, 0)), sight(3340, null)));

		Line down = made("Climb down the ladder.", null, new Spot(3300, 3200, 0));
		assertNull(d.tick(down, null, sight(3301, null)));
		assertNull("walked past", d.tick(down, null, sight(3303, null)));
		assertNotNull(d.tick(down, null, sight(9000, null)));

		Line take = made("Take 2 onions.", null, null);
		Doing.Sight s = sight(3200, null);
		s.carried = java.util.Collections.singletonMap("Onion", 1);
		assertNull(d.tick(take, null, s));
		s.carried = java.util.Collections.singletonMap("Onion", 2);
		assertNotNull(d.tick(take, null, s));

		Line use = made("Use a rope on the tree.", null, null);
		s = sight(3200, null);
		s.carried = java.util.Collections.singletonMap("Rope", 1);
		assertNull(d.tick(use, null, s));
		Doing.Sight gone = sight(3200, null);
		gone.puttingAway = true;
		assertNull("in the bank", d.tick(use, null, gone));
		assertNull(d.tick(use, null, s));
		assertNotNull(d.tick(use, null, sight(3200, null)));

		Line lever = made("Pull the lever.", null, new Spot(3200, 3200, 0));
		silence(d, lever, 3200);
		Doing.Sight more = sight(3200, null);
		more.number = 5;
		assertNotNull("the quest went on", d.tick(lever, null, more));
		silence(d, made("Pull the other lever.", null, new Spot(3400, 3200, 0)), 3200);
	}

	/** In a fight we never guess, and where the game says exactly when a step is over we wait for that. */
	@Test
	public void neverGuessesInAFight()
	{
		Line fight = made("Talk to Martin.", "Martin", null);
		fight.step.fight = true;
		assertNull(Deed.of(fight));
		Line sure = made("Talk to Martin.", "Martin", null);
		sure.step.done = 4;
		assertNull(Deed.of(sure));
		sure.step.later = true;
		assertNotNull(Deed.of(sure));
	}

	@Test
	public void followsQuestHelperForwardAndBack()
	{
		Tracker t = new Tracker(route(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1")));
		TestData.Game game = new TestData.Game();
		assertFalse(t.advance(game, 2, false));
		assertTrue(t.advance(game, 2, false));
		assertEquals(3, t.current().step.n);
		assertTrue("it is still at the second", t.putBack(1, game));
		assertEquals(2, t.current().step.n);
		for (int i = 0; i < 5; i++)
		{
			assertFalse("what we see is not enough any more", t.advance(game, 1, true));
		}
		assertFalse(t.advance(game, 2, false) && t.advance(game, 2, false) && t.current().step.n != 3);
		// A line that the player ticked stays ticked, and looking ahead is not undone.
		Tracker own = new Tracker(route(visit("Rune Mysteries", "1-4")));
		own.done();
		assertFalse(own.putBack(0, game));
		own.page(true);
		assertFalse(own.putBack(1, game));
		// Looking back at an open line: Quest Helper does not pull the player away from it.
		own.page(false);
		for (int i = 0; i < 5; i++)
		{
			assertFalse(own.advance(game, 3, false));
		}
	}

	private static final int EGG = 1944;

	/** Two stops, each with eggs to get and a step after them. */
	private static Tracker eggs(String first, String second)
	{
		return new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":["
			+ "{\"n\":1,\"place\":\"One\",\"at\":[3200,3200,0],\"pickups\":[" + first + "],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]},"
			+ "{\"n\":2,\"place\":\"Two\",\"at\":[3300,3300,0],\"pickups\":[" + second + "],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"2\"}]}]}"), GUIDE));
	}

	private static String egg(int quantity, int stock)
	{
		return "{\"item\":\"Egg\",\"quantity\":" + quantity + (stock > 0 ? ",\"stock\":" + stock : "") + ",\"how\":\"spawn\"}";
	}

	private static boolean moves(Tracker t, TestData.Game game)
	{
		t.look(game);
		return t.advance(game) | t.advance(game);
	}

	/** Something to get comes first: it is the goal, and Quest Helper is not asked for the quest until the player has it or goes on by hand. */
	@Test
	public void theGoalIsWhatIsStillToGet()
	{
		Tracker t = eggs(egg(1, 1), egg(1, 2));
		TestData.Game game = new TestData.Game();
		assertFalse(moves(t, game));
		assertEquals(Line.Kind.PICKUP, t.goal().kind);
		assertTrue("no quest for Quest Helper yet", t.helpers().isEmpty());
		game.bag.put(EGG, 1);
		assertTrue(moves(t, game));
		assertEquals(Line.Kind.STEP, t.goal().kind);
		assertEquals(java.util.Collections.singletonList("Rune Mysteries"), t.helpers());
		t.done();
		assertEquals("the second egg", Line.Kind.PICKUP, t.goal().kind);
		assertTrue(t.helpers().isEmpty());
		t.done();
		assertEquals("Done lets the player go on without it", java.util.Collections.singletonList("Rune Mysteries"), t.helpers());
	}

	@Test
	public void doesNotSendYouForWhatIsInTheBank()
	{
		Tracker t = eggs(egg(1, 5), egg(1, 6));
		TestData.Game game = new TestData.Game();
		game.bank = new java.util.HashMap<>();
		game.bank.put(EGG, 4);
		assertFalse("four of five is not enough, although only one has to be got", moves(t, game));
		game.bag.put(EGG, 1);
		assertTrue(moves(t, game));
		assertEquals(Line.Kind.STEP, t.current().kind);
		assertTrue("the second trip needs one more", t.ahead(t.position(), 9).stream().anyMatch(l -> l.kind == Line.Kind.PICKUP));
		game.bank.put(EGG, 9);
		t.look(game);
		assertTrue("not any more", t.ahead(t.position(), 9).stream().noneMatch(l -> l.kind == Line.Kind.PICKUP));
		assertEquals(Line.Kind.STEP, t.next().kind);
		game.bank.clear();
		t.look(game);
		assertEquals("it comes back when the eggs are gone", Line.Kind.PICKUP, t.next().kind);
		assertEquals("Take Egg", Next.of(t, new Bag(), false, null, java.util.Collections.emptyList()).action);
	}

	@Test
	public void gettingItCountsAlsoWhenTheBankIsUnknown()
	{
		Tracker t = eggs(egg(1, 5), egg(1, 6));
		TestData.Game game = new TestData.Game();
		assertFalse(moves(t, game));
		game.bank = new java.util.HashMap<>();
		game.bank.put(EGG, 3);
		assertFalse("opening the bank is not getting something", moves(t, game));
		game.bank.put(EGG, 1);
		game.bag.put(EGG, 2);
		assertFalse("nor is taking it out", moves(t, game));
		game.bag.put(EGG, 3);
		assertTrue("one more than there was", moves(t, game));
	}

	@Test
	public void anIngredientIsNotNeededWithTheFinishedThing()
	{
		Tracker t = eggs("{\"item\":\"Egg\",\"quantity\":1,\"stock\":1,\"parts\":[{\"item\":\"Bucket of milk\",\"stock\":1}]}", egg(1, 1));
		TestData.Game game = new TestData.Game();
		assertFalse(moves(t, game));
		game.bank = new java.util.HashMap<>();
		game.bank.put(GUIDE.itemIds("Bucket of milk")[0], 1);
		assertTrue(moves(t, game));
	}

	/** An older route does not say how many to own, and its amounts may leave out what is in the bank. */
	@Test
	public void anOlderRouteGoesByWhatYouCarry()
	{
		Tracker t = eggs(egg(2, 0), egg(1, 0));
		TestData.Game game = new TestData.Game();
		game.bank = new java.util.HashMap<>();
		game.bank.put(EGG, 50);
		assertFalse(moves(t, game));
		game.bag.put(EGG, 2);
		assertTrue(moves(t, game));
	}

	@Test
	public void saysWhereTheItemsAre()
	{
		int[] ids = {EGG};
		Bag bag = new Bag();
		assertEquals("not with you", new Shown.Need("Egg", 5, false, ids, bag).state(false));
		bag.carried(java.util.Collections.singletonMap(EGG, 2));
		assertEquals("2 of 5", new Shown.Need("Egg", 5, false, ids, bag).state(true));
		bag.bank(java.util.Collections.singletonMap(EGG, 3));
		assertEquals("in bank", new Shown.Need("Egg", 5, false, ids, bag).state(true));
		assertEquals("have", new Shown.Need("Egg", 2, false, ids, bag).state(true));
		bag.noted(java.util.Collections.singletonMap(EGG, 9));
		assertEquals("noted", new Shown.Need("Egg", 5, false, ids, bag).state(true));
		assertEquals("missing", new Shown.Need("Egg", 5, false, new int[]{1}, bag).state(true));
	}

	@Test
	public void theBankAsText()
	{
		java.util.Map<Integer, Integer> items = new java.util.HashMap<>();
		items.put(995, Integer.MAX_VALUE);
		items.put(EGG, 3);
		java.time.Instant at = java.time.Instant.ofEpochSecond(1_800_000_000L);
		String text = BankMemory.save(items, at, "one");
		assertEquals(items, BankMemory.read(text, "one").items);
		assertEquals(at, BankMemory.read(text, "one").at);
		assertNull("another character", BankMemory.read(text, "two"));
		assertTrue(BankMemory.read(BankMemory.save(new java.util.HashMap<>(), at, "one"), "one").items.isEmpty());
		for (String bad : new String[]{null, "", "1;x;y;z", text.replace(":3,", ":x,"), text.replace(":3,", "3,"), text.substring(2)})
		{
			assertNull(bad, BankMemory.read(bad, "one"));
		}
	}

	@Test
	public void movesOnWhenTheNumberSaysSoTwice()
	{
		Tracker t = new Tracker(route(visit("Rune Mysteries", "1-4")));
		TestData.Game game = new TestData.Game();
		assertFalse(t.advance(game));
		game.numbers.put(RUNE_MYSTERIES, 1);
		assertFalse("one tick is not enough", t.advance(game));
		game.numbers.put(RUNE_MYSTERIES, 0);
		assertFalse("it went back", t.advance(game));
		game.numbers.put(RUNE_MYSTERIES, 1);
		t.advance(game);
		assertTrue(t.advance(game));
		assertEquals(2, t.current().step.n);
		game.finished.add("RUNE_MYSTERIES");
		t.advance(game);
		assertTrue(t.advance(game));
		assertNull(t.current());
	}

	@Test
	public void stopsAtWhatTheGameCannotShow()
	{
		// Rune Mysteries is finished already, but the first line of Cook's Assistant is still open.
		Tracker t = new Tracker(route(visit("Cook's Assistant", "1-3"), visit("Rune Mysteries", "1-4")));
		TestData.Game game = new TestData.Game();
		game.finished.add("RUNE_MYSTERIES");
		for (int i = 0; i < 5; i++)
		{
			assertFalse(t.advance(game));
		}
		assertEquals(1, t.current().step.n);
	}

	@Test
	public void buttonsCanBeUndone()
	{
		Tracker t = new Tracker(route(visit("Rune Mysteries", "1-4")));
		t.done();
		t.skip();
		assertEquals(3, t.current().step.n);
		assertEquals(Tracker.Tick.SKIPPED, t.tick(1));
		t.undo();
		t.undo();
		assertEquals(1, t.current().step.n);
		assertEquals(4, t.count(Tracker.Tick.OPEN));
	}

	@Test
	public void goingBackIsNotUndoneByTheGame()
	{
		Tracker t = new Tracker(route(visit("Rune Mysteries", "1-4")));
		TestData.Game game = new TestData.Game();
		game.numbers.put(RUNE_MYSTERIES, 1);
		t.advance(game);
		t.advance(game);
		t.back();
		for (int i = 0; i < 5; i++)
		{
			assertFalse(t.advance(game));
			assertFalse(t.passRun());
		}
		assertEquals(1, t.current().step.n);
	}

	@Test
	public void nextTicksTheWholeVisitAndNothingAfterIt()
	{
		Tracker t = new Tracker(route(visit("Rune Mysteries", "1-2"), visit("Rune Mysteries", "3"), visit("Cook's Assistant", "1")));
		t.finishRun();
		assertEquals("Cook's Assistant", t.current().title);
		assertEquals(3, t.count(Tracker.Tick.DONE));
		t.undo();
		assertEquals(1, t.current().step.n);
	}

	@Test
	public void savesAndRestores()
	{
		Route r = route(visit("Rune Mysteries", "1-4"));
		Tracker t = new Tracker(r);
		t.done();
		t.skip();
		Tracker again = new Tracker(r);
		assertTrue(again.restore(t.save()));
		assertEquals(t.save(), again.save());
		assertEquals(3, again.current().step.n);
		String saved = t.save();
		Random random = new Random(6);
		for (int i = 0; i < 5_000; i++)
		{
			StringBuilder b = new StringBuilder(saved);
			b.setCharAt(random.nextInt(b.length()), (char) (32 + random.nextInt(95)));
			new Tracker(r).restore(b.toString());
		}
		assertFalse(again.restore(null));
		assertFalse(again.restore("1;9;0;;"));
		assertEquals(saved, again.save());
	}

	@Test
	public void aNewRouteKeepsTheTicks()
	{
		Tracker old = new Tracker(route(visit("Rune Mysteries", "1-4")));
		old.done();
		old.done();
		Tracker t = new Tracker(route(visit("Cook's Assistant", "1"), visit("Rune Mysteries", "1-4")));
		t.takeOver(old);
		assertEquals("Cook's Assistant", t.current().title);
		assertEquals(2, t.count(Tracker.Tick.DONE));
	}

	private static Route trips(String... stops)
	{
		return Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[" + String.join(",", stops) + "]}"), GUIDE);
	}

	private static Route from(String start, String... stops)
	{
		return Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2," + start + "\"stops\":[" + String.join(",", stops) + "]}"), GUIDE);
	}

	/** A new player sees where the route starts and the walk from there, until something at the first stop is done. */
	@Test
	public void theStartIsMarkedUntilTheFirstStopIsUnderWay()
	{
		String start = "\"start\":{\"place\":\"Falador\",\"at\":[2965,3380,0]},";
		Tracker t = new Tracker(from(start, trip(1, "1"), trip(2, "2-3")));
		Ahead a = Ahead.NOTHING.from(t);
		assertEquals(1, a.signs.size());
		assertEquals("The route starts here: Falador. First go to Lumbridge: Lumbridge Teleport.", a.signs.get(0).start);
		assertEquals(2965, a.signs.get(0).spot.x);
		assertEquals(1, a.legs.size());
		assertEquals(2965, a.legs.get(0).from.x);
		assertTrue(a.legs.get(0).to.same(t.current().spot != null ? t.current().spot : t.route.file.stops.get(0).spot()));
		t.done();
		assertTrue(Ahead.NOTHING.from(t).signs.isEmpty() && Ahead.NOTHING.from(t).legs.isEmpty());
		t.undo();
		assertEquals(1, Ahead.NOTHING.from(t).signs.size());
		// Looking ahead at a later stop is not about the start.
		t.jump(t.route.firstLine(1));
		assertTrue(Ahead.NOTHING.from(t).signs.isEmpty());
	}

	@Test
	public void aRouteWithoutAUsableStartStillWorks()
	{
		assertTrue(Ahead.NOTHING.from(new Tracker(from("", trip(1, "1")))).signs.isEmpty());
		assertTrue(Ahead.NOTHING.from(new Tracker(from("\"start\":{\"place\":\"X\",\"at\":[1]},", trip(1, "1")))).signs.isEmpty());
		assertEquals("a b", from("\"start\":{\"place\":\"a<b\",\"at\":[3222,3218]},", trip(1, "1")).file.start.place);
	}

	private static String trip(int n, String steps)
	{
		return "{\"n\":" + n + ",\"place\":\"Lumbridge\",\"at\":[3222,3218,0],\"travel\":\"Lumbridge Teleport\",\"pickups\":[{\"item\":\"Egg\",\"how\":\"spawn\",\"at\":[3230,3300,0]}],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"" + steps + "\"}]}";
	}

	/** An egg taken for one quest is not the egg for the next. */
	@Test
	public void aNewRouteDoesNotSkipAPickupOrAJourney()
	{
		Tracker old = new Tracker(trips(trip(1, "1"), trip(2, "2-3")));
		old.done();
		old.done();
		old.done();
		assertEquals(3, old.count(Tracker.Tick.DONE));
		Tracker later = new Tracker(trips(trip(1, "2-3")));
		later.takeOver(old);
		assertEquals("nothing here was done", 0, later.count(Tracker.Tick.DONE));
		Tracker again = new Tracker(trips(trip(1, "1"), trip(2, "2-3")));
		again.takeOver(old);
		assertEquals("the same route keeps all", 3, again.count(Tracker.Tick.DONE));
		assertEquals(3, again.position());
		Tracker longer = new Tracker(trips(trip(1, "1"), trip(2, "2-4")));
		longer.takeOver(old);
		assertEquals("a stop that is behind you stays so", 3, longer.position());
	}

	@Test
	public void refusesAStepNumberThatIsTooLarge()
	{
		for (String s : new String[]{"2147483647", "2147483646-2147483647", "0-2147483647", "100001"})
		{
			try
			{
				RouteFile.numbers(s, 50000);
				fail(s);
			}
			catch (IllegalArgumentException e)
			{
				assertTrue(e.getMessage().contains("damaged"));
			}
		}
		assertEquals(3, RouteFile.numbers("4-6", 50000).length);
	}

	/** Pickups, trainings and lines of text count towards the most a route may have, like numbered steps. */
	@Test
	public void refusesTooManyLinesOfAnyKind()
	{
		for (String[] kind : new String[][]{{"\"pickups\":[", "{}", "]"}, {"\"visits\":[{\"quest\":\"Q\",\"extra\":[", "{\"text\":\"a\"}", "]}]"}, {"\"visits\":[{\"quest\":\"Q\",\"train\":[", "{\"skill\":\"Magic\",\"level\":2}", "]}]"}})
		{
			StringBuilder many = new StringBuilder();
			for (int i = 0; i < 50_001; i++)
			{
				many.append(i == 0 ? "" : ",").append(kind[1]);
			}
			refuses("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"P\"," + kind[0] + many + kind[2] + "}]}", "too many steps");
		}
		// As many as a real route has are fine.
		assertEquals(2, Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"P\",\"pickups\":[{\"item\":\"Egg\"},{\"item\":\"Rope\"}]}]}"), GUIDE).lines.size());
	}

	@Test
	public void givingSomethingBackIsNotAWalk()
	{
		assertEquals(Deed.Kind.USE, Deed.of("Return the crystals to Islwyn.", null).kind);
		assertEquals(Deed.Kind.GO, Deed.of("Return to the castle.", null).kind);
		assertEquals(Deed.Kind.GO, Deed.of("Return upstairs.", null).kind);
	}
}
