package com.osrsquestplanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.Test;

/** Plays a whole route, puts the plan at a wrong place again and again, and counts where the Stuck button leads. The game is the model of HelperPartsTest. */
public class StuckTest
{
	/** One step in so many is tried. With 9 it looks at far more places; the counts in the notes are from that. */
	private static final int EVERY = 37;

	/** After this step the game is as the model has it, as in HelperPartsTest. @return whether the quest's number changed */
	private static boolean play(ModelGame game, Line l)
	{
		Guide.Step s = l.step;
		int old = QuestProgress.number(l.quest, game);
		boolean lastWithIt = s.done > 0 && !s.later;
		for (int n = s.n + 1; lastWithIt && n <= l.quest.steps(); n++)
		{
			Guide.Step after = l.quest.step(n);
			lastWithIt = after == null || after.done != s.done;
		}
		int n = Math.max(lastWithIt ? s.done : 0, s.hint);
		ModelGame.After after = ModelGame.MODEL.after(l.quest.name, s.n);
		if (after != null && after.state != null && after.number != null)
		{
			n = Math.max(n, after.number);
		}
		if (n > 0 && l.quest.varbit != null)
		{
			game.numbers.merge(-l.quest.varbit, n, Math::max);
		}
		else if (n > 0 && l.quest.varp != null)
		{
			game.numbers.merge(l.quest.varp, n, Math::max);
		}
		game.started.add(l.quest.id);
		if ((s.finish || s.n == l.quest.steps()) && l.quest.id != null)
		{
			game.finished.add(l.quest.id);
		}
		game.state = after == null ? null : after.state;
		if (game.state != null)
		{
			// The game keeps its numbers when the player goes on with another quest.
			keep(game, game.state.vb, -1);
			keep(game, game.state.vp, 1);
		}
		return QuestProgress.number(l.quest, game) != old;
	}

	private static void keep(ModelGame game, Map<Integer, Integer> numbers, int sign)
	{
		if (numbers != null)
		{
			numbers.forEach((id, n) -> game.numbers.merge(sign * id, n, Math::max));
		}
	}

	private static Tracker at(Route route, int line)
	{
		Tracker t = new Tracker(route);
		for (int i = 0; i < line; i++)
		{
			t.done();
		}
		return t;
	}

	/** What the plugin does after a press: some looks at everything, and then the answer. */
	private static Stuck.Answer press(Tracker t, HelperWatch watch, ModelGame game, String moved)
	{
		Behind behind = new Behind();
		t.trust(game);
		t.guided(true);
		for (int i = 0; i < 6; i++)
		{
			behind.tick(watch, t.quests(), game);
			t.behind(behind.sure());
			t.catchUp(game, true, false);
		}
		return Stuck.find(t, watch, game, behind.sure(), moved, null, -1);
	}

	@Test
	public void howOftenItIsRight() throws Exception
	{
		String text = new String(Files.readAllBytes(Paths.get("demo/test-route.txt")), StandardCharsets.UTF_8).trim();
		Route route = Route.of(RouteFile.parse(TestData.GSON, text), TestData.GUIDE);
		HelperWatch watch = new HelperWatch(ModelGame.STEPS);
		List<Integer> steps = new ArrayList<>();
		for (int i = 0; i < route.lines.size(); i++)
		{
			Line l = route.lines.get(i);
			if (l.kind == Line.Kind.STEP && l.step != null && l.quest != null)
			{
				steps.add(i);
			}
		}
		Map<String, int[]> count = new TreeMap<>();
		Map<String, List<String>> wrong = new TreeMap<>();
		ModelGame game = new ModelGame();
		String moved = null;
		// Quests whose numbers in the model are old: it has no state for the step that was played last.
		java.util.Set<String> old = new java.util.HashSet<>();
		for (int k = 0; k + 1 < steps.size(); k++)
		{
			Line l = route.lines.get(steps.get(k));
			moved = play(game, l) ? l.title : moved;
			if (game.state == null && !game.finished.contains(l.quest.id))
			{
				old.add(l.title);
			}
			else
			{
				old.remove(l.title);
			}
			int truth = steps.get(k + 1);
			game.here = route.lines.get(truth).spot;
			if (k % EVERY != 0)
			{
				continue;
			}
			boolean away = k % 2 == 1;
			ModelGame.State there0 = game.state;
			if (away)
			{
				// At a bank somewhere else, with everything put away.
				game.here = new Spot(3165, 3490, 0);
				ModelGame.State s = new ModelGame.State();
				s.vb = there0 == null ? null : there0.vb;
				s.vp = there0 == null ? null : there0.vp;
				s.levels = there0 == null ? null : there0.levels;
				s.kept = there0 == null ? null : there0.kept;
				s.at = new int[]{3165, 3490, 0};
				game.state = there0 == null ? null : s;
			}
			for (int off : new int[]{0, -40, -12, -4, 4, 12, 40})
			{
				int j = k + 1 + off;
				if (j < 0 || j >= steps.size())
				{
					continue;
				}
				for (boolean session : new boolean[]{true, false})
				{
					Tracker t = at(route, steps.get(j));
					Stuck.Answer a = press(t, watch, game, session ? moved : null);
					int to = a.sure != null ? a.sure.line : a.right ? t.position() : -1;
					String key = String.format("%+3d steps, %s, %s", off, session ? "quest seen moving" : "just signed in   ", (away ? "elsewhere" : "there    ") + (old.isEmpty() ? ", all known" : ", some old "));
					int[] c = count.computeIfAbsent(key, x -> new int[6]);
					Line there = route.lines.get(truth);
					c[0]++;
					boolean part = to < route.lines.size() && to >= 0 && to >= route.startOfRun(truth) && to < route.endOfRun(truth);
					boolean offered = to < 0 && ((a.now != null && a.now.quest.equals(there.title)) || a.choices.stream().anyMatch(o -> o.quest.equals(there.title)));
					c[to == truth ? 1 : part ? 2 : to >= 0 ? 3 : offered ? 4 : 5]++;
					if (to >= 0 && !part)
					{
						wrong.computeIfAbsent(key, x -> new ArrayList<>()).add("(old: " + old + ") at line " + t.position() + ", truth " + truth + " " + there.title + " " + there.step.n + ": " + a);
					}
				}
			}
		}
		StringBuilder out = new StringBuilder();
		count.forEach((key, c) -> out.append("STUCK ").append(key).append(": tried ").append(c[0]).append(", exact step ").append(c[1]).append(", right part ").append(c[2]).append(", WRONG ").append(c[3])
			.append(", asks with the right one ").append(c[4]).append(", asks without it ").append(c[5]).append("\n"));
		wrong.forEach((key, w) -> w.stream().limit(4).forEach(x -> out.append("  wrong ").append(key).append(": ").append(x).append("\n")));
		System.out.println(out);
		Files.write(Paths.get("build/stuck.txt"), out.toString().getBytes(StandardCharsets.UTF_8));
		int tried = 0;
		int never = 0;
		for (Map.Entry<String, int[]> e : count.entrySet())
		{
			if (e.getKey().contains("all known"))
			{
				tried += e.getValue()[0];
				never += e.getValue()[5];
				assertEquals("goes to a wrong place where the game can be read: " + wrong.get(e.getKey()), 0, e.getValue()[3]);
			}
		}
		assertTrue("tried " + tried, tried > 50);
		assertEquals("asks, and the right place is not among them", 0, never);
	}
}
