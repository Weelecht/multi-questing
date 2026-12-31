package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Test;
import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The planner's bank visits as steps of their own, what they list, and the word ahead of time about what is not with the player. A made-up account. */
public class BankStepsTest
{
	static final int CLAY = 434;
	static final int COPPER = 436;
	static final int IRON = 440;
	static final int SPADE = 952;
	static final int LAW = 563;
	static final int BLUE = 1767;
	static final int ORANGE = 1769;
	static final int LOGS = 1511;
	static final int ROPE = 954;
	static final int BEAD = 1472;
	static final int WOOL = 1759;
	static final int FLAX = 1779;
	private static final Banks BANKS = Banks.load(GSON);

	private static final String HEAD = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":[";
	private static final String VARROCK_BANK = "\"bank\":true,\"banks\":[{\"name\":\"Varrock west bank\",\"at\":[3185,3437,0],\"when\":\"after\","
		+ "\"take\":[{\"item\":\"Ball of wool\",\"quantity\":20,\"stop\":5,\"quest\":\"Sheep Shearer\"}]}],";
	private static final String DRAYNOR_BANK = "\"bank\":true,\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\",\"take\":["
		+ "{\"item\":\"Clay\",\"quantity\":6,\"stop\":2,\"quest\":\"Doric's Quest\"},{\"item\":\"Copper ore\",\"quantity\":4,\"stop\":2,\"quest\":\"Doric's Quest\"},"
		+ "{\"item\":\"Iron ore\",\"quantity\":2,\"stop\":2,\"quest\":\"Doric's Quest\"},{\"item\":\"Spade\",\"stop\":3,\"quest\":\"Imp Catcher\",\"until\":4},"
		+ "{\"item\":\"Food\",\"quantity\":5,\"food\":true,\"loose\":true},{\"item\":\"Law rune\",\"quantity\":2,\"stop\":3,\"teleport\":true}],"
		+ "\"put\":[{\"item\":\"Logs\",\"quantity\":5},{\"item\":\"Rope\",\"quantity\":2,\"keep\":1}]}],";

	/**
	 * Stop 1 Draynor with its bank on the way in, 2 Doric's hut (6 clay, 4 copper ore, 2 iron ore), 3 the Wizards' Tower by teleport, with a
	 * yellow bead to get there, 4 Varrock (two dyes) with a bank before leaving, 5 a farm (20 balls of wool).
	 */
	static String route(String draynor, String varrock)
	{
		return HEAD
			+ "{\"n\":1,\"place\":\"Draynor\",\"at\":[3093,3243,0]," + draynor + "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]},"
			+ "{\"n\":2,\"place\":\"Doric's hut\",\"at\":[2952,3452,0],\"visits\":[{\"quest\":\"Doric's Quest\",\"steps\":\"1-2\"}]},"
			+ "{\"n\":3,\"place\":\"Wizards' Tower\",\"at\":[3104,3164,0],\"travel\":\"Lumbridge Teleport\",\"pickups\":[{\"item\":\"Yellow bead\",\"quantity\":1,\"how\":\"drop\",\"from\":\"Imp\",\"at\":[3100,3170,0]}],"
			+ "\"visits\":[{\"quest\":\"Imp Catcher\",\"steps\":\"1\"}]},"
			+ "{\"n\":4,\"place\":\"Varrock\",\"at\":[3185,3441,0]," + varrock + "\"visits\":[{\"quest\":\"Goblin Diplomacy\",\"steps\":\"6\"}]},"
			+ "{\"n\":5,\"place\":\"Farm\",\"at\":[3190,3273,0],\"visits\":[{\"quest\":\"Sheep Shearer\",\"steps\":\"8\"}]}]}";
	}

	static Route made()
	{
		return Route.of(RouteFile.parse(GSON, route(DRAYNOR_BANK, VARROCK_BANK)), GUIDE);
	}

	/** A game with the bank opened: pairs of item and amount. */
	private static TestData.Game game(int... bank)
	{
		TestData.Game g = new TestData.Game();
		g.bank = new HashMap<>();
		for (int i = 0; i + 1 < bank.length; i += 2)
		{
			g.bank.put(bank[i], bank[i + 1]);
		}
		return g;
	}

	private static TestData.Game full()
	{
		return game(CLAY, 6, COPPER, 4, IRON, 2, SPADE, 1, LAW, 2, BLUE, 1, ORANGE, 1);
	}

	/** Out of the bank and into the inventory, as the player does it. */
	private static void take(TestData.Game g, int id, int n)
	{
		g.bank.merge(id, -n, Integer::sum);
		g.bag.merge(id, n, Integer::sum);
	}

	private static Needs.Row row(Needs n, String name)
	{
		return n.rows.stream().filter(r -> r.name.equals(name)).findFirst().orElse(null);
	}

	private static List<String> texts(List<Needs.Say> says)
	{
		return says.stream().map(s -> s.text).collect(Collectors.toList());
	}

	private static List<Line.Kind> kinds(Route r, int stop)
	{
		return r.lines.subList(r.firstLine(stop), r.endLine(stop)).stream().map(l -> l.kind).collect(Collectors.toList());
	}

	// Point 1: each planned bank visit is a step of its own, at its place in the order, with the bank as its place.

	@Test
	public void aBankVisitIsAStepOfItsOwnWithTheBankAsItsPlace()
	{
		Route r = made();
		Line bank = r.lines.get(0);
		assertEquals("on the way in: before everything at the stop", Line.Kind.BANK, bank.kind);
		assertEquals("Bank", bank.title);
		assertEquals("Bank at Draynor: take 6 items, put away 2.", bank.text);
		assertTrue("the arrow, the maps and the path lead to the bank itself", bank.spot.exact && bank.spot.same(new Spot(3093, 3243, 0)));
		assertEquals(Line.Kind.STEP, r.lines.get(1).kind);
		Line last = r.lines.get(r.endLine(3) - 1);
		assertEquals("before leaving: after everything at the stop", Line.Kind.BANK, last.kind);
		assertEquals("Bank at Varrock west: take 1 item.", last.text);
		assertEquals(10, r.lines.size());
		assertTrue(r.bankSteps());
		assertTrue("a key of its own, so that its tick is kept", bank.key.startsWith("bank|Draynor|Draynor bank|way"));
		assertFalse("a route without them", TestData.route(TestData.visit("Rune Mysteries", "1")).bankSteps());
	}

	@Test
	public void theVisitStandsWhereThePlanPutsIt()
	{
		String stop = "{\"n\":1,\"place\":\"Draynor\",\"at\":[3093,3243,0],\"travel\":\"Draynor Teleport\",\"pickups\":[{\"item\":\"Rope\",\"quantity\":1,\"how\":\"shop\",\"from\":\"Shop\",\"at\":[3090,3250,0]},"
			+ "{\"item\":\"Spade\",\"quantity\":1,\"how\":\"spawn\",\"from\":\"Farm\",\"at\":[3095,3250,0]}],%s"
			+ "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"},{\"quest\":\"Doric's Quest\",\"steps\":\"1-2\"}]}]}";
		String bank = "\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],%s\"take\":[{\"item\":\"Clay\"}]}],";
		Line.Kind t = Line.Kind.TRAVEL;
		Line.Kind p = Line.Kind.PICKUP;
		Line.Kind s = Line.Kind.STEP;
		Line.Kind b = Line.Kind.BANK;
		String[] when = {"\"when\":\"way\",", "\"when\":\"pickups\",\"after\":\"Rope\",", "\"when\":\"steps\",", "\"when\":\"between\",\"visit\":1,", "\"when\":\"between\",\"visit\":1,\"step\":2,", "\"when\":\"after\",", ""};
		Line.Kind[][] order = {{t, b, p, p, s, s, s}, {t, p, b, p, s, s, s}, {t, p, p, b, s, s, s}, {t, p, p, s, b, s, s}, {t, p, p, s, s, b, s}, {t, p, p, s, s, s, b}, {t, b, p, p, s, s, s}};
		for (int i = 0; i < when.length; i++)
		{
			Route r = Route.of(RouteFile.parse(GSON, HEAD + String.format(stop, String.format(bank, when[i]))), GUIDE);
			assertEquals(when[i], java.util.Arrays.asList(order[i]), kinds(r, 0));
		}
		// Two visits at one stop keep the planner's order.
		String two = "\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\",\"take\":[{\"item\":\"Clay\"}]},{\"name\":\"Deposit box\",\"at\":[3090,3240,0],\"box\":true,\"when\":\"way\",\"put\":[{\"item\":\"Logs\"}],\"take\":[{\"item\":\"Clay\"}]}],";
		Route r = Route.of(RouteFile.parse(GSON, HEAD + String.format(stop, two)), GUIDE);
		assertEquals(java.util.Arrays.asList(t, b, b, p, p, s, s, s), kinds(r, 0));
		assertEquals("Draynor bank", r.lines.get(1).bank.name);
		assertTrue("a deposit box gives nothing out", r.lines.get(2).bank.box && r.lines.get(2).bank.take.isEmpty());
		assertEquals("Deposit box: put away 1 item.", r.lines.get(2).text);
		assertEquals("the lines of a stop are still counted from its first", 0, r.firstLine(0));
		assertEquals(8, r.endLine(0));
	}

	@Test
	public void theListSaysWhatToTakeWithAmountsAndWhatFor()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		Needs n = Needs.of(t, Needs.have(full()), 0, null);
		assertTrue(n.atBank);
		assertEquals("up to the next bank visit, at the end of stop 4", r.endLine(3) - 1, n.next);
		assertEquals(4, n.nextStop);
		assertEquals(8, n.rows.size());
		Needs.Row clay = row(n, "Clay");
		assertEquals(6, clay.quantity);
		assertEquals(Needs.State.BANK, clay.state);
		assertEquals(6, clay.toTake());
		assertEquals("for Doric's Quest, stop 2", clay.why);
		assertTrue(clay.plan);
		assertEquals("for Imp Catcher, stop 3", row(n, "Spade").why);
		assertEquals("teleport, stop 3", row(n, "Law rune").why);
		assertEquals("what a later step asks for and the plan did not list is taken too", "for Goblin Diplomacy, stop 4", row(n, "Blue dye").why);
		assertFalse(row(n, "Blue dye").plan);
		assertTrue("nobody can check \"Food\": it is listed, and never holds the step", row(n, "Food").soft);
		assertEquals("Bank at Draynor: take 7 items.", n.words());
		assertFalse(n.done());
		assertNull("picked up on the way before it is needed: not in the list", row(n, "Yellow bead"));
		assertNull("handed out by the quest itself: not in the list", row(n, "Air talisman"));
	}

	@Test
	public void theStepIsDoneWhenEverythingIsWithThePlayer()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		TestData.Game g = full();
		assertFalse(t.advance(g));
		assertFalse(t.advance(g));
		assertEquals("nothing taken yet: the bank step stays", 0, t.position());
		for (int id : new int[]{CLAY, COPPER, IRON, SPADE, LAW, BLUE, ORANGE})
		{
			take(g, id, g.bank.get(id));
			assertEquals("Bank at Draynor: take " + g.bank.values().stream().filter(x -> x > 0).count() + " more items.", id == ORANGE, Needs.of(t, Needs.have(g), 0, null).done());
		}
		// Worn counts as carried: Game counts what is worn in its bag.
		g.worn.add(SPADE);
		assertEquals("Bank at Draynor: all 7 items to take are with you.", Needs.of(t, Needs.have(g), 0, null).words());
		t.advance(g);
		assertTrue("the game shows it twice, then the route moves on", t.advance(g));
		assertEquals(1, t.position());
		assertEquals(Tracker.Tick.DONE, t.tick(0));
	}

	@Test
	public void whatTheBankDoesNotHaveIsNamedWithWhereTheRouteGetsIt()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		TestData.Game g = game(CLAY, 6, COPPER, 4, LAW, 2, BLUE, 1, ORANGE, 1, IRON, 1);
		Needs n = Needs.of(t, Needs.have(g), 0, null);
		assertEquals(Needs.State.MISSING, row(n, "Spade").state);
		assertEquals("The plan counted on your bank for it.", row(n, "Spade").gets);
		assertEquals("one of two is there", Needs.State.SHORT, row(n, "Iron ore").state);
		assertEquals(1, row(n, "Iron ore").toTake());
		List<String> box = texts(n.says(true, false));
		assertTrue(box.toString(), box.contains("Not in the bank either: 2 Iron ore (stop 2), Spade (stop 3). See the side panel."));
		List<String> panel = texts(n.says(true, true));
		assertTrue(panel.toString(), panel.contains("Not in the bank either: Spade (stop 3). The plan counted on your bank for it."));
		assertTrue(panel.toString(), panel.contains("You have 1 of 2 Iron ore (stop 2), with the bank. The plan counted on your bank for it."));
		for (int id : new int[]{CLAY, COPPER, IRON, LAW, BLUE, ORANGE})
		{
			take(g, id, g.bank.get(id));
		}
		n = Needs.of(t, Needs.have(g), 0, null);
		assertTrue("what the bank lacks never holds the step: it is done", n.done());
		// The bead: the route gets it on the way; once that line is ticked without the bead, it is missing, and the list says where it was got.
		t.jump(4);
		assertNull(row(Needs.of(t, Needs.have(g), 4, null), "Yellow bead"));
		t.toggle(5);
		Needs.Row bead = row(Needs.of(t, Needs.have(g), 4, null), "Yellow bead");
		assertEquals(Needs.State.MISSING, bead.state);
		assertEquals("The route got it at stop 3.", bead.gets);
	}

	@Test
	public void aVisitWhoseLinesAreAllBehindThePlayerDoesNotHoldTheRoute()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		// A route that is loaded again half-way: everything up to the bank of stop 4 is ticked, the bank was never opened.
		TestData.Game g = new TestData.Game();
		for (int i = 1; i < r.endLine(3) - 1; i++)
		{
			t.toggle(i);
		}
		assertEquals(0, t.position());
		assertTrue(Needs.of(t, Needs.have(g), 0, null).done());
		t.advance(g);
		assertTrue(t.advance(g));
		assertEquals("on to the bank that is still of use", r.endLine(3) - 1, t.position());
		assertFalse("the wool for the farm is still to take", Needs.of(t, Needs.have(g), t.position(), null).done());
	}

	@Test
	public void aBankThatWasNeverOpenedIsSaidSo()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		TestData.Game g = new TestData.Game();
		Needs n = Needs.of(t, Needs.have(g), 0, null);
		assertFalse(n.bankSeen);
		assertEquals("never assumed to be there", Needs.State.UNSEEN, row(n, "Clay").state);
		assertFalse(n.done());
		assertTrue(texts(n.says(true, false)).contains("Open the bank: what it holds is not known yet."));
		t.skip();
		n = Needs.of(t, Needs.have(g), t.position(), BANKS);
		assertEquals("Take before you go: 6 Clay (stop 2), 4 Copper ore (stop 2), 2 Iron ore (stop 2) and 3 more. Your bank was never opened: open it once.", texts(n.says(true, false)).get(0));
		// What is carried needs no bank to be known.
		g.bag.put(CLAY, 6);
		assertEquals(Needs.State.WITH, row(Needs.of(t, Needs.have(g), t.position(), BANKS), "Clay").state);
	}

	@Test
	public void whatToPutAwayIsListedAndHoldsTheStepUntilSomethingWent()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		TestData.Game g = full();
		for (int id : new int[]{CLAY, COPPER, IRON, SPADE, LAW, BLUE, ORANGE})
		{
			take(g, id, g.bank.get(id));
		}
		g.bag.put(LOGS, 5);
		g.bag.put(ROPE, 3);
		Needs n = Needs.of(t, Needs.have(g), 0, null);
		assertEquals(2, n.put.size());
		assertEquals("Bank at Draynor: all 7 items to take are with you, put away 2.", n.words());
		assertEquals("Put away: 5 Logs, 2 Rope.", texts(n.says(true, false)).get(0));
		assertFalse("nothing was put away yet", n.done());
		g.bag.put(LOGS, 0);
		g.bag.put(ROPE, 2);
		n = Needs.of(t, Needs.have(g), 0, null);
		assertEquals("one rope too many is still named", 1, n.put.size());
		assertTrue("but it does not hold the step: the plan may be wrong about what the player had", n.done());
		g.bag.put(ROPE, 1);
		assertTrue("the plan keeps one rope", Needs.of(t, Needs.have(g), 0, null).put.isEmpty());
		// Something that a coming step needs is never put away, whatever the plan says.
		g.bag.put(LOGS, 5);
		String needed = route(DRAYNOR_BANK.replace("{\"item\":\"Logs\",\"quantity\":5}", "{\"item\":\"Clay\",\"quantity\":6}"), VARROCK_BANK);
		Tracker other = new Tracker(Route.of(RouteFile.parse(GSON, needed), GUIDE));
		assertTrue(Needs.of(other, Needs.have(g), 0, null).put.isEmpty());
	}

	// Point 2: said ahead of time, from what the game shows, at least five stops ahead.

	@Test
	public void whatIsNotWithThePlayerIsSaidBeforeTheyLeaveTheBank()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		TestData.Game g = full();
		// The player skips the bank step and stands at the first step, eight lines before the dyes are used.
		t.skip();
		assertEquals(1, t.position());
		Needs n = Needs.of(t, Needs.have(g), 1, BANKS);
		assertFalse(n.atBank);
		List<Needs.Say> at = n.says(true, false);
		assertEquals("Take before you go: 6 Clay (stop 2), 4 Copper ore (stop 2), 2 Iron ore (stop 2) and 3 more.", at.get(0).text);
		assertEquals(Needs.Tone.TAKE, at.get(0).tone);
		assertEquals("the side panel names them all", "Take before you go: 6 Clay (stop 2), 4 Copper ore (stop 2), 2 Iron ore (stop 2), Spade (stop 3), Blue dye (stop 4), Orange dye (stop 4).", n.says(true, true).get(0).text);
		// Away from the bank the same is said more clearly, and it stays until it is solved.
		List<Needs.Say> away = n.says(false, false);
		assertEquals("Not with you: 6 Clay (stop 2), 4 Copper ore (stop 2), 2 Iron ore (stop 2) and 3 more. In the bank: go to a bank first.", away.get(0).text);
		assertEquals(Needs.Tone.LATE, away.get(0).tone);
		t.done();
		assertEquals("at Doric's hut it is still said", 2, t.position());
		assertEquals("Not with you: 6 Clay (stop 2), 4 Copper ore (stop 2), 2 Iron ore (stop 2) and 3 more. In the bank: go to a bank first.", Needs.of(t, Needs.have(g), 2, BANKS).says(false, false).get(0).text);
		for (int id : new int[]{CLAY, COPPER, IRON, SPADE, BLUE, ORANGE})
		{
			take(g, id, g.bank.get(id));
		}
		assertTrue("solved: nothing more to say", Needs.of(t, Needs.have(g), 2, BANKS).says(false, false).isEmpty());
		assertTrue(Needs.of(t, Needs.have(g), 2, BANKS).says(true, false).isEmpty());
	}

	@Test
	public void theTeleportItemsOfAPassedVisitAreLeftToTheTeleports()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		t.skip();
		Needs n = Needs.of(t, Needs.have(full()), 1, BANKS);
		assertNull("TeleportItems says whether the runes are there", row(n, "Law rune"));
		assertTrue(n.takes().stream().noneMatch(x -> x.name.equals("Law rune")));
		assertTrue("and at the bank step they are listed, but marked by the teleports alone", Needs.of(new Tracker(r), Needs.have(full()), 0, null).takes().stream().noneMatch(x -> x.name.equals("Law rune")));
		assertNotNull(row(Needs.of(new Tracker(r), Needs.have(full()), 0, null), "Law rune"));
	}

	@Test
	public void atLeastFiveStopsAreLookedAtAlsoPastTheNextBank()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		t.skip();
		TestData.Game g = full();
		Needs n = Needs.of(t, Needs.have(g), 1, BANKS);
		assertEquals(1, n.later.size());
		assertEquals("Balls of wool", n.later.get(0).name);
		assertEquals(Needs.State.MISSING, n.later.get(0).state);
		assertTrue(texts(n.says(true, true)).contains("For after the bank of stop 4: 20 Balls of wool (stop 5)."));
		assertTrue("the box keeps to what is needed before the next bank", texts(n.says(true, false)).stream().noneMatch(x -> x.contains("wool")));
		// At the bank of stop 4 itself the wool is in the list.
		Needs at = Needs.of(t, Needs.have(g), r.endLine(3) - 1, null);
		assertEquals("named as the plan names it", 20, row(at, "Ball of wool").quantity);
		assertEquals("no bank after it within sight", -1, at.next);
	}

	@Test
	public void whatIsUsedUpAlreadyIsNotAskedForAgain()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		TestData.Game g = game();
		// Doric has the ores: both his steps are ticked. Nothing of the plan's list for him is wanted any more.
		t.skip();
		t.done();
		t.done();
		t.done();
		assertEquals(4, t.position());
		Needs n = Needs.of(t, Needs.have(g), 4, BANKS);
		assertNull(row(n, "Clay"));
		assertNotNull("the spade is for stop 3 and later", row(n, "Spade"));
		t.done();
		t.done();
		assertEquals(Line.Kind.STEP, t.current().kind);
		assertNotNull("getting the bead used nothing up", row(Needs.of(t, Needs.have(g), t.position(), BANKS), "Spade"));
		t.done();
		assertEquals("stop 4", 3, t.current().stop);
		assertNotNull("the plan uses it at stop 4 as well", row(Needs.of(t, Needs.have(g), t.position(), BANKS), "Spade"));
		assertNotNull(row(Needs.of(t, Needs.have(g), t.position(), BANKS), "Blue dye"));
		// With a step of its last stop done it may be used up: only the steps speak from then on.
		String twice = route(DRAYNOR_BANK, VARROCK_BANK).replace("\"steps\":\"12\"", "\"steps\":\"11-12\"");
		Tracker other = new Tracker(Route.of(RouteFile.parse(GSON, twice), GUIDE));
		other.jump(7);
		assertNotNull(row(Needs.of(other, Needs.have(g), 7, BANKS), "Spade"));
		other.done();
		assertEquals(8, other.position());
		assertNull(row(Needs.of(other, Needs.have(g), 8, BANKS), "Spade"));
	}

	// Point 8: a route without the new fields works from the steps alone.

	@Test
	public void anOlderRouteWarnsFromItsStepsAlone()
	{
		Route r = Route.of(RouteFile.parse(GSON, route("", "\"bank\":true,")), GUIDE);
		assertFalse(r.bankSteps());
		assertEquals(Line.Kind.STEP, r.lines.get(0).kind);
		Tracker t = new Tracker(r);
		TestData.Game g = full();
		Needs n = Needs.of(t, Needs.have(g), 0, BANKS);
		assertFalse(n.atBank);
		assertNotNull("the route still marks stop 4 as one with a bank", row(n, "Clay"));
		assertEquals(4, n.nextStop);
		assertEquals("Take before you go: 6 Clay (stop 2), 4 Copper ore (stop 2), 2 Iron ore (stop 2) and 2 more.", n.says(true, false).get(0).text);
		assertNull("no plan, so no tools that only the plan knows", row(n, "Spade"));
		// Without any mark: a bank near a stop ends the stretch.
		Route old = Route.of(RouteFile.parse(GSON, route("", "")), GUIDE);
		assertFalse(old.bankSteps());
		Needs o = Needs.of(new Tracker(old), Needs.have(g), 0, BANKS);
		assertNotNull(row(o, "Clay"));
		assertEquals("the bank chest below the Wizards' Tower is near stop 3", 3, o.nextStop);
		assertNull("so the dyes of stop 4 are for that bank", row(o, "Blue dye"));
		assertEquals("but they are within the five stops that are always looked at", "Blue dye", o.later.get(0).name);
	}

	// Point 4: in the open bank these items are marked until taken, with the number still to take.

	@Test
	public void theItemsAreMarkedInTheBankUntilTheyAreTaken()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		MadeUp game = new MadeUp().bank(CLAY, 10, COPPER, 4, IRON, 2, SPADE, 1, LAW, 5);
		BankList list = new BankList(() -> t, game.client, BANKS);
		list.start(game.bag);
		list.add((tr, s) -> Needs.of(tr, Needs.have(game.bag), tr.position(), BANKS).takes());
		assertEquals("six of the ten", 6, list.mark(CLAY).left);
		assertEquals("for Doric's Quest, stop 2", list.mark(CLAY).why);
		assertEquals(1, list.mark(SPADE).left);
		assertNull("the runes of a teleport are for TeleportItems to mark", list.mark(LAW));
		game.bank(CLAY, 8, COPPER, 4, IRON, 2, SPADE, 1).inventory(CLAY, 2);
		assertEquals("the number still to take", 4, list.mark(CLAY).left);
		game.bank(CLAY, 4, COPPER, 4, IRON, 2).inventory(CLAY, 6).worn(SPADE, 1);
		assertNull("taken: the mark is gone", list.mark(CLAY));
		assertNull("worn counts", list.mark(SPADE));
		assertEquals(4, list.mark(COPPER).left);
		// Past the bank step the same marks stay while the things are needed.
		t.skip();
		game.inventory(CLAY, 6);
		assertEquals(4, list.mark(COPPER).left);
		assertEquals("the stretch is the one that the teleports and the coins use", r.endLine(3) - 2, list.stretch().end);
	}

	@Test
	public void theStretchEndsAtTheNextBankStep()
	{
		Route r = made();
		BankStretch s = BankStretch.of(r, 0, BANKS);
		assertEquals("from a bank step: up to the one after it", 3, s.bankStop);
		assertEquals(r.endLine(3) - 2, s.end);
		assertEquals(3, BankStretch.of(r, 4, null).bankStop);
		s = BankStretch.of(r, r.endLine(3) - 1, BANKS);
		assertEquals(-1, s.bankStop);
		assertEquals(r.lines.size() - 1, s.end);
		List<String> travel = new ArrayList<>();
		BankStretch.of(r, 0, BANKS).journeys(r).forEach(stop -> travel.add(stop.place));
		assertEquals("every journey before the next bank step", java.util.Arrays.asList("Doric's hut", "Wizards' Tower", "Varrock"), travel);
	}

	@Test
	public void aNeedNamedMoreExactlyLaterIsOneRowForTheExactThing()
	{
		// One step asks for any greegree, a later one for the zombie one: with two kinds in the bank the zombie one is to take, not the first found.
		String stops = "{\"n\":1,\"place\":\"Ape Atoll\",\"at\":[2764,2703,0],\"visits\":[{\"quest\":\"Recipe for Disaster/Freeing King Awowogei\",\"steps\":\"3-7\"}]}]}";
		Tracker t = new Tracker(Route.of(RouteFile.parse(GSON, HEAD + stops), GUIDE));
		Needs n = Needs.of(t, Needs.have(game(4024, 1, 4029, 1)), 0, null);
		Needs.Row row = row(n, "Zombie monkey greegree (small)");
		assertNotNull(n.rows.stream().map(r -> r.name).collect(Collectors.toList()).toString(), row);
		assertEquals("[4029, 4030]", java.util.Arrays.toString(row.ids));
		assertEquals(Needs.State.BANK, row.state);
		assertEquals(1, row.toTake());
		assertNull("not a second row for the same need", row(n, "Any greegree"));
		assertTrue("the mark in the bank is on the exact one", n.takes().stream().anyMatch(x -> x.name.equals("Zombie monkey greegree (small)") && x.ids.length == 2));
	}

	@Test
	public void whatAQuestMayHandOutIsNotCalledMissing()
	{
		// Nobody has the dyes, the plan's lists do not name them and the route gets them nowhere: the plugin cannot know whether the quest gives them.
		Tracker t = new Tracker(made());
		int dyes = t.route.firstLine(3);
		Needs n = Needs.of(t, Needs.have(game()), dyes, BANKS);
		assertTrue(row(n, "Blue dye").unsure && row(n, "Orange dye").unsure);
		assertTrue("not among the missing", n.missing().stream().noneMatch(r -> r.name.contains("dye")));
		assertTrue("the box says nothing of it", texts(n.says(true, false)).stream().noneMatch(s -> s.contains("dye")));
		List<String> panel = texts(n.says(true, true));
		assertTrue(panel.toString(), panel.stream().anyMatch(s -> s.startsWith("You do not have yet: ") && s.contains("Blue dye (stop 4)") && s.contains("Orange dye (stop 4)") && s.endsWith(". If the quest does not hand it out, get it first.")));
		assertTrue(n.says(true, true).stream().anyMatch(s -> s.text.startsWith("You do not have yet: ") && s.tone == Needs.Tone.QUIET));
		// As soon as the bank has one, it is something to take like any other.
		Needs.Row blue = row(Needs.of(t, Needs.have(game(BLUE, 1)), dyes, BANKS), "Blue dye");
		assertFalse(blue.unsure);
		assertEquals(Needs.State.BANK, blue.state);
		// And a thing of the plan's list is never left unsaid: the plan counted on it.
		Needs first = Needs.of(t, Needs.have(game()), 0, null);
		assertFalse(row(first, "Spade").unsure);
		assertTrue(first.missing().stream().anyMatch(r -> r.name.equals("Spade")));
		t.jump(0);
		Shown s = Shown.of(t, new MadeUp().bank(CLAY, 6).inventory(COPPER, 4).bag, new Spot(3093, 3245, 0));
		assertTrue("the list of the bank step has what the plan names", s.needs.stream().anyMatch(x -> x.name.equals("Spade")));
		assertFalse("and not what a quest may hand out", s.needs.stream().anyMatch(x -> x.name.equals("Blue dye")));
	}

	/** The teleports to pack are taken from BankStretch.journeys: a bank step never stands before the journey of its own stop. */
	@Test
	public void aBankStepNeverStandsBeforeTheJourneyOfItsStop()
	{
		String stops = "{\"n\":1,\"place\":\"Varrock\",\"at\":[3185,3441,0],\"travel\":\"Varrock Teleport\",\"banks\":[{\"name\":\"Varrock west bank\",\"at\":[3185,3437,0],\"when\":\"way\",\"take\":[{\"item\":\"Clay\"}]},"
			+ "{\"name\":\"Varrock west bank\",\"at\":[3185,3437,0],\"when\":\"after\",\"take\":[{\"item\":\"Spade\"}]}],\"visits\":[{\"quest\":\"Goblin Diplomacy\",\"steps\":\"6\"}]},"
			+ "{\"n\":2,\"place\":\"Wizards' Tower\",\"at\":[3104,3164,0],\"travel\":\"Lumbridge Teleport\",\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"steps\",\"take\":[{\"item\":\"Rope\"}]}],"
			+ "\"visits\":[{\"quest\":\"Imp Catcher\",\"steps\":\"1\"}]}]}";
		Route r = Route.of(RouteFile.parse(GSON, HEAD + stops), GUIDE);
		assertEquals(java.util.Arrays.asList(Line.Kind.TRAVEL, Line.Kind.BANK, Line.Kind.STEP, Line.Kind.BANK), kinds(r, 0));
		assertEquals(java.util.Arrays.asList(Line.Kind.TRAVEL, Line.Kind.BANK, Line.Kind.STEP), kinds(r, 1));
		for (int i = 0; i < r.lines.size(); i++)
		{
			Line l = r.lines.get(i);
			assertTrue("the journey of a stop is its first line: " + i, l.kind != Line.Kind.BANK || i > r.firstLine(l.stop));
		}
		List<String> first = new ArrayList<>();
		BankStretch.of(r, 0, null).journeys(r).forEach(stop -> first.add(stop.place));
		assertEquals("on the journey itself its teleport is still asked for", java.util.Arrays.asList("Varrock"), first);
		assertTrue("at the bank the player has arrived: that teleport is used", BankStretch.of(r, 1, null).journeys(r).isEmpty());
		List<String> next = new ArrayList<>();
		BankStretch.of(r, 3, null).journeys(r).forEach(stop -> next.add(stop.place));
		assertEquals("at the bank before leaving: the journey that follows", java.util.Arrays.asList("Wizards' Tower"), next);
		assertEquals("and the stretch ends before the bank step of that stop", r.firstLine(1), BankStretch.of(r, 3, null).end);
	}

	// Point 7: the box and the panel show the bank step like any other.

	@Test
	public void theBoxShowsTheBankStepWithItsList()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		MadeUp game = new MadeUp().bank(CLAY, 6, COPPER, 4, IRON, 2, LAW, 2, BLUE, 1, ORANGE, 1).inventory(COPPER, 4);
		Shown s = Shown.of(t, game.bag, new Spot(3093, 3245, 0));
		assertEquals("Bank", s.title);
		assertEquals("Take out:", s.itemsHeading());
		assertEquals("Bank at Draynor: take 5 more items.", s.text);
		assertEquals("Bank at Draynor: take 5 more items.", s.words());
		assertEquals(8, s.needs.size());
		assertEquals("still to take comes first", "Clay", s.needs.get(0).name);
		assertEquals("6 Clay", s.needs.get(0).label());
		assertEquals("in bank", s.needs.get(0).state(true));
		assertEquals("for Doric's Quest, stop 2", s.needs.get(0).note);
		Shown.Need spade = s.needs.stream().filter(x -> x.name.equals("Spade")).findFirst().get();
		assertEquals("missing", spade.state(true));
		Shown.Need copper = s.needs.stream().filter(x -> x.name.equals("Copper ore")).findFirst().get();
		assertEquals("have", copper.state(true));
		assertEquals("what is with the player comes last", "Copper ore", s.needs.get(s.needs.size() - 1).name);
		assertEquals("check", s.needs.stream().filter(x -> x.name.equals("Food")).findFirst().get().state(true));
		assertTrue(s.ahead.atBank);
		assertEquals("You are there", s.way);
		// When something changes, the box is drawn again.
		Shown before = s;
		game.inventory(COPPER, 4, CLAY, 6);
		assertFalse(Shown.of(t, game.bag, new Spot(3093, 3245, 0)).same(before));
		// Any other line has no list of its own, and nothing to say until the plugin has looked ahead.
		t.skip();
		Shown step = Shown.of(t, game.bag, null);
		assertEquals("Items needed:", step.itemsHeading());
		assertTrue(step.ahead.says(true, true).isEmpty());
		assertEquals("Next: the bank step is named like any step", Line.Kind.BANK, r.lines.get(r.endLine(3) - 1).kind);
	}

	@Test
	public void theMaterialsOfSomethingToMakeAreNamedToo()
	{
		String stops = "{\"n\":1,\"place\":\"Draynor\",\"at\":[3093,3243,0],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]},"
			+ "{\"n\":2,\"place\":\"Lumbridge\",\"at\":[3209,3214,1],\"pickups\":[{\"item\":\"Bow string\",\"quantity\":4,\"how\":\"make\",\"from\":\"Spinning wheel\",\"at\":[3209,3213,1],"
			+ "\"uses\":[{\"item\":\"Flax\",\"quantity\":4}],\"tools\":[\"Knife\",\"Hammer or tongs\"]}],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"2\"}]}]}";
		Route r = Route.of(RouteFile.parse(GSON, HEAD + stops), GUIDE);
		Tracker t = new Tracker(r);
		TestData.Game g = game(FLAX, 10);
		Needs n = Needs.of(t, Needs.have(g), 0, BANKS);
		assertEquals(4, row(n, "Flax").quantity);
		assertEquals("to make Bow string, stop 2", row(n, "Flax").why);
		assertEquals(Needs.State.BANK, row(n, "Flax").state);
		assertEquals(Needs.State.MISSING, row(n, "Knife").state);
		assertEquals("a tool is one thing, however many are made", 1, row(n, "Knife").quantity);
		assertNull("a tool that the plugin has no item for is nothing to look for", row(n, "Hammer or tongs"));
		assertNull("what is made is not asked for", row(n, "Bow string"));
		assertEquals("Take before you go: 4 Flax (stop 2).", n.says(true, false).get(0).text);
	}

	@Test
	public void aDamagedListDoesNoHarm()
	{
		String stop = "{\"n\":1,\"place\":\"Draynor\",\"at\":[3093,3243,0],\"banks\":[null,{\"name\":\"\"},{\"name\":\"<b>Draynor</b> bank\",\"when\":\"never\",\"take\":[null,{\"item\":\"\"},{\"item\":\"Clay\",\"quantity\":-4,\"stop\":-2},{\"item\":\"Thing nobody knows\"}],\"put\":null,\"rounds\":[null,{\"item\":\"Clay\"}],\"trips\":3}],"
			+ "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]}]}";
		Route r = Route.of(RouteFile.parse(GSON, HEAD + stop), GUIDE);
		assertEquals(2, r.lines.size());
		Line bank = r.lines.get(0);
		assertEquals("no place: no arrow, but still a step", Line.Kind.BANK, bank.kind);
		assertNull(bank.spot);
		assertEquals("no markup gets through", "b Draynor /b bank", bank.bank.name);
		assertEquals(2, bank.bank.take.size());
		assertEquals(1, bank.bank.take.get(0).quantity);
		Needs n = Needs.of(new Tracker(r), Needs.have(game(CLAY, 1)), 0, null);
		assertEquals(Needs.State.UNKNOWN, row(n, "Thing nobody knows").state);
		assertFalse(n.done());
		TestData.Game g = game();
		g.bag.put(CLAY, 1);
		assertTrue("what the plugin cannot see does not hold the step", Needs.of(new Tracker(r), Needs.have(g), 0, null).done());
		assertEquals("It does not all fit: go 3 times.", BankStep.rounds(bank.bank));
		assertSame(Needs.NOTHING, Needs.of(null, Needs.have(g), 0, null));
		assertSame(Needs.NOTHING, Needs.of(new Tracker(r), Needs.have(g), 99, null));
	}

	@Test
	public void aPurchaseDoesNotComeBackWhileItIsPutAwayAtTheBank()
	{
		String stop = "{\"n\":1,\"place\":\"Draynor\",\"at\":[3093,3243,0],\"pickups\":[{\"item\":\"Rope\",\"quantity\":1,\"stock\":1,\"how\":\"shop\",\"from\":\"Shop\",\"at\":[3090,3250,0]}],"
			+ "\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"steps\",\"take\":[{\"item\":\"Clay\",\"stop\":1}],\"put\":[{\"item\":\"Rope\"}]}],"
			+ "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]}]}";
		Route r = Route.of(RouteFile.parse(GSON, HEAD + stop), GUIDE);
		Tracker t = new Tracker(r);
		TestData.Game g = game(CLAY, 1);
		g.here = new Spot(3090, 3250, 0);
		g.bag.put(ROPE, 1);
		t.advance(g);
		assertTrue(t.advance(g));
		assertEquals("the rope is bought: on to the bank", Line.Kind.BANK, t.current().kind);
		// Still within sight of the shop, the rope goes into the bank as the plan says.
		g.bag.put(ROPE, 0);
		g.bank.put(ROPE, 1);
		t.advance(g);
		t.advance(g);
		assertEquals(Tracker.Tick.DONE, t.tick(0));
		assertEquals(Line.Kind.BANK, t.current().kind);
	}

	// Closing the bank with everything taken ends the visit.

	@Test
	public void closingTheBankWithEverythingTakenGoesOn()
	{
		Tracker t = new Tracker(made());
		assertEquals(Line.Kind.BANK, t.current().kind);
		TestData.Game g = full();
		g.bag.put(LOGS, 5);
		take(g, CLAY, 6);
		take(g, COPPER, 4);
		take(g, IRON, 2);
		take(g, SPADE, 1);
		take(g, LAW, 2);
		assertFalse("the dyes are still in the bank", t.leaveBank(g));
		take(g, BLUE, 1);
		take(g, ORANGE, 1);
		t.advance(g);
		t.advance(g);
		assertEquals("the logs are to put away: while the bank is open the visit goes on", 0, t.position());
		assertTrue("closed with the logs in the pack: the player wants to keep them", t.leaveBank(g));
		assertEquals(Tracker.Tick.DONE, t.tick(0));
		assertEquals(1, t.position());
		assertFalse("this line is no bank visit", t.leaveBank(g));
		// Turned back to it by hand: ticked already, so it is only looked at.
		t.jump(0);
		assertFalse(t.leaveBank(g));
		// Come to it by hand while it is still open: closing the bank ends it as well.
		Tracker hand = new Tracker(made());
		hand.jump(1);
		hand.jump(0);
		assertTrue(hand.leaveBank(g));
		assertEquals(1, hand.position());
	}

	// A deposit box only takes things in.

	@Test
	public void aDepositBoxGivesNothingOutAndEndsNoStretch()
	{
		String box = "\"banks\":[{\"name\":\"Falador deposit box\",\"at\":[2945,3368,0],\"box\":true,\"when\":\"way\",\"put\":[{\"item\":\"Logs\",\"quantity\":5}]}],";
		Route r = Route.of(RouteFile.parse(GSON, route(DRAYNOR_BANK, VARROCK_BANK).replace("\"at\":[2952,3452,0],", "\"at\":[2952,3452,0]," + box)), GUIDE);
		Line line = r.lines.get(2);
		assertTrue(line.kind == Line.Kind.BANK && line.bank.box);
		assertEquals("from the bank of Draynor the stretch runs past the box, to the bank of Varrock", 3, BankStretch.of(r, 0, null).bankStop);
		Tracker t = new Tracker(r);
		TestData.Game g = full();
		g.bag.put(LOGS, 5);
		assertNotNull("so what stop 4 needs is on the list at Draynor", row(Needs.of(t, Needs.have(g), 0, null), "Blue dye"));
		t.done();
		t.done();
		assertEquals(2, t.position());
		Needs n = Needs.of(t, Needs.have(g), 2, null);
		assertTrue(n.atBank);
		assertFalse("the logs are still carried", n.done());
		assertFalse(t.proven(line, g));
		assertEquals("Falador deposit box: put away 1 item.", n.words());
		List<String> says = texts(n.says(false, false));
		assertTrue(says.toString(), says.contains("Put away: 5 Logs."));
		assertTrue("what waits in the bank is said as on any other line: " + says, says.stream().anyMatch(x -> x.startsWith("Not with you: 6 Clay (stop 2)") && x.endsWith("In the bank: go to a bank first.")));
		assertTrue("no list of things to take out", Shown.of(t, new MadeUp().bank(CLAY, 6).inventory(LOGS, 5).bag, null).needs.isEmpty());
		g.bag.remove(LOGS);
		Needs after = Needs.of(t, Needs.have(g), 2, null);
		assertTrue("put away: done, whatever is still in the bank", after.done());
		assertTrue(t.proven(line, g));
		assertEquals("Falador deposit box: nothing to put away.", after.words());
	}

	@Test
	public void aStopWithABankVisitCountsAsAStopWithABank()
	{
		String visit = "\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\",\"take\":[{\"item\":\"Clay\"}]}],";
		String box = "\"banks\":[{\"name\":\"Deposit box\",\"at\":[3185,3437,0],\"box\":true,\"when\":\"after\",\"put\":[{\"item\":\"Logs\"}]}],";
		Route r = Route.of(RouteFile.parse(GSON, route(visit, box)), GUIDE);
		assertTrue("also when the route text does not carry the mark: the coins, the teleports and what lies in the bank go by it", r.file.stops.get(0).bank);
		assertFalse("a deposit box is no bank", r.file.stops.get(3).bank);
		assertFalse(r.file.stops.get(1).bank);
	}

	// The plan in step with the game: the number of a quest never ticks a bank visit, and Back, Undo and "I am here" pass over it.

	@Test
	public void theStandingCheckLeavesBankVisitsAlone()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		TestData.Game g = full();
		g.finished.add("RUNE_MYSTERIES");
		g.finished.add("DORICS_QUEST");
		t.catchUp(g, true, true);
		Tracker.Look look = t.catchUp(g, true, true);
		assertTrue("the steps that the game shows as done: " + look.ticked, look.ticked >= 3);
		assertEquals(Tracker.Tick.DONE, t.tick(3));
		assertEquals("the bank visit before them stays open", Tracker.Tick.OPEN, t.tick(0));
		assertEquals(Tracker.Tick.OPEN, t.tick(8));
		assertEquals("and the plan stands at it: the things for the later stops are still in the bank", 0, t.position());
		assertFalse(t.proven(r.lines.get(0), g));
		take(g, SPADE, 1);
		take(g, LAW, 2);
		take(g, BLUE, 1);
		take(g, ORANGE, 1);
		assertTrue("all of it with the player: the visit is behind them", t.proven(r.lines.get(0), g));
		t.advance(g);
		t.advance(g);
		assertEquals("on to the first line that is open", 4, t.position());
		assertEquals(Line.Kind.TRAVEL, t.current().kind);
		assertEquals(Tracker.Tick.DONE, t.tick(0));
	}

	@Test
	public void backUndoAndIAmHerePassOverABankVisit()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		// "I am here" at the second step of Doric's Quest: the step before it is ticked, the bank visit is not, and the plan stands there.
		t.here(3);
		assertEquals(3, t.position());
		assertEquals(Tracker.Tick.OPEN, t.tick(0));
		assertEquals(Tracker.Tick.DONE, t.tick(2));
		// What the visit was to bring is still said from there.
		Needs n = Needs.of(t, Needs.have(full()), 3, BANKS);
		assertFalse(n.atBank);
		assertEquals(Needs.State.BANK, row(n, "Spade").state);
		// Undo leads back to the visit, with nothing ticked.
		t.undo();
		assertEquals(0, t.position());
		assertEquals(Tracker.Tick.OPEN, t.tick(2));
		// Done at the visit, then Back: it shows again and keeps its tick; the next page goes on.
		t.done();
		assertEquals(1, t.position());
		t.back();
		assertEquals(0, t.position());
		assertEquals(Tracker.Tick.DONE, t.tick(0));
		assertTrue(Needs.of(t, Needs.have(full()), 0, BANKS).atBank);
		t.page(true);
		assertEquals(1, t.position());
	}

	// Nothing twice in the box.

	@Test
	public void theBoxDoesNotSayTheItemsOfItsOwnStepASecondTime()
	{
		Route r = made();
		Tracker t = new Tracker(r);
		MadeUp game = new MadeUp().bank(CLAY, 6, COPPER, 4, IRON, 2, SPADE, 1, BLUE, 1, ORANGE, 1);
		t.skip();
		t.skip();
		assertEquals("Doric's Quest", t.current().title);
		Shown s = Shown.of(t, game.bag, null);
		s.ahead = Needs.of(t, Needs.have(game.bag), t.position(), BANKS);
		assertTrue("the list of the step names the clay, with where it is", s.needs.stream().anyMatch(x -> x.name.equals("Clay") && x.state(true).equals("in bank")));
		assertTrue("the look ahead knows of it", texts(s.ahead.says(false, false)).get(0).contains("6 Clay (stop 2)"));
		List<String> box = texts(BankLines.box(s));
		assertEquals("only what the list does not name: " + box, "Not with you: Spade (stop 3), Blue dye (stop 4), Orange dye (stop 4). In the bank: go to a bank first.", box.get(0));
		assertTrue("and the simulation reads the same words", TestData.box(s, true).contains(box.get(0)));
		// A line without a list of its own says it all.
		Tracker o = new Tracker(r);
		o.skip();
		Shown first = Shown.of(o, game.bag, null);
		first.ahead = Needs.of(o, Needs.have(game.bag), o.position(), BANKS);
		assertTrue(texts(BankLines.box(first)).get(0).startsWith("Not with you: 6 Clay (stop 2)"));
	}

	@Test
	public void theStaffIsSaidOnce()
	{
		String bank = "\"bank\":true,\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\",\"take\":[{\"item\":\"Dramen staff\",\"stop\":2,\"quest\":\"Doric's Quest\"},"
			+ "{\"item\":\"Clay\",\"quantity\":6,\"stop\":2,\"quest\":\"Doric's Quest\"}]}],";
		Route r = Route.of(RouteFile.parse(GSON, route(bank, "")), GUIDE);
		Tracker t = new Tracker(r);
		MadeUp game = new MadeUp().bank(Staff.DRAMEN, 1, CLAY, 6);
		// At the bank visit its list says to take the staff out: the plugin leaves the reminder away.
		assertTrue(BankLines.listsStaff(Shown.of(t, game.bag, null)));
		game.bank(CLAY, 6).inventory(Staff.DRAMEN, 1);
		assertFalse("with the player: nothing to take, and the reminder says to wield it", BankLines.listsStaff(Shown.of(t, game.bag, null)));
		// On any other line the reminder says it, and the sentence leaves the staff to it.
		game.bank(Staff.DRAMEN, 1, CLAY, 6).inventory();
		t.skip();
		Shown step = Shown.of(t, game.bag, null);
		step.ahead = Needs.of(t, Needs.have(game.bag), t.position(), BANKS);
		assertFalse(BankLines.listsStaff(step));
		assertEquals("Not with you: 6 Clay (stop 2), Dramen staff (stop 2). In the bank: go to a bank first.", texts(BankLines.box(step)).get(0));
		step.staff = new Staff.Hint("Take your dramen or lunar staff from the bank and wield it for the fairy ring at stop 2.", false);
		assertEquals("Not with you: 6 Clay (stop 2). In the bank: go to a bank first.", texts(BankLines.box(step)).get(0));
	}

	// With "Make first": the list of something to make names what it is made from, so the sentence does not; and a guess is not asked for.

	@Test
	public void whatAMakeLineListsIsNotSaidTwiceAndAGuessIsNotAskedFor()
	{
		String stops = "{\"n\":1,\"place\":\"Draynor\",\"at\":[3093,3243,0],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]},"
			+ "{\"n\":2,\"place\":\"Lumbridge\",\"at\":[3209,3214,1],\"pickups\":[{\"item\":\"Bow string\",\"quantity\":4,\"how\":\"make\",\"from\":\"Spinning wheel\",\"at\":[3209,3213,1],"
			+ "\"uses\":[{\"item\":\"Flax\",\"quantity\":4}],\"tools\":[\"Knife\"]}],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"2\"}]}]}";
		Route r = Route.of(RouteFile.parse(GSON, HEAD + stops), GUIDE);
		Tracker t = new Tracker(r);
		MadeUp game = new MadeUp().bank(FLAX, 10);
		t.skip();
		assertEquals(Line.Kind.PICKUP, t.current().kind);
		Shown s = Shown.of(t, game.bag, null);
		s.ahead = Needs.of(t, Needs.have(game.bag), t.position(), BANKS);
		assertTrue("the list of the line names the flax", s.needs.stream().anyMatch(x -> x.name.equals("Flax")));
		assertTrue(texts(s.ahead.says(false, false)).get(0).contains("4 Flax (stop 2)"));
		assertTrue("so the sentence in the box does not: " + texts(BankLines.box(s)), texts(BankLines.box(s)).stream().noneMatch(x -> x.contains("Flax")));
		// From the line before, the word ahead of time still names it.
		Tracker o = new Tracker(r);
		Shown first = Shown.of(o, game.bag, null);
		first.ahead = Needs.of(o, Needs.have(game.bag), o.position(), BANKS);
		assertEquals("Not with you: 4 Flax (stop 2). In the bank: go to a bank first.", texts(BankLines.box(first)).get(0));
		// One way of several, named as an example: nobody knows what it will be made from, so nothing is asked for.
		r.lines.get(1).guess = true;
		assertNull(row(Needs.of(o, Needs.have(game.bag), o.position(), BANKS), "Flax"));
	}
}
