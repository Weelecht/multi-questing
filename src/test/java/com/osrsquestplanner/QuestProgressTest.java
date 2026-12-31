package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static com.osrsquestplanner.TestData.route;
import static com.osrsquestplanner.TestData.visit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Where the player is in a quest, by the game's own numbers, and the check that keeps a route in step with them. Made-up characters only. */
public class QuestProgressTest
{
	private static final int DRAGON_SLAYER = 176;
	private static final int LOST_CITY = 147;
	private static final int MONKEY_MADNESS = 365;
	private static final int MOURNINGS_END = 517;
	private static final int HEROES = 188;
	private static final int RUNE_MYSTERIES = 63;

	private final TestData.Game game = new TestData.Game();

	private static Line line(Route r, String quest, int step)
	{
		return r.lines.stream().filter(l -> l.title.equals(quest) && l.step != null && l.step.n == step).findFirst().orElseThrow(AssertionError::new);
	}

	private static int index(Route r, String quest, int step)
	{
		return r.lines.indexOf(line(r, quest, step));
	}

	/** Two looks: a sign counts when it is there twice in a row. */
	private Tracker.Look look(Tracker t, boolean all)
	{
		t.catchUp(game, all, true);
		return t.catchUp(game, all, true);
	}

	private void number(String quest, int value)
	{
		Guide.Quest q = GUIDE.quest(quest);
		game.numbers.put(q.varbit != null ? -q.varbit : q.varp, value);
		game.started.add(q.id);
	}

	@Test
	public void aStepIsDoneOnlyWhenTheNumberProvesIt()
	{
		Route r = route(visit("Dragon Slayer I", "1-29"));
		assertEquals("not begun: certainly not done", QuestProgress.Known.NO, QuestProgress.stepDone(line(r, "Dragon Slayer I", 1), game));
		number("Dragon Slayer I", 2);
		assertEquals(QuestProgress.Known.YES, QuestProgress.stepDone(line(r, "Dragon Slayer I", 1), game));
		assertEquals(QuestProgress.Known.YES, QuestProgress.stepDone(line(r, "Dragon Slayer I", 2), game));
		assertEquals("2 covers the map pieces, the shield and the ship: nothing tells", QuestProgress.Known.UNKNOWN, QuestProgress.stepDone(line(r, "Dragon Slayer I", 3), game));
		assertEquals(QuestProgress.Known.UNKNOWN, QuestProgress.stepDone(line(r, "Dragon Slayer I", 24), game));
		assertEquals(2, QuestProgress.over(r, 0, game));
		assertEquals("the first step that is not proven", 2, QuestProgress.firstOpen(r, 0, game));
		game.finished.add("DRAGON_SLAYER_I");
		assertEquals(QuestProgress.Known.YES, QuestProgress.stepDone(line(r, "Dragon Slayer I", 29), game));
		assertEquals(QuestProgress.Known.YES, QuestProgress.partDone(r, 0, game));
	}

	@Test
	public void furtherNumbersOfTheGameProveSingleSteps()
	{
		Route r = route(visit("Dragon Slayer I", "1-29"));
		number("Dragon Slayer I", 2);
		game.numbers.put(-1832, 1); // the Oracle has spoken
		assertTrue(QuestProgress.stepProven(line(r, "Dragon Slayer I", 6), game));
		assertFalse("nothing else follows from that", QuestProgress.stepProven(line(r, "Dragon Slayer I", 5), game));
		assertFalse(QuestProgress.stepProven(line(r, "Dragon Slayer I", 7), game));
		game.numbers.put(177, 1 << 17 | 1 << 18 | 1 << 19);
		assertFalse("three of the four things", QuestProgress.stepProven(line(r, "Dragon Slayer I", 7), game));
		game.numbers.put(177, 1 << 17 | 1 << 18 | 1 << 19 | 1 << 20);
		assertTrue(QuestProgress.stepProven(line(r, "Dragon Slayer I", 7), game));
		assertFalse("the boat is not bought", QuestProgress.stepProven(line(r, "Dragon Slayer I", 22), game));
		number("Dragon Slayer I", 3);
		assertTrue(QuestProgress.stepProven(line(r, "Dragon Slayer I", 22), game));
		assertFalse(QuestProgress.stepProven(line(r, "Dragon Slayer I", 23), game));
		game.numbers.put(-1837, 1);
		assertTrue("repaired three times", QuestProgress.stepProven(line(r, "Dragon Slayer I", 23), game));
		number("Dragon Slayer I", 8);
		assertTrue("everything up to the voyage", QuestProgress.stepProven(line(r, "Dragon Slayer I", 24), game));
		assertTrue(QuestProgress.stepProven(line(r, "Dragon Slayer I", 26), game));
		assertFalse("Elvarg lives", QuestProgress.stepProven(line(r, "Dragon Slayer I", 28), game));
	}

	@Test
	public void theTwoGangsOfHeroesQuestHaveTheirOwnNumbers()
	{
		Route r = route(visit("Heroes' Quest", "1-49"));
		number("Heroes' Quest", 9);
		assertTrue("Black Arm: the papers", QuestProgress.stepProven(line(r, "Heroes' Quest", 18), game));
		assertFalse(QuestProgress.stepProven(line(r, "Heroes' Quest", 20), game));
		assertFalse("not the Phoenix Gang's steps", QuestProgress.stepProven(line(r, "Heroes' Quest", 22), game));
		number("Heroes' Quest", 4);
		assertTrue("Phoenix: Charlie", QuestProgress.stepProven(line(r, "Heroes' Quest", 25), game));
		assertFalse(QuestProgress.stepProven(line(r, "Heroes' Quest", 15), game));
	}

	@Test
	public void aPartIsOverWhenTheNumberHasPassedItsLastStep()
	{
		Route r = route(visit("Dragon Slayer I", "1-2"), visit("Rune Mysteries", "1"), visit("Dragon Slayer I", "3-24"), visit("Rune Mysteries", "2"), visit("Dragon Slayer I", "25-28"));
		int first = index(r, "Dragon Slayer I", 1);
		int second = index(r, "Dragon Slayer I", 3);
		int third = index(r, "Dragon Slayer I", 25);
		assertEquals("not begun", QuestProgress.Known.NO, QuestProgress.partDone(r, first, game));
		number("Dragon Slayer I", 2);
		assertEquals(QuestProgress.Known.YES, QuestProgress.partDone(r, first, game));
		assertEquals("the stopping point of the second part is not reached", QuestProgress.Known.UNKNOWN, QuestProgress.partDone(r, second, game));
		number("Dragon Slayer I", 7);
		assertEquals(QuestProgress.Known.YES, QuestProgress.partDone(r, second, game));
		assertEquals(QuestProgress.Known.UNKNOWN, QuestProgress.partDone(r, third, game));
		number("Dragon Slayer I", 9);
		assertEquals("Elvarg is dead", QuestProgress.Known.YES, QuestProgress.partDone(r, third, game));
		Route far = Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"A\",\"at\":[3200,3200,0],\"travel\":\"Walk\",\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]}]}"), GUIDE);
		assertEquals("a journey is no part of a quest", QuestProgress.Known.UNKNOWN, QuestProgress.partDone(far, 0, new TestData.Game()));
		assertEquals("a quest that is not begun", QuestProgress.Known.NO, QuestProgress.partDone(far, 1, new TestData.Game()));
	}

	@Test
	public void saysHonestlyWhenTheGameDoesNotTell()
	{
		Route r = route(visit("Cook's Assistant", "1-5"), visit("Dragon Slayer I", "1-29"), visit("The Restless Ghost", "1-8"));
		assertNull("not begun: start at the first step, nothing to ask", QuestProgress.note(line(r, "Cook's Assistant", 1), game));
		game.started.add("COOKS_ASSISTANT");
		String dark = QuestProgress.note(line(r, "Cook's Assistant", 1), game);
		assertNotNull(dark);
		assertTrue(dark, dark.contains("does not say how far") && dark.contains("I am here"));
		number("Dragon Slayer I", 1);
		assertNull("the next number belongs to this very step", QuestProgress.note(line(r, "Dragon Slayer I", 2), game));
		number("Dragon Slayer I", 2);
		String coarse = QuestProgress.note(line(r, "Dragon Slayer I", 3), game);
		assertNotNull(coarse);
		assertTrue(coarse, coarse.contains("steps 3 to 24"));
		// The way to Father Urhney's hut and the talk with him share the number 2. (Rune Mysteries was the example here until Aubury's
		// second talk got its own number in helper-pairs.json: there the steps no longer share one.)
		number("The Restless Ghost", 1);
		String two = QuestProgress.note(line(r, "The Restless Ghost", 2), game);
		assertTrue("the way to the hut and the talk in it share a number: " + two, two != null && two.contains("steps 2 to 3") && two.contains("I am here"));
	}

	/** The user's case: nobody pressed import, a route is pasted, and four quests are half done. */
	@Test
	public void aPastedRouteStartsWhereTheCharacterIs()
	{
		Route r = route(visit("Lost City", "1-4"), visit("Monkey Madness I", "1-57"), visit("Mourning's End Part I", "1-13"), visit("Recipe for Disaster/Freeing Evil Dave", "1-6"),
			visit("Lost City", "5-13"), visit("Monkey Madness I", "58-75"), visit("Mourning's End Part I", "14-34"), visit("Recipe for Disaster/Freeing Evil Dave", "7"));
		number("Lost City", 2);
		number("Monkey Madness I", 4);
		number("Mourning's End Part I", 5);
		number("Recipe for Disaster/Freeing Evil Dave", 2);
		Tracker t = new Tracker(r);
		assertEquals("one look is not enough", 0, t.catchUp(game, true, true).ticked);
		Tracker.Look look = t.catchUp(game, true, true);
		// Monkey Madness I: steps 53 to 57 are further greegrees, which the number 4 does not prove (read by hand, helper-pairs.json).
		assertEquals("Lost City 1-3, Monkey Madness 1-52, Mourning's End 1-12, Evil Dave 1-3", 3 + 52 + 12 + 3, look.ticked);
		assertEquals("starts at the first open step, not at the start of the quest", line(r, "Lost City", 4), t.current());
		assertTrue(t.byGame(index(r, "Monkey Madness I", 52)));
		assertFalse(t.byHand(index(r, "Monkey Madness I", 52)));
		assertEquals(Tracker.Tick.OPEN, t.tick(index(r, "Monkey Madness I", 53)));
		assertEquals(Tracker.Tick.OPEN, t.tick(index(r, "Mourning's End Part I", 13)));
		assertEquals(Tracker.Tick.OPEN, t.tick(index(r, "Recipe for Disaster/Freeing Evil Dave", 4)));
		assertTrue(look.words, look.words.contains("Moved on"));
		assertEquals("nothing more to find", 0, look(t, false).ticked);
		// The player went on by themselves: Lost City's tree spirit is dead.
		number("Lost City", 3);
		Tracker.Look on = look(t, false);
		assertEquals("steps 4 to 10", 7, on.ticked);
		assertEquals("the plan stays with the quest that the player goes on with", line(r, "Lost City", 11), t.current());
		assertEquals("Lost City", on.followed);
		// Back is the way to where the plan itself goes on: the first open step of Monkey Madness I.
		t.back();
		assertEquals(line(r, "Monkey Madness I", 53), t.current());
	}

	@Test
	public void theSwitchForMovingOnIsAboutThePlaceOnly()
	{
		Route r = route(visit("Rune Mysteries", "1-4"), visit("Dragon Slayer I", "1-29"));
		Tracker t = new Tracker(r);
		number("Rune Mysteries", 1);
		number("Dragon Slayer I", 2);
		t.catchUp(game, false, false);
		Tracker.Look look = t.catchUp(game, false, false);
		assertEquals(3, look.ticked);
		assertEquals("ticked, but the place is the player's", 0, t.position());
		assertEquals(Tracker.Tick.DONE, t.tick(0));
	}

	@Test
	public void whatThePlayerTickedIsKeptApartAndNeverTakenBack()
	{
		Route r = route(visit("Rune Mysteries", "1-4"), visit("Dragon Slayer I", "1-29"));
		Tracker t = new Tracker(r);
		t.toggle(index(r, "Dragon Slayer I", 5));
		assertTrue(t.byHand(index(r, "Dragon Slayer I", 5)));
		number("Dragon Slayer I", 2);
		look(t, true);
		assertTrue(t.byGame(index(r, "Dragon Slayer I", 2)));
		assertTrue("still the player's own", t.byHand(index(r, "Dragon Slayer I", 5)));
		// Opened again by hand: the game's tick does not come back by itself.
		t.toggle(index(r, "Dragon Slayer I", 2));
		assertEquals(0, look(t, true).ticked);
		assertEquals(Tracker.Tick.OPEN, t.tick(index(r, "Dragon Slayer I", 2)));
		// The number never takes a tick away, whatever it says.
		number("Dragon Slayer I", 0);
		look(t, true);
		assertEquals("progress never goes back by itself", Tracker.Tick.DONE, t.tick(index(r, "Dragon Slayer I", 1)));
	}

	/** The reviewer's case: Next by mistake, then the game shows a line of another quest as done, then Undo. */
	@Test
	public void undoTakesBackWhatThePlayerDidNotWhatTheGameShowed()
	{
		Route r = route(visit("Rune Mysteries", "1-4"), visit("Dragon Slayer I", "1-29"));
		Tracker t = new Tracker(r);
		look(t, true);
		assertFalse("a look alone is nothing to undo", t.canUndo());
		t.done();
		assertEquals(Tracker.Tick.DONE, t.tick(0));
		number("Dragon Slayer I", 2);
		assertEquals(2, look(t, true).ticked);
		t.undo();
		assertEquals("their own Next is taken back", Tracker.Tick.OPEN, t.tick(0));
		assertEquals(0, t.position());
		assertEquals("what the game shows stays", Tracker.Tick.DONE, t.tick(index(r, "Dragon Slayer I", 1)));
		assertTrue(t.byGame(index(r, "Dragon Slayer I", 2)));
		assertFalse("nothing more to take back", t.canUndo());
		// And if such a tick was lost anyway, the next look brings it back: nothing is pinned open by Undo.
		Tracker u = new Tracker(r);
		u.done();
		u.undo();
		assertEquals(2, look(u, true).ticked);
	}

	/** The reviewer's case: a part was passed on a guess, and the step's own number says that it is not over. */
	@Test
	public void aGuessThatTheStepsOwnNumberDisprovesOpensAgain()
	{
		Route r = route(visit("Waterfall Quest", "1-3"), visit("Rune Mysteries", "1-4"));
		Tracker t = new Tracker(r);
		number("Waterfall Quest", 1);
		look(t, true);
		assertEquals("step 1 is proven", line(r, "Waterfall Quest", 2), t.current());
		assertTrue(QuestProgress.disproven(GUIDE.quest("Waterfall Quest"), line(r, "Waterfall Quest", 3).step, game));
		assertFalse("step 2 only shares the number of step 3", QuestProgress.disproven(GUIDE.quest("Waterfall Quest"), line(r, "Waterfall Quest", 2).step, game));
		assertTrue("the part is passed without proof", t.passRun());
		assertEquals(line(r, "Rune Mysteries", 1), t.current());
		assertEquals(Tracker.Tick.DONE, t.tick(index(r, "Waterfall Quest", 3)));
		Tracker.Look look = look(t, false);
		assertEquals("step 3 has the number 2 for itself, and the game is at 1", 1, look.reopened);
		assertEquals(Tracker.Tick.OPEN, t.tick(index(r, "Waterfall Quest", 3)));
		assertEquals("step 2 cannot be disproven: it stays", Tracker.Tick.DONE, t.tick(index(r, "Waterfall Quest", 2)));
		assertEquals(line(r, "Waterfall Quest", 3), t.current());
		assertTrue(look.words, look.words.contains("Went back"));
		// Undo: the player knows better. The line is their own tick now and is not opened a second time.
		t.undo();
		assertEquals(Tracker.Tick.DONE, t.tick(index(r, "Waterfall Quest", 3)));
		assertTrue(t.byHand(index(r, "Waterfall Quest", 3)));
		Tracker.Look after = look(t, false);
		assertEquals(0, after.reopened);
		assertEquals(1, after.doubtful);
		assertEquals(Tracker.Tick.DONE, t.tick(index(r, "Waterfall Quest", 3)));
		// The game gets there: all is well, nothing to say.
		number("Waterfall Quest", 2);
		assertEquals(0, look(t, false).doubtful);
	}

	@Test
	public void aMiniquestIsReadLikeAQuest()
	{
		Route r = route(visit("Enter the Abyss", "1-8"), visit("Rune Mysteries", "1-4"));
		Tracker t = new Tracker(r);
		number("Enter the Abyss", 2);
		Tracker.Look look = look(t, true);
		assertEquals("steps 1 and 2", 2, look.ticked);
		assertEquals(line(r, "Enter the Abyss", 3), t.current());
		assertTrue(look.words, look.words.contains("up to step 2"));
		game.finished.add(GUIDE.quest("Enter the Abyss").id);
		look(t, true);
		assertEquals("finished: every line of it closes", line(r, "Rune Mysteries", 1), t.current());
	}

	@Test
	public void listensOnlyToTheNumbersOfTheRoute()
	{
		Route r = Route.of(RouteFile.parse(GSON, diaryRoute(true)), GUIDE);
		java.util.Set<Integer> n = new Tracker(r).numbers(id -> id.equals("KE1") ? -3566 : id.equals("Karamja Easy") ? -3578 : 0);
		assertTrue("the task", n.contains(-3566));
		assertTrue("the reward of its tier", n.contains(-3578));
		assertTrue("Rune Mysteries", n.contains(RUNE_MYSTERIES));
		assertFalse(n.contains(0));
		java.util.Set<Integer> ds = new Tracker(route(visit("Dragon Slayer I", "1-29"))).numbers(id -> 0);
		assertTrue(ds.contains(DRAGON_SLAYER) && ds.contains(177) && ds.contains(-1832) && ds.contains(-1837));
		assertEquals(6, ds.size());
		// Each task of a diary is a part of its own, so Next ticks one of them.
		int first = 0;
		while (r.lines.get(first).task == null)
		{
			first++;
		}
		assertEquals(first + 1, r.endOfRun(first));
	}

	@Test
	public void theGamesTicksAreSavedForEachAccount()
	{
		Route r = route(visit("Rune Mysteries", "1-4"), visit("Dragon Slayer I", "1-29"));
		Tracker one = new Tracker(r);
		number("Dragon Slayer I", 2);
		look(one, true);
		one.toggle(index(r, "Rune Mysteries", 3));
		Tracker again = new Tracker(r);
		assertTrue(again.restore(one.save()));
		assertTrue(again.byGame(index(r, "Dragon Slayer I", 1)));
		assertTrue(again.byHand(index(r, "Rune Mysteries", 3)));
		assertFalse(again.byGame(index(r, "Rune Mysteries", 3)));
		// Another account has its own place: nothing of the first one is in it.
		Tracker other = new Tracker(r);
		assertEquals(0, other.count(Tracker.Tick.DONE));
		TestData.Game theirs = new TestData.Game();
		other.catchUp(theirs, true, true);
		assertEquals("what the game showed for the first account is not in the second", 0, other.catchUp(theirs, true, true).ticked);
		assertEquals(0, other.count(Tracker.Tick.DONE));
		// A place saved by an older plugin: every tick in it is the player's own.
		String[] p = one.save().split(";", -1);
		Tracker old = new Tracker(r);
		assertTrue(old.restore(String.join(";", p[0], p[1], p[2], p[3], p[4])));
		assertTrue(old.byHand(index(r, "Dragon Slayer I", 1)));
		// A new route for the same account keeps both kinds.
		Tracker next = new Tracker(route(visit("Dragon Slayer I", "1-29"), visit("Rune Mysteries", "1-4")));
		next.takeOver(one);
		assertTrue(next.byGame(index(next.route, "Dragon Slayer I", 2)));
		assertTrue(next.byHand(index(next.route, "Rune Mysteries", 3)));
	}

	@Test
	public void aFinishedQuestClosesAllItsLinesAtOnce()
	{
		Route r = Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":["
			+ "{\"n\":1,\"place\":\"A\",\"at\":[3200,3200,0],\"visits\":[{\"quest\":\"Cook's Assistant\",\"steps\":\"1-2\",\"extra\":[{\"text\":\"Our own words.\"}]}]},"
			+ "{\"n\":2,\"place\":\"B\",\"at\":[3300,3200,0],\"travel\":\"Home teleport\",\"pickups\":[{\"item\":\"Egg\",\"quantity\":1,\"how\":\"spawn\",\"quests\":[\"Cook's Assistant\"]},{\"item\":\"Pot of flour\",\"quantity\":1,\"how\":\"shop\",\"quests\":[\"Cook's Assistant\",\"Rune Mysteries\"]}],"
			+ "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-2\"}]},"
			+ "{\"n\":3,\"place\":\"C\",\"at\":[3400,3200,0],\"travel\":\"Walk\",\"visits\":[{\"quest\":\"Cook's Assistant\",\"steps\":\"3-5\"}]}]}"), GUIDE);
		Tracker t = new Tracker(r);
		game.finished.add("COOKS_ASSISTANT");
		Tracker.Look look = look(t, true);
		// Five steps and our own line, and then what has no use any more: the egg, and the journey to C, where nothing is left. The flour and the journey to B stay: Rune Mysteries still wants them.
		assertEquals(Tracker.Tick.DONE, t.tick(0));
		assertEquals(Tracker.Tick.DONE, t.tick(1));
		Line egg = r.lines.stream().filter(l -> "Egg".equals(l.item)).findFirst().get();
		Line flour = r.lines.stream().filter(l -> "Pot of flour".equals(l.item)).findFirst().get();
		assertEquals("only Cook's Assistant wanted it", Tracker.Tick.DONE, t.tick(r.lines.indexOf(egg)));
		assertEquals("Rune Mysteries is still open", Tracker.Tick.OPEN, t.tick(r.lines.indexOf(flour)));
		assertEquals(Tracker.Tick.DONE, t.tick(index(r, "Cook's Assistant", 5)));
		assertEquals("the journey to B is still needed", Line.Kind.TRAVEL, t.current().kind);
		assertEquals("B", r.stop(t.current()).place);
		assertEquals("the journey to C is not", Tracker.Tick.DONE, t.tick(r.lines.indexOf(r.lines.stream().filter(l -> l.kind == Line.Kind.TRAVEL && "C".equals(r.stop(l).place)).findFirst().get())));
		assertEquals("six lines of the quest, the egg and one journey", 8, look.ticked);
		// Rune Mysteries is done too: the flour and the journeys fall away, and the route is at its end.
		game.finished.add("RUNE_MYSTERIES");
		look(t, true);
		assertEquals(0, t.count(Tracker.Tick.OPEN) - (int) r.lines.stream().filter(l -> l.quest == null && l.kind == Line.Kind.STEP && t.tick(r.lines.indexOf(l)) == Tracker.Tick.OPEN).count());
		assertEquals(Tracker.Tick.DONE, t.tick(r.lines.indexOf(flour)));
		assertTrue("the journeys to stops with nothing left", r.lines.stream().filter(l -> l.kind == Line.Kind.TRAVEL).allMatch(l -> t.tick(r.lines.indexOf(l)) == Tracker.Tick.DONE));
	}

	/** The quest list is asked about one quest in turn at each look: a quest that is found finished there is asked about again at once. */
	@Test
	public void aQuestFinishedElsewhereClosesAlthoughItsNumberDidNotMove()
	{
		Route r = route(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1-5"), visit("Waterfall Quest", "1-3"), visit("Dragon Slayer I", "1-2"));
		Tracker t = new Tracker(r);
		look(t, true);
		game.finished.add("COOKS_ASSISTANT");
		int looks = 0;
		while (t.tick(index(r, "Cook's Assistant", 5)) == Tracker.Tick.OPEN && looks < 12)
		{
			t.catchUp(game, false, true);
			looks++;
		}
		assertTrue("within one round of the quests and one look more: " + looks, looks <= r.quests.size() + 1);
		assertEquals(Tracker.Tick.DONE, t.tick(index(r, "Cook's Assistant", 1)));
		assertEquals("the plan itself stays where it stood", line(r, "Rune Mysteries", 1), t.current());
	}

	@Test
	public void backIsTheWayHomeFromAQuestThePlanFollowed()
	{
		Route r = route(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1-5"), visit("Dragon Slayer I", "1-2"), visit("Dragon Slayer I", "25-29"));
		Tracker t = new Tracker(r);
		look(t, true);
		number("Dragon Slayer I", 1);
		Tracker.Look look = null;
		for (int i = 0; i < 4 && (look == null || look.followed == null); i++)
		{
			look = t.catchUp(game, false, true);
		}
		assertEquals("Dragon Slayer I", look.followed);
		assertTrue(look.words, look.words.contains("Back returns to the plan"));
		assertEquals(line(r, "Dragon Slayer I", 2), t.current());
		// Back, not Undo: the plan stands where it stood, what the game showed stays ticked, and it does not jump again for the same number.
		t.back();
		assertEquals(line(r, "Rune Mysteries", 1), t.current());
		assertEquals(Tracker.Tick.DONE, t.tick(index(r, "Dragon Slayer I", 1)));
		for (int i = 0; i < 20; i++)
		{
			assertFalse(t.catchUp(game, false, true).changed());
		}
		assertEquals(line(r, "Rune Mysteries", 1), t.current());
		// Back once more is the plain step back again, and Undo takes the way back back.
		assertTrue(t.canUndo());
		t.undo();
		assertEquals(line(r, "Dragon Slayer I", 2), t.current());
	}

	@Test
	public void followsThePlayerToAnotherQuestAndComesBack()
	{
		Route r = route(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1-5"), visit("Dragon Slayer I", "1-2"), visit("Waterfall Quest", "1-3"), visit("Dragon Slayer I", "25-29"));
		Tracker t = new Tracker(r);
		look(t, true);
		assertEquals(0, t.position());
		// The player starts Dragon Slayer I instead: the number rises and stays.
		number("Dragon Slayer I", 1);
		t.catchUp(game, false, true);
		Tracker.Look look = t.catchUp(game, false, true);
		Tracker.Look after = look.followed != null ? look : t.catchUp(game, false, true);
		assertEquals("Dragon Slayer I", after.followed);
		assertEquals(line(r, "Dragon Slayer I", 2), t.current());
		assertEquals("what was skipped stays open", Tracker.Tick.OPEN, t.tick(0));
		assertTrue(after.words, after.words.contains("you went on with it"));
		// That part is over: back to where the plan stood.
		number("Dragon Slayer I", 2);
		String said = null;
		for (int i = 0; i < 4; i++)
		{
			Tracker.Look l = t.catchUp(game, false, true);
			said = l.words != null ? l.words : said;
		}
		assertEquals("back at Rune Mysteries", line(r, "Rune Mysteries", 1), t.current());
		assertTrue(said, said != null && said.contains("Back to the plan"));
		// Nothing moves without a new number, and nothing flickers.
		int at = t.position();
		for (int i = 0; i < 20; i++)
		{
			assertFalse(t.catchUp(game, false, true).changed());
		}
		assertEquals(at, t.position());
		// Undo of a move sticks until the game gives a new number, and what the game showed stays ticked.
		number("Dragon Slayer I", 8);
		for (int i = 0; i < 4; i++)
		{
			t.catchUp(game, false, true);
		}
		assertEquals("Dragon Slayer I", t.current().title);
		assertTrue(t.canUndo());
		t.undo();
		assertEquals("back where the plan stood", line(r, "Rune Mysteries", 1), t.current());
		assertEquals(Tracker.Tick.DONE, t.tick(index(r, "Dragon Slayer I", 25)));
		for (int i = 0; i < 10; i++)
		{
			t.catchUp(game, false, true);
		}
		assertEquals(line(r, "Rune Mysteries", 1), t.current());
		// Just after signing in the numbers still arrive: a rising number is no reason to go anywhere.
		Tracker s = new Tracker(r);
		TestData.Game late = new TestData.Game();
		s.settling(true);
		s.catchUp(late, true, true);
		s.catchUp(late, true, true);
		late.numbers.put(DRAGON_SLAYER, 1);
		late.started.add("DRAGON_SLAYER_I");
		for (int i = 0; i < 6; i++)
		{
			assertNull(s.catchUp(late, false, true).followed);
		}
		assertEquals("ticked, but the plan stays", line(r, "Rune Mysteries", 1), s.current());
		assertEquals(Tracker.Tick.DONE, s.tick(index(r, "Dragon Slayer I", 1)));
	}

	@Test
	public void goesBackWhenALineWasPassedOnAGuess()
	{
		Route r = route(visit("Rune Mysteries", "1-4"), visit("Cook's Assistant", "1-5"));
		Tracker t = new Tracker(r);
		// We thought we saw the player do the first step of Rune Mysteries: a guess.
		t.advance(game, -1, true);
		t.advance(game, -1, true);
		assertEquals(1, t.position());
		assertFalse(t.byGame(0));
		Tracker.Look look = look(t, true);
		assertEquals("the game lists the quest as not started", 1, look.reopened);
		assertEquals(0, t.position());
		// The player's own tick is never taken back: one line says so.
		t.toggle(index(r, "Cook's Assistant", 1));
		Tracker.Look doubt = look(t, true);
		assertEquals(1, doubt.doubtful);
		assertEquals(Tracker.Tick.DONE, t.tick(index(r, "Cook's Assistant", 1)));
		assertTrue(doubt.words, doubt.words.contains("Mark as not done"));
		assertEquals("said once", null, look(t, true).words);
	}

	@Test
	public void iAmHereTicksTheEarlierStepsOfThatQuestOnly()
	{
		Route r = route(visit("Cook's Assistant", "1-2"), visit("Rune Mysteries", "1-2"), visit("Cook's Assistant", "3-5"));
		Tracker t = new Tracker(r);
		t.here(index(r, "Cook's Assistant", 4));
		assertEquals(line(r, "Cook's Assistant", 4), t.current());
		assertTrue(t.byHand(index(r, "Cook's Assistant", 1)));
		assertTrue(t.byHand(index(r, "Cook's Assistant", 3)));
		assertEquals(Tracker.Tick.OPEN, t.tick(index(r, "Rune Mysteries", 1)));
		assertEquals(Tracker.Tick.OPEN, t.tick(index(r, "Cook's Assistant", 5)));
		t.undo();
		assertEquals(0, t.count(Tracker.Tick.DONE));
	}

	private static String diaryRoute(boolean ids)
	{
		return "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":["
			+ "{\"n\":1,\"place\":\"Musa Point\",\"at\":[2920,3160,0],\"travel\":\"Boat\",\"pickups\":[{\"item\":\"Rope\",\"quantity\":1,\"how\":\"shop\",\"quests\":[\"Karamja Diary: Easy 2\"]}],\"visits\":["
			+ "{\"quest\":\"Karamja Diary: Easy 1\",\"kind\":\"diary\"" + (ids ? ",\"task\":\"KE1\"" : "") + ",\"extra\":[{\"text\":\"" + TASK_1 + "\"}]},"
			+ "{\"quest\":\"Karamja Diary: Easy 2\",\"kind\":\"diary\"" + (ids ? ",\"task\":\"KE2\"" : "") + ",\"extra\":[{\"text\":\"" + TASK_2 + "\"}]}]},"
			+ "{\"n\":2,\"place\":\"Brimhaven\",\"at\":[2760,3180,0],\"visits\":["
			+ "{\"quest\":\"Karamja Diary: Easy 3\",\"kind\":\"diary\",\"extra\":[{\"text\":\"" + (ids ? "Other words than the game has." : TASK_3) + "\"" + (ids ? ",\"task\":\"KE3\"" : "") + "}]},"
			+ "{\"quest\":\"Karamja Diary: Easy reward\",\"kind\":\"diary\"" + (ids ? ",\"reward\":\"Karamja Easy\"" : "") + ",\"extra\":[{\"text\":\"Collect the Karamja gloves 1 from Pirate Jackie the Fruit.\"}]},"
			+ "{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]}]}";
	}

	private static final String TASK_1 = task("KE1");
	private static final String TASK_2 = task("KE2");
	private static final String TASK_3 = task("KE3");

	private static String task(String id)
	{
		// The words as the plugin's own steps have them, so that an old route can be read by them.
		Route r = Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[{\"n\":1,\"place\":\"A\",\"at\":[1,1,0],\"visits\":[{\"quest\":\"x\",\"kind\":\"diary\",\"task\":\"" + id + "\",\"extra\":[{\"text\":\"x\"}]}]}]}"), GUIDE);
		assertEquals("Karamja Easy", r.lines.get(0).tier);
		return GUIDE.taskText(id).replace("\"", "'");
	}

	@Test
	public void diaryTasksAreReadFromTheGameItself()
	{
		Route r = Route.of(RouteFile.parse(GSON, diaryRoute(true)), GUIDE);
		Tracker t = new Tracker(r);
		assertNull("not looked at yet", t.diary(2));
		// Four of the ten were done before, two of them in this route.
		game.diaries.add("KE1");
		game.diaries.add("KE3");
		game.diaries.add("KE7");
		game.diaries.add("KE9");
		Tracker.Look look = look(t, true);
		Line first = r.lines.stream().filter(l -> "KE1".equals(l.task)).findFirst().get();
		Line second = r.lines.stream().filter(l -> "KE2".equals(l.task)).findFirst().get();
		Line third = r.lines.stream().filter(l -> "KE3".equals(l.task)).findFirst().get();
		assertEquals(Tracker.Tick.DONE, t.tick(r.lines.indexOf(first)));
		assertEquals(Tracker.Tick.DONE, t.tick(r.lines.indexOf(third)));
		assertEquals(Tracker.Tick.OPEN, t.tick(r.lines.indexOf(second)));
		assertEquals(2, look.ticked);
		assertEquals("the plan stands at the journey to the stop where a task is open", Line.Kind.TRAVEL, t.current().kind);
		int open = t.position();
		while (r.lines.get(open).kind != Line.Kind.STEP || t.tick(open) != Tracker.Tick.OPEN)
		{
			open++;
		}
		assertEquals("and the first open step after it is that task", second, r.lines.get(open));
		assertEquals(Boolean.TRUE, t.diary(r.lines.indexOf(first)));
		assertEquals(Boolean.FALSE, t.diary(r.lines.indexOf(second)));
		assertNull("not a diary line", t.diary(r.lines.size() - 1));
		assertEquals(" (done in the game)", new View(t, null, new java.util.HashMap<>(), false).diary(r.lines.indexOf(first)));
		assertEquals(" (open in the game)", new View(t, null, new java.util.HashMap<>(), false).diary(r.lines.indexOf(second)));
		// Done elsewhere while the route is under way: passed at once, with the rope that only this task wanted and the boat to a stop with nothing left.
		game.diaries.add("KE2");
		Tracker.Look next = look(t, false);
		assertEquals(Tracker.Tick.DONE, t.tick(r.lines.indexOf(second)));
		assertEquals("the task, its rope and the journey", 3, next.ticked);
		assertEquals("Karamja Diary: Easy reward", t.current().title);
		// The reward is collected: that line is done.
		game.diaries.add("Karamja Easy");
		look(t, false);
		assertEquals("Rune Mysteries", t.current().title);
	}

	@Test
	public void aCollectedRewardMeansEveryTaskOfItsTier()
	{
		Route r = Route.of(RouteFile.parse(GSON, diaryRoute(true)), GUIDE);
		Tracker t = new Tracker(r);
		game.diaries.add("Karamja Easy");
		look(t, true);
		assertTrue(r.lines.stream().filter(l -> l.task != null).allMatch(l -> t.tick(r.lines.indexOf(l)) == Tracker.Tick.DONE));
		assertEquals("Rune Mysteries", t.current().title);
		// Another account has done nothing of it: its own place, nothing ticked.
		TestData.Game other = new TestData.Game();
		Tracker fresh = new Tracker(r);
		fresh.catchUp(other, true, true);
		assertEquals(0, fresh.catchUp(other, true, true).ticked);
		assertEquals(0, fresh.count(Tracker.Tick.DONE));
	}

	@Test
	public void anOlderRouteWithoutIdsIsReadByItsWords()
	{
		Route r = Route.of(RouteFile.parse(GSON, diaryRoute(false)), GUIDE);
		assertEquals("KE1", r.lines.stream().filter(l -> l.title.endsWith("Easy 1")).findFirst().get().task);
		assertEquals("KE3", r.lines.stream().filter(l -> l.title.endsWith("Easy 3")).findFirst().get().task);
		assertEquals("Karamja Easy", r.lines.stream().filter(l -> l.title.endsWith("reward")).findFirst().get().task);
		// Words that are not the task's: not certain, so it stays a line that only the player can tick.
		Route odd = Route.of(RouteFile.parse(GSON, diaryRoute(false).replace(TASK_2, "Something else entirely.")), GUIDE);
		assertNull(odd.lines.stream().filter(l -> l.title.endsWith("Easy 2")).findFirst().get().task);
		Tracker t = new Tracker(r);
		game.diaries.add("KE1");
		assertEquals(1, look(t, true).ticked);
		assertTrue("advance passes a marked task as well", t.proven(r.lines.stream().filter(l -> "KE1".equals(l.task)).findFirst().get(), game));
	}
}
