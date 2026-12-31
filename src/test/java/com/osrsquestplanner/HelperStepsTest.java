package com.osrsquestplanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Test;

/**
 * Reckon against the cases of helper-model.json: for each state the script found, the steps that Quest Helper can be showing must be the
 * same here as in runelite/scripts/lib/conditions.mjs, proven and not. And the files inside the plugin must belong together.
 */
public class HelperStepsTest
{
	@Test
	public void theFilesBelongTogether()
	{
		assertNotNull("helper-steps.json is missing or of another version: run node runelite/scripts/helper-steps.mjs --model", ModelGame.STEPS);
		assertEquals("helper-steps.json was made for other quest steps: run node runelite/scripts/helper-steps.mjs --model", TestData.GUIDE.stamp, ModelGame.STEPS.stamp);
		assertEquals("helper-model.json was made for other quest steps: run node runelite/scripts/helper-steps.mjs --model", TestData.GUIDE.stamp, ModelGame.MODEL.stamp);
		assertTrue(ModelGame.STEPS.quests.size() > 200);
	}

	private static Set<Integer> sorted(int[] a)
	{
		Set<Integer> out = new TreeSet<>();
		Arrays.stream(a).forEach(out::add);
		return out;
	}

	@Test
	public void theSameStepsAsTheScript()
	{
		int cases = 0;
		int one = 0;
		for (Map.Entry<String, Map<Integer, ModelGame.After>> q : ModelGame.MODEL.quests.entrySet())
		{
			HelperSteps.Quest steps = ModelGame.STEPS.quest(q.getKey());
			for (Map.Entry<Integer, ModelGame.After> e : q.getValue().entrySet())
			{
				ModelGame.After after = e.getValue();
				if (after.state == null)
				{
					continue;
				}
				assertNotNull(q.getKey(), steps);
				ModelGame game = new ModelGame();
				game.state = after.state;
				String what = q.getKey() + " after step " + e.getKey();
				Set<Integer> proven = Reckon.showing(steps, after.number, game, true);
				Set<Integer> shown = Reckon.showing(steps, after.number, game, false);
				assertEquals(what + ", proven", sorted(after.proven), new TreeSet<>(proven));
				assertEquals(what + ", shown", sorted(after.shown), new TreeSet<>(shown));
				assertEquals(what + ", hanging on something not carried", sorted(after.hangs), new TreeSet<>(Reckon.hanging(steps, after.number, game)));
				// The step that Quest Helper really shows in this state is never ruled out.
				assertTrue(what, proven.contains(after.step) && shown.contains(after.step));
				cases++;
				one += proven.size() == 1 ? 1 : 0;
			}
		}
		assertTrue(cases + " cases", cases > 1000);
		assertTrue(one + " of " + cases + " told apart for certain", one > cases / 4);
	}

	@Test
	public void nothingIsConcludedFromAGameThatCannotBeRead()
	{
		// The plain game of the other tests answers none of the new questions: every step that hangs on one of them stays possible.
		int quests = 0;
		for (Map.Entry<String, HelperSteps.Quest> q : ModelGame.STEPS.quests.entrySet())
		{
			HelperSteps.Quest steps = q.getValue();
			for (Map.Entry<String, Integer> top : steps.tops.entrySet())
			{
				Set<Integer> all = new TreeSet<>();
				steps.leaves(top.getValue(), all);
				Set<Integer> proven = Reckon.showing(steps, top.getKey().isEmpty() ? null : Integer.valueOf(top.getKey()), new TestData.Game(), true);
				assertTrue(q.getKey(), all.containsAll(proven) && !proven.isEmpty());
			}
			quests++;
		}
		assertTrue(quests > 200);
	}
}
