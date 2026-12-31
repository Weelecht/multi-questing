package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static com.osrsquestplanner.TestData.text;
import static com.osrsquestplanner.TestData.visit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;
import org.junit.Test;

/**
 * A made-up player who goes on with any quest of the route in any order, while the plan has to stay in step with the game. The game shows
 * only what it really shows: each quest's own number, whether it is in progress and whether it is finished.
 */
public class InStepPlayTest
{
	private static final int ROUNDS = 600;
	private static final int PLAYED = 60;

	private final TestData.Game game = new TestData.Game();
	/** How many steps of each quest the player has really done. */
	private final Map<String, Integer> truth = new HashMap<>();

	/** Every quest in two parts, all first halves and then all second halves, so that the route leaves and comes back to each quest. */
	private static Route twoRounds()
	{
		List<String[]> visits = new ArrayList<>();
		for (int round = 0; round < 2; round++)
		{
			for (Guide.Quest q : GUIDE.quests())
			{
				int half = (q.steps() + 1) / 2;
				if (round == 0)
				{
					visits.add(visit(q.name.replace("\"", ""), "1-" + half));
				}
				else if (q.steps() > half)
				{
					visits.add(visit(q.name.replace("\"", ""), (half + 1) + "-" + q.steps()));
				}
			}
		}
		return Route.of(RouteFile.parse(GSON, text(visits.toArray(new String[0][]))), GUIDE);
	}

	/** What the game shows when the first n steps of a quest are done: the highest number that one of those steps closes (Guide.Step.closes). */
	private void play(Guide.Quest q, int n)
	{
		truth.put(q.name, n);
		int number = 0;
		for (int i = 0; i < n; i++)
		{
			Guide.Step s = q.all().get(i);
			number = s.closes ? Math.max(number, s.done) : number;
		}
		if (n >= q.steps())
		{
			// The end of a quest sets its number to the last value.
			number = q.all().stream().mapToInt(s -> s.done).max().orElse(0) + 1;
		}
		if (number > 0)
		{
			game.numbers.put(q.varbit != null ? -q.varbit : q.varp, number);
		}
		game.started.add(q.id);
		if (n >= q.steps())
		{
			game.finished.add(q.id);
		}
	}

	private int done(Line l)
	{
		return l.quest == null ? 0 : truth.getOrDefault(l.quest.name, 0);
	}

	/** Steps that are really done and that the plan still has open: what the player would be asked to do again. */
	private int again(Tracker t, Route r, Map<String, Integer> by)
	{
		int n = 0;
		for (int i = 0; i < r.lines.size(); i++)
		{
			Line l = r.lines.get(i);
			if (l.kind == Line.Kind.STEP && l.step != null && t.tick(i) == Tracker.Tick.OPEN && l.quest.all().indexOf(l.step) < done(l))
			{
				n++;
				if (by != null)
				{
					by.merge(l.quest.name, 1, Integer::sum);
				}
			}
		}
		return n;
	}

	@Test
	public void staysInStepWhileThePlayerGoesOnWithAnyQuest() throws Exception
	{
		Route r = twoRounds();
		Tracker now = new Tracker(r);
		Tracker before = new Tracker(r);
		Random random = new Random(20261230);
		// Quests that can be told apart by their number, and that RuneLite can ask the game about.
		Map<String, Long> sharing = GUIDE.quests().stream().filter(q -> q.varbit != null || q.varp != null).collect(Collectors.groupingBy(q -> q.varbit != null ? "b" + q.varbit : "p" + q.varp, Collectors.counting()));
		List<Guide.Quest> all = GUIDE.quests().stream().filter(q -> q.id != null && (q.varbit != null || q.varp != null) && sharing.get(q.varbit != null ? "b" + q.varbit : "p" + q.varp) == 1 && q.steps() > 1).collect(Collectors.toList());
		List<Guide.Quest> played = new ArrayList<>();
		while (played.size() < PLAYED)
		{
			Guide.Quest q = all.remove(random.nextInt(all.size()));
			played.add(q);
		}
		now.catchUp(game, true, true);
		now.catchUp(game, true, true);
		long againNow = 0;
		long againBefore = 0;
		int rose = 0;
		int atTheQuestNow = 0;
		int atTheQuestBefore = 0;
		int worst = 0;
		int mine = -1;
		Map<String, Integer> lagging = new HashMap<>();
		for (int round = 0; round < ROUNDS; round++)
		{
			List<Guide.Quest> open = played.stream().filter(q -> truth.getOrDefault(q.name, 0) < q.steps()).collect(Collectors.toList());
			if (open.isEmpty())
			{
				break;
			}
			Guide.Quest q = open.get(random.nextInt(open.size()));
			Integer was = game.numbers.get(q.varbit != null ? -q.varbit : q.varp);
			play(q, Math.min(q.steps(), truth.getOrDefault(q.name, 0) + 1 + random.nextInt(6)));
			boolean moved = !java.util.Objects.equals(was, game.numbers.get(q.varbit != null ? -q.varbit : q.varp)) || game.finished.contains(q.id);
			for (int look = 0; look < 4; look++)
			{
				now.catchUp(game, false, true);
				before.advance(game);
			}
			// Never ahead of the game: nothing is ticked that the player has not done.
			for (int i = 0; i < r.lines.size(); i++)
			{
				Line l = r.lines.get(i);
				if (l.kind == Line.Kind.STEP && l.step != null && now.tick(i) != Tracker.Tick.OPEN && i != mine)
				{
					assertTrue(l.title + " step " + l.step.n + " is ticked in round " + round + " but only " + done(l) + " steps are done", l.quest.all().indexOf(l.step) < done(l));
				}
			}
			// A finished quest has no open line left.
			if (game.finished.contains(q.id))
			{
				for (int i = 0; i < r.lines.size(); i++)
				{
					assertFalse(q.name + " is finished", r.lines.get(i).title.equals(q.name) && r.lines.get(i).kind == Line.Kind.STEP && now.tick(i) == Tracker.Tick.OPEN);
				}
			}
			assertTrue("the plan stands at something that is open", now.current() == null || now.tick(now.position()) == Tracker.Tick.OPEN);
			int a = again(now, r, lagging);
			againNow += a;
			againBefore += again(before, r, null);
			worst = Math.max(worst, a);
			if (moved && !game.finished.contains(q.id))
			{
				rose++;
				atTheQuestNow += now.current() != null && now.current().title.equals(q.name) ? 1 : 0;
				atTheQuestBefore += before.current() != null && before.current().title.equals(q.name) ? 1 : 0;
			}
			// Once, the player ticks a step by hand that the game cannot show: it stays ticked to the end.
			if (mine < 0 && round > 50)
			{
				for (int i = 0; i < r.lines.size() && mine < 0; i++)
				{
					Line l = r.lines.get(i);
					if (l.kind == Line.Kind.STEP && l.step != null && now.tick(i) == Tracker.Tick.OPEN && l.quest.all().indexOf(l.step) < done(l))
					{
						now.toggle(i);
						mine = i;
					}
				}
			}
		}
		// Nothing moves without a new number.
		int place = now.position();
		for (int i = 0; i < 20; i++)
		{
			assertFalse(now.catchUp(game, false, true).changed());
		}
		assertEquals(place, now.position());
		assertTrue("a tick made by hand is kept", mine < 0 || now.tick(mine) == Tracker.Tick.DONE);
		assertTrue("fewer steps come up again than before: " + againNow + " against " + againBefore, againNow < againBefore);
		assertTrue("the plan goes to the quest the player goes on with: " + atTheQuestNow + " of " + rose, atTheQuestNow * 3 >= rose * 2);
		String top = lagging.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(15).map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining("; "));
		String report = "rounds " + ROUNDS + ", quests played " + PLAYED + ", lines " + r.lines.size() + "\n"
			+ "done steps still open, summed over the rounds: before " + againBefore + ", now " + againNow + "\n"
			+ "most at once now: " + worst + "\n"
			+ "rounds in which a number rose: " + rose + "; plan at that quest afterwards: before " + atTheQuestBefore + ", now " + atTheQuestNow + "\n"
			+ "where the game told too little (quest and steps left open, summed): " + top + "\n";
		File out = new File(System.getProperty("pictures", "build"), "in-step.txt");
		out.getParentFile().mkdirs();
		Files.write(out.toPath(), report.getBytes(StandardCharsets.UTF_8));
	}
}
