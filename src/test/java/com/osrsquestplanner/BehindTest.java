package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.Test;

/** How far a quest is by Quest Helper's own conditions, for quests that nobody has open: Behind and HelperWatch.behind. */
public class BehindTest
{
	private static ModelGame game(Guide.Quest q, ModelGame.After a, boolean away)
	{
		ModelGame g = new ModelGame();
		ModelGame.State whole = a.state;
		g.state = whole;
		if (away)
		{
			// The same player at a bank somewhere else, with everything put away.
			ModelGame.State s = new ModelGame.State();
			s.vb = whole.vb;
			s.vp = whole.vp;
			s.levels = whole.levels;
			s.kept = whole.kept;
			s.at = new int[]{3165, 3490, 0};
			g.state = s;
			g.here = new Spot(3165, 3490, 0);
		}
		return g;
	}

	/** For every step of every quest the state of the game right after it: what comes out is never past the next step. */
	@Test
	public void neverPastTheNextStep()
	{
		HelperWatch watch = new HelperWatch(ModelGame.STEPS);
		for (boolean away : new boolean[]{false, true})
		{
			List<String> wrong = new ArrayList<>();
			int states = 0;
			int known = 0;
			int more = 0;
			int gained = 0;
			for (Guide.Quest q : GUIDE.quests())
			{
				Map<Integer, ModelGame.After> steps = ModelGame.MODEL.quests.get(q.name);
				for (Map.Entry<Integer, ModelGame.After> e : steps == null ? Collections.<Integer, ModelGame.After>emptyMap().entrySet() : new TreeMap<>(steps).entrySet())
				{
					if (e.getValue().state == null)
					{
						continue;
					}
					ModelGame g = game(q, e.getValue(), away);
					int n = watch.behind(q, g);
					states++;
					known += n > 0 ? 1 : 0;
					int byNumber = 1;
					for (Guide.Step s : q.all())
					{
						if (QuestProgress.shown(q, s, g))
						{
							byNumber = Math.max(byNumber, s.n + 1);
						}
					}
					more += n > byNumber ? 1 : 0;
					gained += Math.max(0, n - byNumber);
					if (n > e.getKey() + 1 && !(away && (q.name.equals("Song of the Elves") || q.name.equals("The Garden of Death"))))
					{
						wrong.add(q.name + " after " + e.getKey() + ": " + n);
					}
				}
			}
			System.out.println("BEHIND " + (away ? "away" : "there") + ": states " + states + ", known " + known + ", further than the number " + more + ", steps gained " + gained + ", too far " + wrong.size() + " " + wrong);
			assertEquals("ticks too much", Collections.emptyList(), wrong);
			assertTrue("further than the quest's number: " + more, more > 900);
		}
	}

	/** A new route for a player who is halfway through a quest: it starts at the step that is next, and the arrow leaves out what is done. */
	@Test
	public void aNewRouteStartsWhereThePlayerIs()
	{
		int tried = 0;
		int further = 0;
		for (Guide.Quest q : GUIDE.quests())
		{
			Map<Integer, ModelGame.After> steps = ModelGame.MODEL.quests.get(q.name);
			int half = q.steps() / 2;
			ModelGame.After a = steps == null || half < 3 || q.name.equals("Song of the Elves") || q.name.equals("The Garden of Death") ? null : steps.get(half);
			if (a == null || a.state == null || q.name.contains("\""))
			{
				continue;
			}
			ModelGame g = game(q, a, true);
			g.started.add(q.id);
			HelperWatch watch = new HelperWatch(ModelGame.STEPS);
			int n = watch.behind(q, g);
			if (n < 3)
			{
				continue;
			}
			// The quest in two parts with another one between them, as routes have it.
			int cut = n / 2 + 1;
			Tracker t = new Tracker(TestData.route(TestData.visit("Cook's Assistant", "1"), TestData.visit(q.name, cut == 2 ? "1" : "1-" + (cut - 1)), TestData.visit("Sheep Shearer", "1"), TestData.visit(q.name, cut + "-" + q.steps())));
			Behind behind = new Behind();
			for (int i = 0; i < 6; i++)
			{
				behind.tick(watch, t.quests(), g);
				t.behind(behind.sure());
				t.catchUp(g, i < 2, true);
			}
			tried++;
			for (int i = 0; i < t.route.lines.size(); i++)
			{
				Line l = t.route.lines.get(i);
				if (l.title.equals(q.name) && l.step != null && l.step.n < n && !QuestProgress.disproven(q, l.step, g))
				{
					assertTrue(q.name + " step " + l.step.n + " is done: the player is at " + n, t.tick(i) == Tracker.Tick.DONE);
				}
				if (l.title.equals(q.name) && l.step != null && l.step.n > half)
				{
					assertTrue(q.name + " step " + l.step.n + " is not done", t.tick(i) == Tracker.Tick.OPEN);
				}
			}
			// The arrow goes from open step to open step.
			for (int i = 0; i < 6 && t.position() < t.route.lines.size() - 1; i++)
			{
				int was = t.position();
				t.page(true);
				assertTrue(t.position() > was && t.tick(t.position()) == Tracker.Tick.OPEN);
			}
			further++;
		}
		System.out.println("BEHIND routes tried " + tried);
		assertTrue("routes: " + tried, tried >= 25 && further == tried);
	}
}
