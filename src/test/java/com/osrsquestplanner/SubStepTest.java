package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.route;
import static com.osrsquestplanner.TestData.visit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Inside a part of a quest the plan moves on when Quest Helper does, also where its step has no single partner among ours. */
public class SubStepTest
{
	private final ModelGame game = new ModelGame();
	private final HelperWatch watch = new HelperWatch(ModelGame.STEPS);
	private Tracker t;

	private void start(String quest, String steps)
	{
		t = new Tracker(route(visit("Cook's Assistant", "1"), visit(quest, steps), visit("Sheep Shearer", "1")));
		t.toggle(0);
		t.jump(1);
		t.guided(true);
	}

	private void number(int n)
	{
		Guide.Quest q = t.route.lines.get(1).quest;
		game.numbers.put(q.varbit != null ? -q.varbit : q.varp, n);
	}

	/** Quest Helper shows this step of its own for some ticks. @return the step of ours that the plan then stands at */
	private int shows(int theirs, int ticks)
	{
		for (int i = 0; i < ticks; i++)
		{
			HelperWatch.Look l = watch.look(t.route, t.position(), game, theirs);
			if (!t.advance(game, Math.max(l.line, l.left), false) && l.exact >= 0)
			{
				t.putBack(l.exact, game);
			}
		}
		Line at = t.current();
		return at.title.equals("Sheep Shearer") ? -1 : at.step.n;
	}

	@Test
	public void throughTheCrabclawCaves()
	{
		start("The Depths of Despair", "6-9");
		number(6);
		assertEquals("Enter the Crabclaw Caves", 6, shows(6, 10));
		assertEquals("a glimpse is not enough", 6, shows(8, 2));
		assertEquals("Enter the crevice: inside, so our step 6 is done", 7, shows(8, 10));
		number(7);
		for (int step : new int[]{9, 10, 11})
		{
			assertEquals("the stepping stones, the rocks, the tunnel: all in our step 7", 7, shows(step, 10));
		}
		assertEquals("went out again: back to the entrance", 6, shows(6, 10));
		assertEquals(7, shows(9, 10));
		assertEquals("Speak to Artur Hosidius", 8, shows(13, 10));
	}

	@Test
	public void whoWasFurtherFromTheStartIsFollowedLater()
	{
		start("The Depths of Despair", "6-9");
		number(7);
		assertEquals("never seen at the entrance", 6, shows(9, StepWatch.CERTAIN));
		assertEquals(7, shows(9, 2 * StepWatch.CERTAIN));
	}

	@Test
	public void itNeverEndsAPartOfTheRoute()
	{
		start("The Depths of Despair", "5-6");
		number(6);
		assertEquals(6, shows(6, 10));
		assertEquals("the last step of this part: only what is certain ends it", 6, shows(8, 60));
	}

	@Test
	public void notWhereQuestHelperHasAnotherOrder()
	{
		assertTrue(!ModelGame.STEPS.quest("The Fremennik Trials").ordered());
		assertTrue(ModelGame.STEPS.quest("The Depths of Despair").ordered() && ModelGame.STEPS.quest("A New Leaf").ordered());
		long n = ModelGame.STEPS.quests.values().stream().filter(HelperSteps.Quest::ordered).count();
		System.out.println("BEHIND quests in our order " + n + " of " + ModelGame.STEPS.quests.size());
	}
}
