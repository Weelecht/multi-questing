package com.osrsquestplanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

/**
 * Plays whole routes against Quest Helper as it may behave, and counts what the box does. A part is the steps of one quest that the route
 * does in one go. While Quest Helper guides, the box is about the part and may change only where a part begins and ends: no step of ours,
 * no other words, no screen in between. The counts go to parts.txt in the build folder.
 *
 * The plan is run as PlannerRoutePlugin runs it on a tick of the game and after a button, without the game's windows: the player's own
 * doings are not seen here, only the quest's progress number and whether the quest is finished. PluginTest has the same for one part
 * with the whole plugin.
 */
public class PartsTest
{
	/** How Quest Helper behaves. */
	enum Helper
	{
		/** The one of the Plugin Hub: it never says a word. */
		SILENT,
		/** It answers each request a tick later, and closes a quest that is finished. */
		ANSWERS,
		/** As ANSWERS, but it loses every second request, and after each step it closes the quest and opens it again two ticks later. */
		CLOSES
	}

	/** Ticks that the player takes for one step of a quest, and for anything else in the route. */
	private static final int STEP = 4;
	private static final int OTHER = 3;

	static class Count
	{
		int parts;
		int steps;
		int ticks;
		/** Ticks in a part of a quest that Quest Helper has, on which the box shows a step of ours and not the part. */
		int own;
		/** Changes of the box inside a part, apart from the two below. */
		int inside;
		/** The line that names the quest in Quest Helper came, went or changed; "Probably done here" came or went. */
		int named;
		int probably;
		/** Boxes that came and went within one or two ticks, anywhere in the route, without the player doing or pressing anything in between. */
		int brief;
		/** Parts that did not move on by themselves, and how often the player had to press Done or Next in a part. */
		int stuck;
		int presses;
		final List<String> examples = new ArrayList<>();
		final List<String> briefly = new ArrayList<>();
		final List<String> waiting = new ArrayList<>();

		@Override
		public String toString()
		{
			return parts + " parts, " + steps + " steps, " + ticks + " ticks in them. A step of ours on screen: " + own + " ticks. Changes of the box inside a part: " + inside
				+ ". The line that names the quest changed: " + named + ". \"Probably done\" came or went: " + probably + ". Boxes that came and went in one or two ticks by themselves: " + brief
				+ ". Parts that did not move on by themselves: " + stuck + ". Presses of Done or Next in parts: " + presses + ".";
		}
	}

	// The plan, as the plugin holds it.
	private Tracker tracker;
	private final Conductor conductor = new Conductor();
	private final TestData.Game game = new TestData.Game();
	private final Bag bag = new Bag();
	private Shown shown;
	private Shown.Lead lead = Shown.Lead.OURS;

	// The stand-in for Quest Helper.
	private Helper mode;
	private String showing;
	private final List<String> asked = new ArrayList<>();
	private final List<String> said = new ArrayList<>();
	private final Set<String> finished = new HashSet<>();
	private int heard;
	private int requests;
	private int reopen = -1;
	private String reopenWith;

	private void say(String quest)
	{
		showing = quest;
		said.add(quest);
	}

	private Line part()
	{
		Line line = tracker.goal();
		return line == null || line.kind != Line.Kind.STEP ? null : tracker.route.lines.get(tracker.route.startOfRun(tracker.position()));
	}

	private void show()
	{
		lead = PlannerRoutePlugin.lead(conductor, tracker.goal(), tracker.runProbablyOver(game));
		shown = Shown.of(tracker, bag, null, lead, null, false);
	}

	/** As PlannerRoutePlugin.changed: after a button the box shows the new place at once, and Quest Helper is asked on the next tick. */
	private void look()
	{
		conductor.setup(Conductor.Guiding.HELPER, true);
		conductor.look(tracker.helpers(), part());
		show();
	}

	/** Done or Next, as PlannerRoutePlugin.next. */
	private void press()
	{
		acted = true;
		if (conductor.paused())
		{
			conductor.resume();
		}
		if (lead.helper)
		{
			tracker.finishRun();
		}
		else
		{
			tracker.done();
		}
		look();
	}

	private String screen;
	private String earlier;
	private int stayed;
	/** The player did a step or pressed a button while this box was on screen. */
	private boolean acted;

	private static String first(String box)
	{
		return box == null ? "" : Shown.cut(box.replace("\n", " | "), 150);
	}

	/** One tick of the game, as PlannerRoutePlugin.onGameTick. Quest Helper speaks first, as it would between two ticks. */
	private String tick(Count c)
	{
		if (mode != Helper.SILENT)
		{
			for (; heard < asked.size(); heard++)
			{
				if (mode == Helper.CLOSES && requests++ % 2 == 0)
				{
					continue; // lost, as while the game loads a new area
				}
				String quest = asked.get(heard);
				say(finished.contains(quest) ? null : quest);
				reopen = -1;
			}
			if (reopen == 0)
			{
				say(reopenWith);
			}
			reopen = Math.max(-1, reopen - 1);
		}
		tracker.guided(true);
		tracker.advance(game, -1, false);
		tracker.look(game);
		conductor.setup(Conductor.Guiding.HELPER, true);
		for (String quest : said)
		{
			conductor.answered(quest, conductor.selected() != null && finished.contains(conductor.selected()));
		}
		said.clear();
		String ask = conductor.tick(tracker.helpers(), part());
		if (ask != null)
		{
			asked.add(ask);
		}
		show();
		String box = TestData.box(shown, false);
		if (!box.equals(screen))
		{
			if ((stayed == 1 || stayed == 2) && !acted)
			{
				c.brief++;
				if (c.briefly.size() < 12)
				{
					c.briefly.add(first(earlier) + "  ->  for " + stayed + ": " + first(screen) + "  ->  " + first(box));
				}
			}
			earlier = screen;
			screen = box;
			stayed = 0;
			acted = false;
		}
		stayed++;
		return box;
	}

	/**
	 * The player does this step in the game. The quest's number rises to the number of the step where the last step with that number is
	 * done: one number often stands for several steps, and the game sets it at the end of them. A hint is the number at which Quest
	 * Helper goes on to the step after this one.
	 */
	private void play(Line l)
	{
		acted = true;
		Guide.Step s = l.step;
		boolean lastWithIt = s.done > 0;
		for (int n = s.n + 1; lastWithIt && n <= l.quest.steps(); n++)
		{
			Guide.Step after = l.quest.step(n);
			lastWithIt = after == null || after.done != s.done;
		}
		int n = Math.max(lastWithIt ? s.done : 0, s.hint);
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
			finished.addAll(l.helpers);
			if (mode != Helper.SILENT && showing != null && l.helpers.contains(showing))
			{
				say(null);
			}
		}
		else if (mode == Helper.CLOSES && showing != null)
		{
			reopenWith = showing;
			say(null);
			reopen = 2;
		}
	}

	private Count play(String text, Helper mode)
	{
		this.mode = mode;
		tracker = new Tracker(Route.of(RouteFile.parse(TestData.GSON, text), TestData.GUIDE));
		look();
		Count c = new Count();
		Route route = tracker.route;
		for (int i = 0; i < route.lines.size(); )
		{
			Line first = route.lines.get(i);
			if (first.kind != Line.Kind.STEP || first.step == null || first.quest == null || first.helpers.isEmpty())
			{
				// A journey, something to get, training, or a quest that Quest Helper does not have: the player does it and ticks it.
				for (int t = 0; t < OTHER && tracker.position() <= i; t++)
				{
					tick(c);
				}
				for (int press = 0; press < 3 && tracker.position() <= i; press++)
				{
					press();
				}
				i++;
				continue;
			}
			int end = route.endOfRun(i);
			String name = first.helpers.get(0);
			String steps = first.title + " " + first.step.n + (end - 1 > i ? "-" + route.lines.get(end - 1).step.n : "");
			String before = null;
			String core = null;
			boolean probably = false;
			int presses = 0;
			c.parts++;
			for (int k = i - 1; k < end; k++)
			{
				if (k >= i)
				{
					play(route.lines.get(k));
					c.steps++;
				}
				for (int t = 0; t < (k < i ? 2 : STEP); t++)
				{
					String box = tick(c);
					int at = tracker.position();
					if (at < i || at >= end)
					{
						continue;
					}
					c.ticks++;
					c.own += shown.until != null ? 0 : 1;
					// Allowed where a part begins and ends: the line that says which quest to have open in Quest Helper, and that the part is probably over.
					boolean over = box.contains(StepOverlay.PROBABLY);
					String rest = box.replace("\n" + StepOverlay.PROBABLY, "").replace("\nOpen " + name + " in Quest Helper.", "").replace("\nQuest Helper: " + name, "");
					if (core != null && !rest.equals(core))
					{
						c.inside++;
						if (c.examples.size() < 10)
						{
							c.examples.add(steps + ", at step " + route.lines.get(Math.max(k, i)).step.n + ":\n      " + core.replace("\n", " | ") + "\n   -> " + rest.replace("\n", " | "));
						}
					}
					else if (before != null && over != probably)
					{
						c.probably++;
					}
					else if (before != null && !box.equals(before))
					{
						c.named++;
					}
					before = box;
					core = rest;
					probably = over;
				}
				// Our own step on screen and still the one just done: the player ticks it, as that screen asks.
				for (int press = 0; k >= i && k < end - 1 && press < 3 && tracker.position() <= k && shown != null && shown.until == null; press++)
				{
					press();
					presses++;
				}
			}
			if (tracker.position() < end)
			{
				Guide.Step last = route.lines.get(end - 1).step;
				c.waiting.add(steps + (last.hint > 0 ? " (says \"Probably done\")" : ""));
				for (int press = 0; press < 60 && tracker.position() < end; press++)
				{
					press();
					presses++;
				}
			}
			c.stuck += presses > 0 ? 1 : 0;
			c.presses += presses;
			i = end;
		}
		return c;
	}

	private static final StringBuilder REPORT = new StringBuilder();

	private Count run(String what, String text, Helper mode) throws Exception
	{
		Count c = play(text, mode);
		synchronized (REPORT)
		{
			REPORT.append(what).append(", Quest Helper ").append(mode).append(": ").append(c).append("\n");
			c.examples.forEach(e -> REPORT.append("   ").append(e).append("\n"));
			c.briefly.forEach(e -> REPORT.append("   brief: ").append(e).append("\n"));
			if (mode == Helper.SILENT)
			{
				REPORT.append("   Parts that wait for Next, ").append(c.waiting.size()).append(": ").append(String.join("; ", c.waiting)).append("\n");
			}
			File out = new File(System.getProperty("pictures", "build/pictures")).getParentFile();
			out.mkdirs();
			Files.write(new File(out, "parts.txt").toPath(), REPORT.toString().getBytes(StandardCharsets.UTF_8));
		}
		return c;
	}

	private void check(String what, String text, Helper mode) throws Exception
	{
		Count c = run(what, text, mode);
		assertTrue(c.parts > 100 && c.steps > 1000);
		assertEquals("ticks with a step of ours inside a quest that Quest Helper has\n" + String.join("\n", c.examples), 0, c.own);
		assertEquals("changes of the box inside a part\n" + String.join("\n", c.examples), 0, c.inside);
		// The request to open the quest by hand is only for a Quest Helper that cannot be told, and goes away once in a part.
		assertTrue("the line that names the quest changed " + c.named + " times in " + c.parts + " parts", c.named <= (mode == Helper.SILENT ? c.parts + 2 : 4));
	}

	private static String testRoute() throws Exception
	{
		return new String(Files.readAllBytes(Paths.get("demo/test-route.txt")), StandardCharsets.UTF_8).trim();
	}

	@Test
	public void theTestRouteWithASilentQuestHelper() throws Exception
	{
		check("The test route", testRoute(), Helper.SILENT);
	}

	@Test
	public void theTestRouteWithAQuestHelperThatAnswers() throws Exception
	{
		check("The test route", testRoute(), Helper.ANSWERS);
	}

	@Test
	public void theTestRouteWithAQuestHelperThatClosesAndOpens() throws Exception
	{
		check("The test route", testRoute(), Helper.CLOSES);
	}

	@Test
	public void everyQuestAsOnePartWithASilentQuestHelper() throws Exception
	{
		check("Every quest as one part", TestData.everything(), Helper.SILENT);
	}

	@Test
	public void everyQuestAsOnePartWithAQuestHelperThatAnswers() throws Exception
	{
		check("Every quest as one part", TestData.everything(), Helper.ANSWERS);
	}

	@Test
	public void everyQuestAsOnePartWithAQuestHelperThatClosesAndOpens() throws Exception
	{
		check("Every quest as one part", TestData.everything(), Helper.CLOSES);
	}
}
