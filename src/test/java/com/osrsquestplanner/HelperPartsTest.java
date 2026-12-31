package com.osrsquestplanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.Test;

/**
 * Plays whole routes and counts the parts of quests that end by themselves when Quest Helper's step is worked out from the game
 * (HelperWatch), with the Quest Helper of the Plugin Hub, which says nothing, and with the developer client, whose bridge names the step.
 * The counts go to helper-parts.txt in the build folder.
 *
 * The game is a model (helper-model.json): after a step of ours whose next step has a sure partner in Quest Helper, the game is in a state
 * in which Quest Helper shows that partner, with nothing in it that the conditions do not ask for. After any other step nobody knows what
 * Quest Helper shows, and nothing is worked out. So this counts what the plugin makes of a game it can read; whether the sure partners
 * are right, only the game itself can tell.
 */
public class HelperPartsTest
{
	enum Reads
	{
		/** As before: only the quest's number. */
		NUMBER,
		/** Quest Helper of the Plugin Hub: its step is worked out from the game. */
		HUB,
		/** The developer client: the bridge names the step as well. */
		DEVELOPER
	}

	private static final int STEP = 6;
	private static final int LAST = 16;

	static class Count
	{
		int parts;
		int steps;
		/** Parts that did not end by themselves. */
		int stuck;
		/** Parts that were over before their last step was done, and steps ticked before they were done. */
		int early;
		int ahead;
		/** Lines put back by Quest Helper's step. */
		int back;
		final List<String> waiting = new ArrayList<>();
		final List<String> wrong = new ArrayList<>();
		final Map<String, Integer> why = new TreeMap<>();
		final Map<String, Integer> quests = new TreeMap<>();

		@Override
		public String toString()
		{
			return parts + " parts, " + steps + " steps. Parts that did not end by themselves: " + stuck + ". Parts that ended before their last step: " + early
				+ ". Steps ticked before they were done: " + ahead + ". Lines put back: " + back + ". Why a part waits: " + why + ".";
		}
	}

	private Tracker tracker;
	private HelperWatch watch;
	private ModelGame game;

	/** The player does this step, as in PartsTest; then the game is as the model has it after that step. */
	private ModelGame.After play(Line l)
	{
		Guide.Step s = l.step;
		// Only a step whose number is its own reaches that number when it is done: Guide.Step.later.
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
		if ((s.finish || s.n == l.quest.steps()) && l.quest.id != null)
		{
			game.finished.add(l.quest.id);
		}
		game.state = after == null ? null : after.state;
		return after;
	}

	/** One tick, as PlannerRoutePlugin.onGameTick has it around HelperWatch. */
	private void tick(Count c, Reads reads, ModelGame.After after)
	{
		tracker.guided(true);
		HelperWatch.Look worked = HelperWatch.Look.UNKNOWN;
		if (reads != Reads.NUMBER && game.state != null)
		{
			worked = watch.look(tracker.route, tracker.position(), game, reads == Reads.DEVELOPER && after != null ? after.step : -1);
		}
		else
		{
			watch.forget();
		}
		int p0 = tracker.position();
		boolean moved = tracker.advance(game, Math.max(worked.line, worked.left), false);
		moved("the tick (Quest Helper's line " + worked.line + (after == null ? "" : ", number " + after.number + ", their step " + after.step) + ")", p0);
		if (!moved && worked.exact >= 0 && tracker.putBack(worked.exact, game))
		{
			c.back++;
		}
		tracker.look(game);
	}

	/** What last moved the plan, for the report of a step that was ticked too early. */
	private String lastMove = "";

	private void moved(String how, int before)
	{
		if (tracker.position() != before)
		{
			lastMove = " [moved from line " + before + " to " + tracker.position() + " by " + how + "]";
		}
	}

	private Count play(String text, Reads reads)
	{
		tracker = new Tracker(Route.of(RouteFile.parse(TestData.GSON, text), TestData.GUIDE));
		watch = new HelperWatch(ModelGame.STEPS);
		game = new ModelGame();
		Count c = new Count();
		Route route = tracker.route;
		for (int i = 0; i < route.lines.size(); )
		{
			Line first = route.lines.get(i);
			game.state = null;
			if (first.kind != Line.Kind.STEP || first.step == null || first.quest == null || first.helpers.isEmpty())
			{
				for (int t = 0; t < 3 && tracker.position() <= i; t++)
				{
					tick(c, reads, null);
				}
				for (int press = 0; press < 3 && tracker.position() <= i; press++)
				{
					int p = tracker.position();
					tracker.done();
					moved("Next at a line that is no step", p);
				}
				i++;
				continue;
			}
			int end = route.endOfRun(i);
			String steps = first.title + " " + first.step.n + (end - 1 > i ? "-" + route.lines.get(end - 1).step.n : "");
			c.parts++;
			boolean early = false;
			ModelGame.After after = null;
			for (int k = i; k < end; k++)
			{
				after = play(route.lines.get(k));
				c.steps++;
				for (int t = 0; t < (k == end - 1 ? LAST : STEP); t++)
				{
					tick(c, reads, after);
					if (k < end - 1 && tracker.position() > k + 1)
					{
						c.ahead++;
						early |= tracker.position() >= end;
						if (c.wrong.size() < 20)
						{
							c.wrong.add(steps + ": after step " + route.lines.get(k).step.n + " the plan stood at line " + (tracker.position() - i + 1) + " of the part, which begins at line " + i + lastMove);
						}
						break;
					}
				}
			}
			c.early += early ? 1 : 0;
			if (tracker.position() < end)
			{
				String why = after == null ? "the model has nothing here" : after.state == null ? ("unsure".equals(after.why) ? "the next step has no sure partner in Quest Helper" : "no state found for the model")
					: reads == Reads.NUMBER ? "Quest Helper's step is not looked at" : reads == Reads.DEVELOPER ? "Quest Helper's step may hang on something that is not carried"
					: after.proven.length > 1 ? "the game does not tell Quest Helper's step apart" : "its step is no sure partner of a later step";
				c.why.merge(why, 1, Integer::sum);
				c.quests.merge(first.title, 1, Integer::sum);
				c.waiting.add(steps);
				c.stuck++;
				for (int press = 0; press < 60 && tracker.position() < end; press++)
				{
					int p = tracker.position();
					tracker.finishRun();
					moved("Next at the end of " + steps, p);
				}
			}
			i = end;
		}
		return c;
	}

	private static final StringBuilder REPORT = new StringBuilder();

	private Count run(String what, String text, Reads reads) throws Exception
	{
		Count c = play(text, reads);
		synchronized (REPORT)
		{
			REPORT.append(what).append(", ").append(reads).append(": ").append(c).append("\n");
			c.wrong.forEach(e -> REPORT.append("   too early: ").append(e).append("\n"));
			REPORT.append("   Quests with the most parts that wait: ").append(c.quests.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(12)
				.map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining("; "))).append("\n");
			REPORT.append("   Parts that wait for Next, ").append(c.waiting.size()).append(": ").append(String.join("; ", c.waiting)).append("\n");
			File out = new File(System.getProperty("pictures", "build/pictures")).getParentFile();
			out.mkdirs();
			Files.write(new File(out, "helper-parts.txt").toPath(), REPORT.toString().getBytes(StandardCharsets.UTF_8));
		}
		return c;
	}

	private static String testRoute() throws Exception
	{
		return new String(Files.readAllBytes(Paths.get("demo/test-route.txt")), StandardCharsets.UTF_8).trim();
	}

	private void check(String what, String text) throws Exception
	{
		Count number = run(what, text, Reads.NUMBER);
		Count hub = run(what, text, Reads.HUB);
		Count developer = run(what, text, Reads.DEVELOPER);
		for (Count c : new Count[]{number, hub, developer})
		{
			assertTrue(c.parts > 100 && c.steps > 1000);
			assertEquals("parts that ended before their last step was done\n" + String.join("\n", c.wrong), 0, c.early);
			assertEquals("steps ticked before they were done\n" + String.join("\n", c.wrong), 0, c.ahead);
		}
		// Reading Quest Helper's step never makes a part wait that ended by itself before, and naming the step never makes it worse.
		assertTrue(hub.stuck + " with the Plugin Hub, " + number.stuck + " by the number alone", hub.stuck <= number.stuck);
		assertTrue(developer.stuck + " with the developer client, " + hub.stuck + " with the Plugin Hub", developer.stuck <= hub.stuck);
	}

	@Test
	public void theTestRoute() throws Exception
	{
		check("The test route", testRoute());
	}

	@Test
	public void everyQuestAsOnePart() throws Exception
	{
		check("Every quest as one part", TestData.everything());
	}
}
