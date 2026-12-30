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
		c.setup(Conductor.Guiding.HELPER, true);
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

	/** Ticks until the next request, at most this many; the request must be for this quest. */
	private int untilAsked(List<String> quest, int most)
	{
		for (int i = 1; i <= most; i++)
		{
			String asked = c.tick(quest);
			if (asked != null)
			{
				assertEquals(quest.get(0), asked);
				return i;
			}
		}
		return -1;
	}

	@Test
	public void asksOnceForEachQuest()
	{
		ask(COOK);
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			assertNull("it shows the quest: nothing more to ask", c.tick(COOK));
		}
		ask(RUNE);
		assertNull(c.tick(RUNE));
		assertFalse(c.paused());
	}

	/**
	 * The Quest Helper of the Plugin Hub does not listen to other plugins. It guides all the same: the player opens the quest there by
	 * hand. We ask for that only in the first moments of a part: after that we cannot know whether it is open, and say nothing wrong.
	 */
	@Test
	public void guidesAlsoWhenNobodyAnswers()
	{
		assertEquals("Cook's Assistant", c.tick(COOK));
		assertTrue(c.guides());
		assertEquals("Cook's Assistant", c.quest());
		assertNull("an answer may still come", c.toOpen());
		assertEquals("asked again, in case the first request was lost", Conductor.PATIENCE, untilAsked(COOK, 99));
		assertTrue(c.guides());
		assertNull("one lost request says little", c.toOpen());
		assertEquals(Conductor.PAUSES[1], untilAsked(COOK, 99));
		assertEquals("two requests without a word: the player opens it by hand", "Cook's Assistant", c.toOpen());
		assertNull(c.fallback());
		assertFalse("nobody chose anything", c.paused());
		int asked = 3;
		for (int i = 0; i < 10 * Conductor.SLOW; i++)
		{
			asked += c.tick(COOK) == null ? 0 : 1;
			assertTrue("whatever happens, it guides", c.guides());
		}
		assertTrue("again and again, but slowly: " + asked, asked > Conductor.PAUSES.length + 5 && asked < Conductor.PAUSES.length + 12);
		assertNull("the first moments are over", c.toOpen());
		assertEquals("the calm line stays", "Cook's Assistant", c.quest());
		// It never answers, so for the next quest there is nothing to wait for. It is asked all the same: a newer version may listen.
		assertEquals("Rune Mysteries", c.tick(RUNE));
		assertEquals("Rune Mysteries", c.toOpen());
		// And when it does, there is nothing to open by hand.
		c.answered("Rune Mysteries", false);
		assertTrue(c.guides());
		assertNull(c.toOpen());
	}

	/**
	 * A Quest Helper that listens gives no answer: the request was lost, as happens while the game loads a new area, or the helper was slow
	 * to start. It is asked again with growing pauses, and for as long as it takes. Quest Helper guides all the while.
	 */
	@Test
	public void asksAgainWithGrowingPauses()
	{
		ask(COOK);
		assertEquals("Rune Mysteries", c.tick(RUNE));
		for (int pause : Conductor.PAUSES)
		{
			assertEquals(pause, untilAsked(RUNE, 999));
			assertTrue(c.guides());
			assertNull("it listens: nothing to open by hand", c.toOpen());
			assertNull(c.fallback());
		}
		assertEquals("and slowly from then on", Conductor.SLOW, untilAsked(RUNE, 999));
		assertEquals(Conductor.SLOW, untilAsked(RUNE, 999));
		assertTrue(c.guides());
		c.answered("Rune Mysteries", false);
		assertEquals("it shows the quest: nothing more to ask", -1, untilAsked(RUNE, 3 * Conductor.SLOW));
	}

	/**
	 * Quest Helper closes in the middle of a quest and opens again, says that it shows nothing, or answers late: between two steps of a
	 * quest none of that changes who guides. Our own steps never come up, and nothing waits for the player.
	 */
	@Test
	public void nothingBetweenTwoStepsChangesWhoGuides()
	{
		ask(COOK);
		for (int round = 0; round < 6; round++)
		{
			c.answered(null, false);
			assertTrue(c.guides());
			assertFalse(c.paused());
			assertNull(c.toOpen());
			assertNull(c.fallback());
			int waited = untilAsked(COOK, 999);
			assertTrue("asked again, after a pause: " + waited, waited >= Conductor.PATIENCE && waited <= Conductor.SLOW);
			assertTrue(c.guides());
			if (round % 2 == 0)
			{
				c.answered(null, false); // it has nothing to show right now
				assertTrue(c.guides());
			}
			c.answered("Cook's Assistant", false);
			assertTrue(c.guides());
			assertEquals("Cook's Assistant", c.quest());
		}
		// Our own path took the place of Quest Helper's, so it is asked again: also that changes nothing on screen.
		c.again();
		assertTrue(c.guides());
		assertEquals("Cook's Assistant", c.quest());
		assertNull(c.toOpen());
		assertEquals("Cook's Assistant", c.tick(COOK));
		assertTrue(c.guides());
	}

	/** Right after signing in nothing was asked yet: Quest Helper guides from the first tick. */
	@Test
	public void guidesFromTheFirstTick()
	{
		c = new Conductor();
		c.setup(Conductor.Guiding.HELPER, true);
		for (int i = 0; i < Conductor.SETTLE; i++)
		{
			assertNull(c.tick(COOK));
			assertTrue(c.guides());
			assertNull(c.toOpen());
		}
	}

	/** Our own steps: because the player wants them, or because Quest Helper is not there. Only the second is worth a word. */
	@Test
	public void ownStepsAskNothing()
	{
		c.setup(Conductor.Guiding.OWN, true);
		assertNull(c.tick(COOK));
		assertFalse(c.guides());
		assertNull(c.toOpen());
		assertNull(c.fallback());
		c.setup(Conductor.Guiding.HELPER, false);
		assertNull(c.tick(COOK));
		assertFalse(c.guides());
		assertNull(c.toOpen());
		assertEquals(Conductor.NOT_THERE, c.fallback());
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

	/**
	 * Quest Helper closes a quest by itself when it is finished. Until the route has moved on, a tick or two later, nothing changes on
	 * screen, and the finished quest is not asked for again.
	 */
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
		assertTrue(c.guides());
		assertNull(c.toOpen());
		assertEquals("not asked for again", -1, untilAsked(COOK, 3 * Conductor.SLOW));
		assertTrue(c.guides());
		ask(RUNE);
	}

	/** Our request was lost and Quest Helper opened the quest it had before: that is not the player choosing another quest. */
	@Test
	public void theOldQuestOpeningAgainIsNotAChoice()
	{
		assertEquals("Cook's Assistant", c.tick(COOK));
		c.answered("Cook's Assistant", false);
		assertEquals("Rune Mysteries", c.tick(RUNE));
		c.answered(null, false);
		c.answered("Cook's Assistant", false);
		assertFalse("the route does not wait", c.paused());
		assertTrue(c.guides());
		assertEquals("asked again at once", "Rune Mysteries", c.tick(RUNE));
		c.answered("Rune Mysteries", false);
		assertTrue(c.shows());
		// Now it has shown ours: going back to the old quest is the player's doing.
		c.answered("Cook's Assistant", false);
		assertTrue(c.paused());
		assertEquals("Cook's Assistant", c.chosen());
	}

	/** Quest Helper keeps opening its old quest: no tug of war. */
	@Test
	public void doesNotFightOverTheOldQuest()
	{
		assertEquals("Cook's Assistant", c.tick(COOK));
		c.answered("Cook's Assistant", false);
		assertEquals("Rune Mysteries", c.tick(RUNE));
		int asked = 0;
		for (int i = 0; i < 40; i++)
		{
			c.answered("Cook's Assistant", false);
			asked += c.tick(RUNE) == null ? 0 : 1;
		}
		assertFalse(c.paused());
		assertTrue("asked " + asked + " times in 40 ticks", asked >= 2 && asked <= 4);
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
		assertNull(c.toOpen());
		assertEquals(Conductor.NO_GUIDE, c.fallback());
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
