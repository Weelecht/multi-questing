package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.route;
import static com.osrsquestplanner.TestData.visit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.List;
import org.junit.Before;
import org.junit.Test;

/** Working together with Quest Helper: asking for a quest, leaving the player's own choice alone, and noticing that a visit is over. */
public class GuidingTest
{
	private static final List<String> COOK = Collections.singletonList("Cook's Assistant");
	private static final List<String> RUNE = Collections.singletonList("Rune Mysteries");
	private static final List<String> NONE = Collections.emptyList();
	private Conductor c;

	@Before
	public void signedIn()
	{
		c = new Conductor();
		c.setup(Conductor.Guiding.AUTO, true);
		for (int i = 0; i < Conductor.SETTLE; i++)
		{
			assertNull("asks nothing while Quest Helper is starting up", c.tick(COOK));
		}
	}

	private void ask(List<String> quest)
	{
		assertEquals(quest.get(0), c.tick(quest));
		c.answered(quest.get(0), false);
		assertTrue(c.guides());
	}

	@Test
	public void asksOnceForEachQuest()
	{
		ask(COOK);
		assertNull(c.tick(COOK));
		ask(RUNE);
		assertNull(c.tick(RUNE));
		assertFalse(c.paused());
	}

	@Test
	public void ourOwnMarksWhenNobodyAnswers()
	{
		assertEquals("Cook's Assistant", c.tick(COOK));
		assertFalse(c.guides());
		assertFalse(c.silent());
		for (int i = 0; i < Conductor.PATIENCE; i++)
		{
			assertNull(c.tick(COOK));
		}
		assertTrue(c.silent());
		assertFalse(c.guides());
	}

	@Test
	public void alwaysModeNeedsNoAnswer()
	{
		c.setup(Conductor.Guiding.ALWAYS, true);
		assertEquals("Cook's Assistant", c.tick(COOK));
		assertTrue(c.guides());
	}

	@Test
	public void ownModeAndMissingPluginAskNothing()
	{
		c.setup(Conductor.Guiding.OWN, true);
		assertNull(c.tick(COOK));
		c.setup(Conductor.Guiding.AUTO, false);
		assertNull(c.tick(COOK));
		assertFalse(c.guides());
		assertFalse(c.silent());
	}

	@Test
	public void waitsWhenThePlayerPicksAnotherQuest()
	{
		ask(COOK);
		c.answered("Dragon Slayer I", false);
		assertTrue(c.paused());
		assertEquals("Dragon Slayer I", c.chosen());
		assertNull(c.tick(COOK));
		assertNull("also when the route moves on", c.tick(RUNE));
		c.resume();
		ask(RUNE);
	}

	@Test
	public void goesOnWhenTheRouteReachesThePlayersQuest()
	{
		ask(COOK);
		c.answered("Rune Mysteries", false);
		assertTrue(c.paused());
		assertNull(c.tick(RUNE));
		assertFalse(c.paused());
		assertTrue(c.guides());
	}

	@Test
	public void waitsWhenThePlayerClosesIt()
	{
		ask(COOK);
		for (int i = 0; i < Conductor.PATIENCE; i++)
		{
			c.tick(COOK);
		}
		c.answered(null, false);
		assertTrue(c.paused());
		assertNull(c.chosen());
	}

	/** Closing the quest that is left over does nothing to a pickup, and the next quest is asked for as always. */
	@Test
	public void closingItAtAPickupChangesNothing()
	{
		ask(COOK);
		for (int i = 0; i < Conductor.PATIENCE; i++)
		{
			c.tick(COOK);
		}
		c.tick(NONE);
		c.answered(null, false);
		assertFalse(c.paused());
		assertNull(c.tick(NONE));
		ask(COOK);
	}

	@Test
	public void aFinishedQuestClosesByItself()
	{
		ask(COOK);
		for (int i = 0; i < Conductor.PATIENCE; i++)
		{
			c.tick(COOK);
		}
		c.answered(null, true);
		assertFalse(c.paused());
		ask(RUNE);
	}

	@Test
	public void signingInAgainAsksAgain()
	{
		ask(COOK);
		c.restart();
		c.answered(null, false);
		c.answered("Rune Mysteries", false); // Quest Helper brings back its last quest by itself
		for (int i = 0; i < Conductor.SETTLE; i++)
		{
			assertNull(c.tick(COOK));
		}
		assertFalse(c.paused());
		ask(COOK);
	}

	@Test
	public void nothingToAskWithoutAHelper()
	{
		assertNull(c.tick(NONE));
		assertFalse(c.guides());
	}

	// What Quest Helper shows, and what that says about our visit. The words are Quest Helper's own.
	private static final String FIRST = "Talk to the Guildmaster in the Champions' Guild.";

	/** A quest with made-up words, so that this test does not depend on the texts of either plugin. */
	private static Route visits()
	{
		Route r = route(visit("Dragon Slayer I", "1-2"), visit("Cook's Assistant", "1"), visit("Dragon Slayer I", "3-4"));
		Guide.Quest q = r.lines.get(0).quest;
		q.seen = new java.util.HashMap<>();
		q.seen.put(StepWatch.key("inside"), new int[]{2, 2, 1});
		q.seen.put(StepWatch.key("after"), new int[]{3, 3, 1});
		q.seen.put(StepWatch.key("place after"), new int[]{3, 5, 0});
		q.seen.put(StepWatch.key("either"), new int[]{1, 5, 0});
		return r;
	}

	private static StepWatch.Sign watch(StepWatch w, Route r, String words, int ticks)
	{
		StepWatch.Sign s = null;
		for (int i = 0; i < ticks; i++)
		{
			s = w.tick(r, 0, words);
		}
		return s;
	}

	@Test
	public void sureWhenItWentFromInsideToAfterAndStays()
	{
		Route r = visits();
		StepWatch w = new StepWatch();
		assertEquals(StepWatch.Sign.NONE, watch(w, r, "inside", 3));
		assertEquals(StepWatch.Sign.NONE, watch(w, r, "after", StepWatch.STEADY - 1));
		assertEquals(StepWatch.Sign.PROBABLY, watch(w, r, "after", 1));
		assertEquals(StepWatch.Sign.SURE, watch(w, r, "after", StepWatch.CERTAIN - StepWatch.STEADY));
	}

	@Test
	public void onlyProbableWithoutProof()
	{
		Route r = visits();
		assertEquals("never saw the visit itself", StepWatch.Sign.PROBABLY, watch(new StepWatch(), r, "after", 50));
		StepWatch w = new StepWatch();
		watch(w, r, "inside", 3);
		assertEquals("only the place fits", StepWatch.Sign.PROBABLY, watch(w, r, "place after", 50));
		watch(w, r, "inside", 3);
		assertEquals("went back and forth", StepWatch.Sign.PROBABLY, watch(w, r, "after", 50));
		assertEquals("could be either", StepWatch.Sign.NONE, watch(new StepWatch(), r, "either", 50));
		assertEquals("unknown words", StepWatch.Sign.NONE, watch(new StepWatch(), r, "something else", 50));
		assertEquals(StepWatch.Sign.NONE, watch(new StepWatch(), r, null, 50));
	}

	/** textKey in runelite/scripts/lib/guide.mjs must give the same; guide.test.mjs has the same example. */
	@Test
	public void sameKeyAsTheScript()
	{
		assertEquals("-e203h2", StepWatch.key(FIRST));
		assertEquals(StepWatch.key("Talk to <col=ff0000>Bob</col>."), StepWatch.key("talk to bob"));
	}
}
