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
		assertFalse(c.aside());
	}

	/**
	 * The Quest Helper of the Plugin Hub does not listen to other plugins. It guides all the same: the player opens the quest there by
	 * hand. We cannot look into it, so the line that asks for that stays until the player says that it is open: with the Switch button.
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
		assertFalse("nobody chose anything", c.aside());
		int asked = 3;
		for (int i = 0; i < 10 * Conductor.SLOW; i++)
		{
			asked += c.tick(COOK) == null ? 0 : 1;
			assertTrue("whatever happens, it guides", c.guides());
		}
		assertTrue("again and again, but slowly: " + asked, asked > Conductor.PAUSES.length + 5 && asked < Conductor.PAUSES.length + 12);
		assertEquals("for the player who has not opened it yet", "Cook's Assistant", c.toOpen());
		assertEquals("Cook's Assistant", c.press());
		assertNull("pressed: the player has it open", c.toOpen());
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
			assertFalse(c.aside());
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

	/** One tick of the plan standing at this part, with Quest Helper asked what the plan wants there. */
	private String at(Object part, List<String> wanted)
	{
		c.stands(part, false, false);
		return c.tick(wanted, part);
	}

	/**
	 * A quest that the player picks in Quest Helper by their own hand stays: nothing is asked and nothing is closed, for as long as the
	 * plan stands at the same part. The route does not wait for it, and the Switch button draws the eye at once.
	 */
	@Test
	public void aQuestPickedByHandStaysWhileThePlanStandsAtTheSamePart()
	{
		assertEquals("Cook's Assistant", at("part 1", COOK));
		c.answered("Cook's Assistant", false);
		c.answered("Dragon Slayer I", false);
		assertTrue(c.aside());
		assertEquals("Dragon Slayer I", c.chosen());
		assertFalse("the route never pauses by itself", c.paused());
		assertTrue("Quest Helper still leads the quest of the plan", c.guides());
		assertTrue("at once: we know where it stands", c.flash());
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			assertNull(at("part 1", COOK));
			assertNull(c.close());
		}
		assertTrue(c.aside());
		assertTrue(c.flash());
	}

	/**
	 * The plan moves on to another part: the player follows the route, and "always" holds. The look aside is over and Quest Helper goes
	 * to the quest of the new part. Not in the middle of a fight: then when it is over.
	 */
	@Test
	public void goesWithThePlanWhenItMovesOn()
	{
		assertEquals("Cook's Assistant", at("part 1", COOK));
		c.answered("Cook's Assistant", false);
		c.answered("Dragon Slayer I", false);
		assertNull(at("part 1", COOK));
		assertEquals("Rune Mysteries", at("part 2", RUNE));
		assertFalse(c.aside());
		c.answered("Rune Mysteries", false);
		assertTrue(c.shows());
		assertFalse(c.flash());
		// The same in a fight.
		c.answered("Dragon Slayer I", false);
		assertTrue(c.aside());
		for (int i = 0; i < 20; i++)
		{
			c.stands("part 3", true, false);
			assertNull("not in the middle of a fight", c.tick(COOK, "part 3"));
			assertTrue(c.aside());
		}
		assertEquals("Cook's Assistant", at("part 3", COOK));
		assertFalse(c.aside());
	}

	/** The plan moves on to something that is not for Quest Helper: the quest that was looked at is put away after a moment, like any other. */
	@Test
	public void goesWithThePlanToSomethingThatIsNoQuest()
	{
		assertEquals("Cook's Assistant", at("part 1", COOK));
		c.answered("Cook's Assistant", false);
		c.answered("Dragon Slayer I", false);
		assertNull(at("part 1", COOK));
		for (int i = 0; i < Conductor.AWAY; i++)
		{
			assertNull(at("a shop", NONE));
			assertNull("a moment first", c.close());
		}
		assertFalse(c.aside());
		at("a shop", NONE);
		assertEquals("Dragon Slayer I", c.close());
	}

	/**
	 * The quest that the player picked has itself moved on since: they are doing that quest, not only looking at it. Then it stays also
	 * when the plan moves on, and the Switch button goes on drawing the eye. A press is the way back.
	 */
	@Test
	public void staysWhenThePlayerIsDoingTheQuestTheyPicked()
	{
		assertEquals("Cook's Assistant", at("part 1", COOK));
		c.answered("Cook's Assistant", false);
		c.answered("Dragon Slayer I", false);
		c.stands("part 1", false, true);
		assertNull(c.tick(COOK, "part 1"));
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			assertNull("the plan moved on, and they are busy with the other quest", at("part 2", RUNE));
		}
		assertTrue(c.aside());
		assertTrue(c.flash());
		assertEquals("Rune Mysteries", c.toSwitch());
		assertEquals("Rune Mysteries", c.press());
		assertFalse(c.aside());
		// And at something that is no quest it is not put away.
		c.answered("Rune Mysteries", false);
		c.answered("Dragon Slayer I", false);
		c.stands("part 2", false, true);
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			at("a shop", NONE);
			assertNull(c.close());
		}
		assertTrue(c.aside());
	}

	/** Done or Next is the player's own press: they go on with the route, whatever they looked at, and Quest Helper goes with them. */
	@Test
	public void doneOrNextEndsTheLookAside()
	{
		ask(COOK);
		c.answered("Dragon Slayer I", false);
		c.stands("part 1", false, true);
		assertNull(c.tick(COOK));
		c.follow();
		ask(RUNE);
		assertFalse(c.aside());
	}

	/** The player closes the quest that they looked at: nothing is open, and the quest of the plan is asked for at once. */
	@Test
	public void closingTheQuestThatWasLookedAtBringsThePlansBack()
	{
		ask(COOK);
		c.answered("Dragon Slayer I", false);
		assertNull(c.tick(COOK));
		c.answered(null, false);
		assertFalse(c.aside());
		assertEquals("Cook's Assistant", c.tick(COOK));
		c.answered("Cook's Assistant", false);
		assertTrue(c.shows());
	}

	/** Signing out ends the look aside: what Quest Helper opens again after signing in is its own doing. */
	@Test
	public void signingOutEndsTheLookAside()
	{
		ask(COOK);
		c.answered("Dragon Slayer I", false);
		assertTrue(c.aside());
		c.restart();
		assertFalse(c.aside());
		c.answered("Dragon Slayer I", false);
		for (int i = 0; i < Conductor.SETTLE; i++)
		{
			assertNull(c.tick(COOK));
		}
		assertFalse(c.aside());
		assertEquals("Cook's Assistant", c.tick(COOK));
	}

	/**
	 * "Pause the route": the one way to do something else for a while. Quest Helper is left alone, whatever the player opens there:
	 * nothing is asked and nothing is closed, the Switch button is grey and still. "Go on with the route": the quest of the plan is
	 * asked for at once. The route never pauses by itself.
	 */
	@Test
	public void pauseAndGoOn()
	{
		ask(COOK);
		assertFalse(c.paused());
		c.pause();
		assertTrue(c.paused());
		assertFalse("nothing leads while the route is paused", c.guides());
		assertNull(c.toSwitch());
		assertNull(c.press());
		c.answered("Dragon Slayer I", false);
		assertFalse("Quest Helper is the player's alone now", c.aside());
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			assertNull(c.tick(i % 2 == 0 ? COOK : NONE));
			assertNull(c.close());
			assertNull(c.toClose());
			assertFalse(c.flash());
		}
		c.follow();
		assertTrue("Done and Next do not end the pause", c.paused());
		c.restart();
		for (int i = 0; i < Conductor.SETTLE; i++)
		{
			c.tick(COOK);
		}
		assertTrue("nor does signing out", c.paused());
		c.answered("Dragon Slayer I", false);
		c.resume();
		assertFalse(c.paused());
		assertEquals("Cook's Assistant", c.tick(COOK));
		c.answered("Cook's Assistant", false);
		assertTrue(c.shows());
		assertTrue(c.guides());
		// Paused at something that is no quest, with a quest left open: it is put away only after going on.
		c.pause();
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			c.tick(NONE);
			assertNull(c.close());
		}
		c.resume();
		assertEquals(Conductor.AWAY + 1, untilClosed(NONE, 99));
		// Without Quest Helper the button works the same.
		c.setup(Conductor.Guiding.HELPER, false);
		c.pause();
		assertTrue(c.paused());
		assertNull(c.fallback());
		c.resume();
		assertFalse(c.paused());
		assertEquals(Conductor.NOT_THERE, c.fallback());
	}

	@Test
	public void goesOnWhenTheRouteReachesThePlayersQuest()
	{
		ask(COOK);
		c.answered("Rune Mysteries", false);
		assertTrue(c.aside());
		assertNull(c.tick(RUNE));
		assertFalse(c.aside());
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
		assertFalse(c.aside());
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
		assertFalse(c.aside());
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
		assertFalse("the route does not wait", c.aside());
		assertTrue(c.guides());
		assertEquals("asked again at once", "Rune Mysteries", c.tick(RUNE));
		c.answered("Rune Mysteries", false);
		assertTrue(c.shows());
		// Now it has shown ours: going back to the old quest is the player's doing.
		c.answered("Cook's Assistant", false);
		assertTrue(c.aside());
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
		assertFalse(c.aside());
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
		assertFalse(c.aside());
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

	// Quest Helper is on the quest of the plan, or on none.

	/** Ticks until Quest Helper is asked to close a quest, at most this many, or -1. */
	private int untilClosed(List<String> wanted, int most)
	{
		for (int i = 1; i <= most; i++)
		{
			c.tick(wanted);
			if (c.close() != null)
			{
				return i;
			}
		}
		return -1;
	}

	/**
	 * The plan leaves the quest for something that is not for Quest Helper, such as a purchase. After a moment the quest is put away,
	 * and when the plan comes back to it, it is asked for again at once. Closing it was our doing: the route never waits for it.
	 */
	@Test
	public void putsTheQuestAwayWhileThePlanDoesSomethingElse()
	{
		ask(COOK);
		for (int i = 0; i < Conductor.AWAY; i++)
		{
			assertNull(c.tick(NONE));
			assertNull("a moment first, at tick " + i, c.close());
		}
		assertNull(c.tick(NONE));
		assertEquals("Cook's Assistant", c.close());
		c.answered(null, false);
		assertFalse(c.aside());
		assertEquals("it is closed: nothing more to ask", -1, untilClosed(NONE, 3 * Conductor.SLOW));
		assertFalse(c.flash());
		assertEquals("back at the quest: asked for at once", "Cook's Assistant", c.tick(COOK));
		c.answered("Cook's Assistant", false);
		assertTrue(c.shows());
		assertFalse(c.aside());
	}

	/** Back at the quest within a moment, as after a purchase right beside it: the quest never closed, and nothing is asked. */
	@Test
	public void leavesTheQuestOpenWhenThePlanIsBackAtOnce()
	{
		ask(COOK);
		for (int round = 0; round < 5; round++)
		{
			for (int i = 0; i < Conductor.AWAY; i++)
			{
				assertNull(c.tick(NONE));
				assertNull(c.close());
			}
			assertNull("it shows the quest still", c.tick(COOK));
			assertNull(c.close());
		}
		assertTrue(c.shows());
	}

	/** The plan was back at the quest just as it closed on our request: asked for again at once, not after a long pause. */
	@Test
	public void ourOwnCloseIsNotThePlayersDoing()
	{
		ask(COOK);
		assertEquals(Conductor.AWAY + 1, untilClosed(NONE, 99));
		assertNull("it shows the quest still, as far as we know", c.tick(COOK));
		c.answered(null, false);
		assertFalse(c.aside());
		assertEquals("Cook's Assistant", c.tick(COOK));
		c.answered("Cook's Assistant", false);
		assertTrue(c.shows());
	}

	/** Quest Helper does not close it: asked a few times with pauses between, then left alone. A new change of the plan begins anew. */
	@Test
	public void doesNotPullAtAQuestThatStaysOpen()
	{
		ask(COOK);
		int asked = 0;
		int last = 0;
		for (int i = 1; i <= 6 * Conductor.SLOW; i++)
		{
			c.tick(NONE);
			if (c.close() != null)
			{
				assertTrue("a pause before each repeat", asked == 0 || i - last >= Conductor.PATIENCE);
				asked++;
				last = i;
				c.answered("Cook's Assistant", false);
			}
		}
		assertEquals(Conductor.STOPS, asked);
		assertFalse(c.aside());
		assertNull(c.tick(COOK));
		assertEquals("after the plan was at the quest again", Conductor.AWAY + 1, untilClosed(NONE, 99));
	}

	/** What the player opened in Quest Helper by their own hand stays open, also while the plan is at something that is not for it. */
	@Test
	public void leavesAloneWhatThePlayerOpened()
	{
		ask(COOK);
		c.tick(NONE);
		c.answered("Dragon Slayer I", false);
		assertTrue(c.aside());
		assertEquals(-1, untilClosed(NONE, 3 * Conductor.SLOW));
		assertTrue(c.aside());
	}

	/** A quest left over from before, such as the one that Quest Helper opens again after signing in: put away too while the plan is at something else. */
	@Test
	public void putsAwayAQuestLeftOverFromBefore()
	{
		c.restart();
		c.answered("Rune Mysteries", false);
		for (int i = 0; i < Conductor.SETTLE; i++)
		{
			assertNull(c.tick(NONE));
			assertNull(c.close());
		}
		assertFalse(c.aside());
		assertEquals(Conductor.AWAY + 1, untilClosed(NONE, 99));
		assertEquals("Rune Mysteries", c.close());
	}

	/**
	 * The game says that a quest began, and Quest Helper opens that quest by itself: its "Auto start helper", which only acts when no
	 * quest is open there. That is no choice of the player: the route does not wait. The quest is put away after a moment, or the
	 * plan's own quest is asked for again.
	 */
	@Test
	public void aQuestThatOpensByItselfIsNoChoiceOfThePlayer()
	{
		ask(COOK);
		assertEquals(Conductor.AWAY + 1, untilClosed(NONE, 99));
		c.answered(null, false);
		c.tick(NONE);
		c.began();
		c.answered("Sheep Shearer", false);
		assertFalse(c.aside());
		assertEquals(Conductor.AWAY + 1, untilClosed(NONE, 99));
		assertEquals("Sheep Shearer", c.close());
		c.answered(null, false);
		// While the plan is at a quest and Quest Helper has none open for a moment.
		assertEquals("Cook's Assistant", c.tick(COOK));
		c.began();
		c.answered("Sheep Shearer", false);
		assertFalse(c.aside());
		assertEquals("the plan's quest again, at once", "Cook's Assistant", c.tick(COOK));
		c.answered("Cook's Assistant", false);
		assertTrue(c.shows());
		// Without the game's word, some ticks later, it is the player's hand.
		for (int i = 0; i <= Conductor.BEGAN; i++)
		{
			c.tick(COOK);
		}
		c.answered("Sheep Shearer", false);
		assertTrue(c.aside());
	}

	/**
	 * The Quest Helper of the Plugin Hub cannot be told. When the plan leaves a quest for something else, the box asks once, for a short
	 * while, to close it there by hand. Back at the quest it asks to open it again, since we told the player to close it.
	 */
	@Test
	public void asksOnceToCloseItWhereItCannotBeTold()
	{
		assertEquals("Cook's Assistant", c.tick(COOK));
		untilAsked(COOK, 99);
		untilAsked(COOK, 99);
		assertEquals("Cook's Assistant", c.toOpen());
		c.press();
		assertNull(c.toOpen());
		assertNull(c.toClose());
		for (int i = 0; i < Conductor.AWAY; i++)
		{
			c.tick(NONE);
			assertNull("a moment first", c.toClose());
		}
		for (int i = 0; i < Conductor.CLOSE_LINE; i++)
		{
			c.tick(NONE);
			assertEquals("at tick " + i, "Cook's Assistant", c.toClose());
			assertNull("nothing can be asked of it", c.close());
		}
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			c.tick(NONE);
			assertNull("said once", c.toClose());
		}
		c.tick(COOK);
		assertEquals("to open again", "Cook's Assistant", c.toOpen());
		assertTrue(c.flash());
		c.press();
		// The next change: said again, and gone at once when the player closes it from the game's quest list.
		for (int i = 0; i <= Conductor.AWAY; i++)
		{
			c.tick(NONE);
		}
		assertEquals("Cook's Assistant", c.toClose());
		c.shut();
		assertNull(c.toClose());
		// A Quest Helper that listens after all is asked itself, and nothing is left to the player.
		c.answered("Cook's Assistant", false);
		assertTrue(untilClosed(NONE, 99) > 0);
		assertEquals("Cook's Assistant", c.close());
		assertNull(c.toClose());
	}

	/** Our path took the place of Quest Helper's own: the next request asks it to draw its path again, one time. */
	@Test
	public void asksForItsPathAgainAfterOursTookItsPlace()
	{
		ask(COOK);
		assertFalse(c.path());
		c.again();
		assertEquals("Cook's Assistant", c.tick(COOK));
		assertTrue(c.path());
		c.answered("Cook's Assistant", false);
		assertEquals("Rune Mysteries", c.tick(RUNE));
		assertFalse("only that once", c.path());
	}

	// The Switch button.

	/** The switch works by itself: the button never draws the eye, from one quest to the next. */
	@Test
	public void theButtonIsCalmWhileQuestHelperFollows()
	{
		assertEquals("Cook's Assistant", c.tick(COOK));
		assertFalse("asked a moment ago", c.flash());
		c.answered("Cook's Assistant", false);
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			assertNull(c.tick(COOK));
			assertFalse(c.flash());
			assertEquals("there to press all the same", "Cook's Assistant", c.toSwitch());
		}
		assertEquals("Rune Mysteries", c.tick(RUNE));
		assertFalse(c.flash());
		assertNull(c.tick(RUNE));
		assertFalse("the answer is on its way", c.flash());
		c.answered("Rune Mysteries", false);
		for (int i = 0; i < Conductor.SLOW; i++)
		{
			assertNull(c.tick(RUNE));
			assertFalse(c.flash());
		}
		// It closes and opens again between two steps: a moment is not worth a pulse.
		c.answered(null, false);
		assertNull(c.tick(RUNE));
		assertFalse(c.flash());
		c.answered("Rune Mysteries", false);
		assertNull(c.tick(RUNE));
		assertFalse(c.flash());
	}

	/** A request and its repeat get no answer: the button draws the eye, and a press repairs it at once. */
	@Test
	public void aLostSwitchFlashesAndAPressRepairsIt()
	{
		ask(COOK);
		assertEquals("Rune Mysteries", c.tick(RUNE));
		int ticks = 1;
		for (; !c.flash() && ticks < 60; ticks++)
		{
			c.tick(RUNE);
		}
		assertEquals("after the repeat got no answer either", Conductor.LOST + 1, ticks);
		assertNull("it listens: no word about opening it by hand", c.toOpen());
		assertEquals("Rune Mysteries", c.press());
		assertTrue("with its page", c.page());
		assertFalse("pressed: calm at once", c.flash());
		c.answered("Rune Mysteries", false);
		assertTrue(c.shows());
		for (int i = 0; i < Conductor.SLOW; i++)
		{
			assertNull("nothing more to ask", c.tick(RUNE));
			assertFalse(c.flash());
		}
		// Later it shows nothing for a long time, whatever was pressed before: time to press again.
		c.answered(null, false);
		for (int i = 0; i <= Conductor.LOST; i++)
		{
			c.tick(RUNE);
		}
		assertTrue(c.flash());
	}

	/** The player chose another quest in Quest Helper: it stays, and a press is the way back. That quest coming up once more is no new choice. */
	@Test
	public void aPressReturnsFromThePlayersOwnQuest()
	{
		ask(COOK);
		c.answered("Dragon Slayer I", false);
		assertTrue(c.aside());
		assertEquals("still there to press", "Cook's Assistant", c.toSwitch());
		assertTrue("and the button says so at once", c.flash());
		for (int i = 0; i <= Conductor.LOST; i++)
		{
			assertNull(c.tick(COOK));
		}
		assertTrue(c.flash());
		assertEquals("Cook's Assistant", c.press());
		assertFalse(c.aside());
		assertFalse(c.flash());
		assertTrue(c.guides());
		c.answered("Dragon Slayer I", false);
		assertFalse("our request was lost: not the player's choice again", c.aside());
		assertEquals("asked again at once", "Cook's Assistant", c.tick(COOK));
		c.answered("Cook's Assistant", false);
		assertTrue(c.shows());
		assertFalse(c.flash());
		c.answered("Dragon Slayer I", false);
		assertTrue("after it showed ours, going back is the player's doing", c.aside());
	}

	/**
	 * The Quest Helper of the Plugin Hub never says what it shows. The button draws the eye until the player presses it. The press counts
	 * as "it is open there" until the plan wants another quest. Starting the quest from the game's quest list counts the same.
	 */
	@Test
	public void withoutAnAnswerAPressCountsAsOpened()
	{
		assertEquals("Cook's Assistant", c.tick(COOK));
		assertFalse("an answer may still come", c.flash());
		untilAsked(COOK, 99);
		untilAsked(COOK, 99);
		assertFalse(c.heard());
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			c.tick(COOK);
			assertTrue("until it is pressed", c.flash());
			assertEquals("Cook's Assistant", c.toOpen());
		}
		assertEquals("the same request, in case it listens by now", "Cook's Assistant", c.press());
		assertFalse(c.flash());
		assertNull(c.toOpen());
		assertEquals("Cook's Assistant", c.quest());
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			c.tick(COOK);
			assertFalse(c.flash());
			assertNull(c.toOpen());
		}
		// Something to buy in between changes nothing: Quest Helper still has the quest open.
		c.tick(NONE);
		assertFalse(c.flash());
		c.tick(COOK);
		assertFalse(c.flash());
		assertNull(c.toOpen());
		// The next quest of the plan.
		c.tick(RUNE);
		assertTrue(c.flash());
		assertEquals("Rune Mysteries", c.toOpen());
		c.opened("Rune Mysteries");
		assertFalse("started from the game's quest list", c.flash());
		assertNull(c.toOpen());
		c.opened("Cook's Assistant");
		assertTrue("another one started there", c.flash());
		assertEquals("Rune Mysteries", c.toOpen());
		// Started while the plan is at something else, before its quest comes up.
		c.tick(NONE);
		c.opened("Rune Mysteries");
		c.tick(RUNE);
		assertFalse(c.flash());
		assertNull(c.toOpen());
	}

	/** No Quest Helper, our own steps, or a step that is no quest there: nothing to switch to, and a press does nothing. */
	@Test
	public void nothingToSwitchTo()
	{
		c.tick(NONE);
		assertNull(c.toSwitch());
		assertNull(c.press());
		assertFalse(c.flash());
		c.setup(Conductor.Guiding.OWN, true);
		c.tick(COOK);
		assertNull(c.toSwitch());
		assertNull(c.press());
		assertFalse(c.flash());
		c.setup(Conductor.Guiding.HELPER, false);
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			c.tick(COOK);
		}
		assertNull(c.toSwitch());
		assertNull(c.press());
		assertFalse(c.flash());
	}

	/** A quest that Quest Helper closed because it is finished is nothing to press for. */
	@Test
	public void noPulseForAFinishedQuest()
	{
		ask(COOK);
		c.answered(null, true);
		for (int i = 0; i < 3 * Conductor.SLOW; i++)
		{
			assertNull(c.tick(COOK));
			assertFalse(c.flash());
		}
	}

	// Quest Helper's own page.

	/** Once for each part of the plan: with the request that opens the quest, and not again when the player closes it or goes elsewhere. */
	@Test
	public void thePageComesUpOnceForEachPart()
	{
		assertEquals("Cook's Assistant", c.tick(COOK, "part 1", true));
		assertTrue(c.page());
		// The request is lost: its repeat asks for the page as well.
		for (int i = 1; i < Conductor.PATIENCE; i++)
		{
			assertNull(c.tick(COOK, "part 1", true));
		}
		assertEquals("Cook's Assistant", c.tick(COOK, "part 1", true));
		assertTrue(c.page());
		c.answered("Cook's Assistant", false);
		// The player closes the quest there. It is asked for again, without its page.
		c.answered(null, false);
		String again = null;
		for (int i = 0; again == null && i < 60; i++)
		{
			again = c.tick(COOK, "part 1", true);
		}
		assertEquals("Cook's Assistant", again);
		assertFalse("not a second time in this part", c.page());
		c.answered("Cook's Assistant", false);
		for (int i = 0; i < Conductor.SLOW; i++)
		{
			assertNull(c.tick(COOK, "part 1", true));
		}
		// The next part of the same quest, which it shows already: only the page is asked for, one time.
		assertEquals("Cook's Assistant", c.tick(COOK, "part 2", true));
		assertTrue(c.page());
		c.answered("Cook's Assistant", false);
		for (int i = 0; i < Conductor.SLOW; i++)
		{
			assertNull(c.tick(COOK, "part 2", true));
		}
	}

	/** Never during a fight, and not when the player switched it off: the quest opens without its page. After the fight the page comes up. */
	@Test
	public void noPageDuringAFight()
	{
		assertEquals("Cook's Assistant", c.tick(COOK, "part", false));
		assertFalse(c.page());
		c.answered("Cook's Assistant", false);
		for (int i = 0; i < Conductor.SLOW; i++)
		{
			assertNull(c.tick(COOK, "part", false));
		}
		assertEquals("Cook's Assistant", c.tick(COOK, "part", true));
		assertTrue(c.page());
		c.answered("Cook's Assistant", false);
		assertNull(c.tick(COOK, "part", true));
	}

	/** A press always asks for the page: the player wants to see the quest now. Then the part has had its page. */
	@Test
	public void aPressBringsThePage()
	{
		assertEquals("Cook's Assistant", c.tick(COOK, "part", false));
		c.answered("Cook's Assistant", false);
		assertEquals("Cook's Assistant", c.press());
		assertTrue(c.page());
		c.answered("Cook's Assistant", false);
		assertNull("not once more by itself", c.tick(COOK, "part", true));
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
		assertEquals("never saw the visit itself", StepWatch.Sign.PROBABLY, watch(new StepWatch(), r, "after", 2 * StepWatch.CERTAIN - 1));
		assertEquals("but it stays at one exact step after it: the player was further from the start", StepWatch.Sign.SURE, watch(new StepWatch(), r, "after", 2 * StepWatch.CERTAIN));
		assertEquals("never saw it, and only the place fits", StepWatch.Sign.PROBABLY, watch(new StepWatch(), r, "place after", 50));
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
