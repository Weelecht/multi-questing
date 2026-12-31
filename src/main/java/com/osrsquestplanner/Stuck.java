package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where in the route the character is, for the Stuck button. The route is a row of parts of quests, and of most parts the game shows
 * whether they are done, begun or still to do. The place that fits is the one with everything before it done and everything after it not.
 * What the player did in another order speaks against every place, and the place with the least against it is taken.
 *
 * Often the game leaves more than one place open, because it does not tell some parts apart. Then nothing is certain and the player
 * chooses: where they stand, what they carry and what they did last only put the likely ones first. No RuneLite in here.
 */
final class Stuck
{
	/** So many places are offered. */
	static final int MOST = 3;
	private static final int NEAR = 20;
	/** So much more has to speak against the plan's own place before it is left without asking. */
	private static final int LEAD = 2;

	/** A part of a quest: steps that follow each other in the route. */
	private static final class Part
	{
		int start;
		int end;
		String title;
		Guide.Quest quest;
		/** The first step that is not known to be done. */
		int line;
		/** Something of it is done for certain. */
		boolean begun;
		/** All of it is done for certain. */
		boolean done;
		/** Its last step is still to do for certain. */
		boolean open;
		/** Quest Helper is at one step of it for certain. */
		boolean exact;
		int against;
	}

	static final class Option
	{
		final int line;
		final String quest;
		/** How much speaks against this place. */
		final int against;
		int likely;
		final List<String> why = new ArrayList<>();

		private Option(Part p)
		{
			line = p.line;
			quest = p.title;
			against = p.against;
		}

		private void sign(int points, String word)
		{
			likely += points;
			why.add(word);
		}

		@Override
		public String toString()
		{
			return "line " + (line + 1) + " " + quest + " (against " + against + (why.isEmpty() ? "" : ", " + String.join(", ", why)) + ")";
		}
	}

	static final class Answer
	{
		/** The part where the plan stands, or null at the end of the route and at something that is no quest. */
		Option now;
		/** Where to go without asking, or null. It can be another step of the same part. */
		Option sure;
		/** Only the plan's own place fits. */
		boolean right;
		/** What the player can choose from when nothing is certain: the likely ones first, without the plan's own place. */
		List<Option> choices = new ArrayList<>();
		/** How many places fit equally well. */
		int fits;

		@Override
		public String toString()
		{
			return (right ? "right" : sure != null ? "sure: " + sure : "asks") + ". Now: " + now + ". Places that fit: " + fits + ". Choices: " + choices;
		}
	}

	private Stuck()
	{
	}

	/**
	 * behind: see Behind.sure. moved: the quest whose number rose last while the plugin looked, or null. picked: the quest that the player
	 * opened in Quest Helper by hand, or null. told: the step that Quest Helper says it shows for the quest of the current line, or -1.
	 */
	static Answer find(Tracker t, HelperWatch watch, Facts f, Map<String, Integer> behind, String moved, String picked, int told)
	{
		Route r = t.route;
		int target = t.targetAt();
		List<Part> parts = new ArrayList<>();
		Map<String, Boolean> untouched = new HashMap<>();
		int own = -1;
		for (int i = 0; i < r.lines.size(); )
		{
			Line l = r.lines.get(i);
			if (l.kind != Line.Kind.STEP || l.quest == null)
			{
				i++;
				continue;
			}
			int end = r.endOfRun(i);
			boolean mine = target < end && own < 0;
			parts.add(part(t, watch, f, behind.getOrDefault(l.quest.name, 0), untouched.computeIfAbsent(l.quest.id, id -> id != null && f.untouched(id)), i, end, mine && target >= i ? told : -1));
			own = mine ? parts.size() - 1 : own;
			i = end;
		}
		Answer a = new Answer();
		int after = 0;
		for (Part p : parts)
		{
			after += p.begun ? 1 : 0;
		}
		int before = 0;
		int least = Integer.MAX_VALUE;
		for (Part p : parts)
		{
			after -= p.begun ? 1 : 0;
			p.against = before + after + (p.done ? 1 : 0);
			before += p.open ? 1 : 0;
			least = p.done ? least : Math.min(least, p.against);
		}
		if (own < 0 || least == Integer.MAX_VALUE)
		{
			return a;
		}
		Part mine = parts.get(own);
		a.now = option(r, mine, f, moved, picked);
		for (Part p : parts)
		{
			if (!p.done && p.against == least)
			{
				a.fits++;
				if (p != mine)
				{
					a.choices.add(option(r, p, f, moved, picked));
				}
			}
		}
		boolean fits = !mine.done && mine.against == least;
		// The quest that moved last, in the middle of a part that fits: the player is still in it, whatever else would fit as well.
		Part last = null;
		for (Part p : parts)
		{
			last = p.title.equals(moved) && p.begun && p.open && !p.done && p.against == least ? p : last;
		}
		if ((fits && a.fits == 1) || last == mine)
		{
			// The right part. Another step of it only when Quest Helper is there for certain, or this one is behind the player.
			boolean other = target == t.position() && mine.line != target && (mine.exact || mine.line > target);
			a.sure = other ? a.now : null;
			a.right = !other;
		}
		else if (!fits && a.fits == 1 && (mine.done || mine.against - least >= LEAD))
		{
			a.sure = a.choices.get(0);
		}
		else if (last != null)
		{
			a.sure = option(r, last, f, moved, picked);
		}
		int stand = own;
		a.choices.sort(Comparator.<Option>comparingInt(o -> -o.likely).thenComparingInt(o -> Math.abs(o.line - parts.get(stand).start)));
		a.choices = a.choices.size() > MOST ? new ArrayList<>(a.choices.subList(0, MOST)) : a.choices;
		return a;
	}

	private static Part part(Tracker t, HelperWatch watch, Facts f, int sure, boolean untouched, int start, int end, int told)
	{
		Route r = t.route;
		Part p = new Part();
		p.start = start;
		p.end = end;
		p.title = r.lines.get(start).title;
		p.quest = r.lines.get(start).quest;
		boolean over = QuestProgress.finished(p.quest, f);
		int known = start;
		for (int i = start; i < end; i++)
		{
			Guide.Step s = r.lines.get(i).step;
			boolean done = over || (s != null && (QuestProgress.shown(p.quest, s, f) || (s.n < sure && !QuestProgress.disproven(p.quest, s, f))));
			p.begun |= done;
			known = done ? i + 1 : known;
		}
		p.done = known == end;
		Guide.Step last = r.lines.get(end - 1).step;
		p.open = !p.done && (untouched || QuestProgress.disproven(p.quest, last, f));
		HelperWatch.Look look = p.done || watch == null ? HelperWatch.Look.UNKNOWN : watch.now(r, start, f, told);
		p.exact = look.exact >= known;
		// What the player ticked and the game does not contradict counts for the step, not for the part.
		int line = known;
		while (line < end && t.tick(line) != Tracker.Tick.OPEN)
		{
			line++;
		}
		p.line = p.exact ? look.exact : line < end ? line : Math.min(known, end - 1);
		if (p.exact)
		{
			p.open = true;
			p.begun |= look.exact > start && QuestProgress.underWay(p.quest, f);
		}
		return p;
	}

	private static Option option(Route r, Part p, Facts f, String moved, String picked)
	{
		Option o = new Option(p);
		Line l = r.lines.get(p.line);
		if (p.title.equals(picked))
		{
			o.sign(4, "opened by hand");
		}
		if (p.title.equals(moved) && p.begun)
		{
			o.sign(4, "moved last");
		}
		if (p.begun)
		{
			o.sign(2, "begun");
		}
		if (p.exact)
		{
			o.sign(1, "Quest Helper's step");
		}
		if (f.here() != null && l.spot != null && l.spot.distance(f.here()) <= NEAR)
		{
			o.sign(3, "stands there");
		}
		if (l.step != null && l.step.take.length > 0 && f.carried(l.step.take) > 0)
		{
			o.sign(1, "carries what it needs");
		}
		return o;
	}
}
