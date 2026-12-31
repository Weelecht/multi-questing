package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GUIDE;
import static com.osrsquestplanner.TestData.route;
import static com.osrsquestplanner.TestData.visit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Test;

/**
 * Steps that only gather a known number of a thing: the three goblin mails of Goblin Diplomacy. Each crate ticks when the game says it
 * is searched, in any order; three mails carried, in whatever colour, end the gathering wherever they came from; and nothing else is
 * ever proven by what is carried. Made-up characters only.
 */
public class GatherTest
{
	private static final String QUEST = "Goblin Diplomacy";
	private static final int MAIN = 2378;
	/** The crates: north of the generals' hut (our step 3), the west hut (4), up the ladder (5). */
	private static final int NORTH = 2379;
	private static final int WEST = 2380;
	private static final int UP = 2381;
	private static final int BROWN = 288;
	private static final int ORANGE = 286;
	private static final int BLUE = 287;

	private final TestData.Game game = new TestData.Game();
	private final Route route = route(visit(QUEST, "1-8"));

	private int index(int step)
	{
		for (int i = 0; i < route.lines.size(); i++)
		{
			Line l = route.lines.get(i);
			if (l.title.equals(QUEST) && l.step != null && l.step.n == step)
			{
				return i;
			}
		}
		throw new AssertionError("step " + step);
	}

	/** Two looks: a sign counts when it is there twice in a row. */
	private static void look(Tracker t, Facts facts)
	{
		t.catchUp(facts, false, true);
		t.catchUp(facts, false, true);
	}

	/** The steps of 1 to 8 that are ticked. */
	private List<Integer> done(Tracker t)
	{
		List<Integer> out = new ArrayList<>();
		for (int n = 1; n <= 8; n++)
		{
			if (t.tick(index(n)) == Tracker.Tick.DONE)
			{
				out.add(n);
			}
		}
		return out;
	}

	private void carry(int... idsAndAmounts)
	{
		game.bag.clear();
		for (int i = 0; i < idsAndAmounts.length; i += 2)
		{
			game.bag.put(idsAndAmounts[i], idsAndAmounts[i + 1]);
		}
	}

	private void number(int value)
	{
		game.numbers.put(-MAIN, value);
		game.started.add("GOBLIN_DIPLOMACY");
	}

	private String box()
	{
		return Gather.counts(route, index(1), index(5) + 1, game).stream().map(Gather.Count::words).collect(Collectors.joining("; "));
	}

	@Test
	public void eachCrateTicksWhenItsMailIsTakenInAnyOrder()
	{
		int[][] orders = {{NORTH, WEST, UP}, {NORTH, UP, WEST}, {WEST, NORTH, UP}, {WEST, UP, NORTH}, {UP, NORTH, WEST}, {UP, WEST, NORTH}};
		for (int[] order : orders)
		{
			game.numbers.clear();
			Tracker t = new Tracker(route);
			carry();
			look(t, game);
			assertEquals(Arrays.asList(), done(t));
			List<Integer> want = new ArrayList<>();
			want.add(1);
			for (int k = 0; k < 3; k++)
			{
				game.numbers.put(-order[k], 1);
				carry(BROWN, k + 1);
				assertEquals("one look is not enough", 0, t.catchUp(game, false, true).ticked);
				t.catchUp(game, false, true);
				want.add(order[k] == NORTH ? 3 : order[k] == WEST ? 4 : 5);
				if (k == 2)
				{
					want.add(2);
				}
				assertEquals(Arrays.toString(order) + " after crate " + (k + 1), want.stream().sorted().collect(Collectors.toList()), done(t));
				assertEquals("Goblin mail: " + (k + 1) + " of 3", box());
			}
			assertEquals("dyeing and the generals are not behind", Tracker.Tick.OPEN, t.tick(index(6)));
		}
	}

	@Test
	public void aMailDyedInBetweenStillCounts()
	{
		Tracker t = new Tracker(route);
		game.numbers.put(-UP, 1);
		game.numbers.put(-WEST, 1);
		carry(BROWN, 2);
		look(t, game);
		assertEquals(Arrays.asList(1, 4, 5), done(t));
		carry(BROWN, 1, BLUE, 1);
		look(t, game);
		assertEquals(Arrays.asList(1, 4, 5), done(t));
		assertEquals("Goblin mail: 2 of 3", box());
		game.numbers.put(-NORTH, 1);
		carry(BROWN, 2, BLUE, 1);
		look(t, game);
		assertEquals(Arrays.asList(1, 2, 3, 4, 5), done(t));
		assertEquals("Goblin mail: 3 of 3", box());
	}

	@Test
	public void mailsBroughtAlongCountInEveryFormAndTheCratesNeedNoVisit()
	{
		Tracker t = new Tracker(route);
		carry(BROWN, 2);
		look(t, game);
		assertEquals("two are not three", Arrays.asList(), done(t));
		carry(BROWN, 1, ORANGE, 1, BLUE, 1);
		assertEquals("one look is not enough", 0, t.catchUp(game, false, true).ticked);
		t.catchUp(game, false, true);
		assertEquals("no crate was searched: the mails are there all the same", Arrays.asList(1, 2, 3, 4, 5), done(t));
		assertEquals("Goblin mail: 3 of 3", box());
		// Worn counts like carried for Facts.carried; nothing about dyeing or the generals follows.
		assertFalse(QuestProgress.stepProven(route.lines.get(index(6)), game));
		assertFalse(QuestProgress.stepProven(route.lines.get(index(7)), game));
	}

	@Test
	public void onlyAsManyOfEachColourCountAsTheQuestWants()
	{
		Tracker t = new Tracker(route);
		// The quest wants one orange, one blue and one brown: a second orange one is of no use, and it cannot be dyed back.
		carry(ORANGE, 3);
		look(t, game);
		assertEquals(Arrays.asList(), done(t));
		assertEquals("Goblin mail: 1 of 3", box());
		carry(ORANGE, 2, BLUE, 2);
		look(t, game);
		assertEquals(Arrays.asList(), done(t));
		assertEquals("Goblin mail: 2 of 3", box());
		carry(ORANGE, 2, BLUE, 2, BROWN, 1);
		look(t, game);
		assertEquals(Arrays.asList(1, 2, 3, 4, 5), done(t));
	}

	@Test
	public void aMailDroppedLaterOpensNothingAgainButTheBoxSaysItIsMissing()
	{
		Tracker t = new Tracker(route);
		for (int crate : new int[]{NORTH, WEST, UP})
		{
			game.numbers.put(-crate, 1);
		}
		carry(BROWN, 3);
		look(t, game);
		assertEquals(Arrays.asList(1, 2, 3, 4, 5), done(t));
		carry(BROWN, 2);
		look(t, game);
		look(t, game);
		assertEquals("the crates are searched: that does not change", Arrays.asList(1, 2, 3, 4, 5), done(t));
		assertEquals("Goblin mail: 2 of 3", box());
		// The same for mails that were brought along: what was ticked on the game's word stays.
		game.numbers.clear();
		Tracker other = new Tracker(route);
		carry(BROWN, 3);
		look(other, game);
		assertEquals(Arrays.asList(1, 2, 3, 4, 5), done(other));
		carry(BROWN, 2);
		look(other, game);
		look(other, game);
		assertEquals(Arrays.asList(1, 2, 3, 4, 5), done(other));
		assertEquals("Goblin mail: 2 of 3", box());
	}

	@Test
	public void inTheBankTheyAreNotGatheredYetButNeedNoSearch()
	{
		Tracker t = new Tracker(route);
		game.bank = new HashMap<>();
		game.bank.put(BROWN, 2);
		game.bank.put(BLUE, 1);
		carry();
		look(t, game);
		assertEquals("not with the player: nothing is ticked", Arrays.asList(), done(t));
		assertEquals("Goblin mail: 0 of 3 with you, the rest is in your bank. Take it out: no need to get it again.", box());
		game.bank.put(BROWN, 1);
		game.bank.remove(BLUE);
		carry(BROWN, 1);
		assertEquals("Goblin mail: 1 of 3 with you, 1 more in your bank", box());
		// Taken out: now they are gathered.
		game.bank.clear();
		carry(BROWN, 2, BLUE, 1);
		look(t, game);
		assertEquals(Arrays.asList(1, 2, 3, 4, 5), done(t));
		// A bank that was never opened says nothing.
		game.bank = null;
		carry(BROWN, 1);
		assertEquals("Goblin mail: 1 of 3", box());
	}

	@Test
	public void signingInAgainHalfwayKeepsWhatWasTickedAndTicksNothingMore()
	{
		Tracker t = new Tracker(route);
		game.numbers.put(-UP, 1);
		game.numbers.put(-NORTH, 1);
		carry(BROWN, 1, ORANGE, 1);
		look(t, game);
		assertEquals(Arrays.asList(1, 3, 5), done(t));
		// The client is closed and opened again: the place is read back, and for a moment the game shows an empty inventory.
		Tracker again = new Tracker(route);
		assertTrue(again.restore(t.save()));
		again.lookAfresh();
		carry();
		again.catchUp(game, true, true);
		again.catchUp(game, true, true);
		assertEquals(Arrays.asList(1, 3, 5), done(again));
		carry(BROWN, 1, ORANGE, 1);
		look(again, game);
		assertEquals(Arrays.asList(1, 3, 5), done(again));
		// A route loaded afresh, with nothing kept: the game's own numbers tick the two crates again, and the count is as it is.
		Tracker fresh = new Tracker(route);
		fresh.catchUp(game, true, true);
		fresh.catchUp(game, true, true);
		assertEquals(Arrays.asList(1, 3, 5), done(fresh));
		assertEquals("Goblin mail: 2 of 3", box());
		game.numbers.put(-WEST, 1);
		carry(BROWN, 2, ORANGE, 1);
		look(fresh, game);
		assertEquals(Arrays.asList(1, 2, 3, 4, 5), done(fresh));
	}

	@Test
	public void onceAMailIsHandedInTheCountIsAboutWhatIsStillWanted()
	{
		// The generals have the orange mail: a blue and a brown one are still wanted. An orange one left over is nothing.
		number(4);
		Tracker t = new Tracker(route);
		carry(BROWN, 1, ORANGE, 1);
		look(t, game);
		assertEquals("the generals were shown the first mail, the crates are another matter", Arrays.asList(1, 7), done(t));
		assertEquals("Goblin mail: 1 of 2", box());
		carry(BROWN, 1, BLUE, 1);
		look(t, game);
		assertEquals(Arrays.asList(1, 2, 3, 4, 5, 7), done(t));
		assertEquals("Goblin mail: 2 of 2", box());
		// Only the brown one is left to show.
		number(5);
		Tracker last = new Tracker(route);
		carry(BLUE, 2);
		look(last, game);
		assertEquals(Arrays.asList(1, 6, 7), done(last));
		assertEquals("Goblin mail: 0 of 1", box());
		carry(BROWN, 1);
		look(last, game);
		assertEquals(Arrays.asList(1, 2, 3, 4, 5, 6, 7), done(last));
		// The quest is done with them: three mails in the pack say nothing any more, and the box is silent.
		number(6);
		carry(BROWN, 3);
		assertFalse(Gather.done(GUIDE.quest(QUEST).step(3), game));
		assertEquals("", box());
	}

	@Test
	public void nothingElseIsEverProvenByWhatIsCarried()
	{
		// Each such step is written down by hand, with the numbers during which nothing of the thing is handed in.
		for (Guide.Quest q : GUIDE.quests())
		{
			for (Guide.Step s : q.all())
			{
				if (!Gather.tells(s))
				{
					continue;
				}
				assertEquals(q.name + " step " + s.n, QUEST, q.name);
				assertTrue("only the gathering", s.n >= 1 && s.n <= 5);
				for (Guide.Gathered g : s.gather)
				{
					assertFalse(q.name + " step " + s.n + ": a count needs the numbers during which it holds", g.when.isEmpty());
				}
			}
		}
		// A step without such an entry: carrying everything it names proves nothing.
		Guide.Step dye = GUIDE.quest(QUEST).step(6);
		carry(BROWN, 3, 1769, 1, 1767, 1);
		assertFalse(Gather.done(dye, game));
		assertFalse(QuestProgress.shown(GUIDE.quest(QUEST), dye, game));
	}

	@Test
	public void theBoxCountsThemForTheStepAndForTheWholePartWhileQuestHelperLeads()
	{
		carry(BROWN, 1, BLUE, 1);
		Tracker t = new Tracker(route);
		Bag bag = new Bag();
		bag.carried(new HashMap<>(game.bag));
		Shown s = Shown.of(t, bag, null);
		// The step itself (heading to the village is for the crates), and the part from its first to its last line.
		s.gathered = Gather.counts(route, t.position(), t.position() + 1, game);
		assertTrue(TestData.box(s, false), TestData.box(s, false).contains("\nGoblin mail: 2 of 3\n"));
		assertEquals("each thing once for the whole part", 1, Gather.counts(route, route.startOfRun(t.position()), route.endOfRun(t.position()), game).size());
		assertEquals("no step of this line gathers", 0, Gather.counts(route, index(6), index(8) + 1, game).size());
		Shown other = Shown.of(t, bag, null);
		other.gathered = Gather.counts(route, t.position(), t.position() + 1, game);
		assertTrue(s.same(other));
		carry(BROWN, 2, BLUE, 1);
		other.gathered = Gather.counts(route, t.position(), t.position() + 1, game);
		assertFalse("a mail more is something to draw again", s.same(other));
	}
}
