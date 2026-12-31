package com.osrsquestplanner;

import java.util.List;

/**
 * Where the player is in a quest, by what the game itself keeps: the quest's progress number, further numbers that Quest Helper reads
 * inside a stage (guide.json, "proof"), and the quest list. Never by items, places or words: those are for guesses, which the player sees
 * and decides about. One exception, written down by hand for each step: a step whose only work is to collect a known number of a thing
 * is over when so many are carried or worn (Gather). This is the one place that answers "is this step over", "is this part of the plan over" and "do we know at all".
 * No RuneLite in here, so it can be tested without the game.
 */
final class QuestProgress
{
	/** The game needs this many ticks after signing in before its numbers can be trusted. */
	static final int SETTLED = 3;

	enum Known
	{
		/** The game shows that it is over. */
		YES,
		/** A sign that is often right, such as a number that belongs to the next stage. Never enough to move on by itself. */
		PROBABLY,
		/** The game shows that it is not over. */
		NO,
		/** The game keeps nothing that tells. */
		UNKNOWN
	}

	private QuestProgress()
	{
	}

	/** The quest's own progress number, or 0 for a quest without one. */
	static int number(Guide.Quest q, Facts facts)
	{
		return q == null ? 0 : q.varbit != null ? facts.varbit(q.varbit) : q.varp != null ? facts.varp(q.varp) : 0;
	}

	/** Whether the quest's own number has passed this step. Then every earlier step is over as well. */
	static boolean byNumber(Guide.Quest q, Guide.Step s, Facts facts)
	{
		return q != null && s != null && s.done > 0 && number(q, facts) >= s.done;
	}

	/**
	 * Whether the game's number proves that this step is not over: the game reaches the step's number the moment the step is done, and
	 * the game is not there yet. Only the last step of a number can be disproven like this (Guide.Step.closes): the steps before it that
	 * share the number may be done while the number is still below it.
	 */
	static boolean disproven(Guide.Quest q, Guide.Step s, Facts facts)
	{
		return q != null && s != null && (q.varbit != null || q.varp != null) && s.done > 0 && s.closes && number(q, facts) < s.done && !shown(q, s, facts);
	}

	/** The further signs of a step; none for a step that was not read from the plugin's own file. */
	static List<List<Guide.Test>> proofs(Guide.Step s)
	{
		return s == null || s.proof == null ? java.util.Collections.<List<Guide.Test>>emptyList() : s.proof;
	}

	/** Whether the game's numbers show that this one step is over: the quest's own number, or one of the further signs of the step. */
	static boolean shown(Guide.Quest q, Guide.Step s, Facts facts)
	{
		if (q == null || s == null)
		{
			return false;
		}
		if (byNumber(q, s, facts))
		{
			return true;
		}
		for (List<Guide.Test> all : proofs(s))
		{
			if (all != null && !all.isEmpty() && all.stream().allMatch(t -> holds(t, facts)))
			{
				return true;
			}
		}
		return Gather.done(s, facts);
	}

	static boolean holds(Guide.Test t, Facts facts)
	{
		if (t == null || (t.b == null) == (t.p == null))
		{
			return false;
		}
		int v = t.b != null ? facts.varbit(t.b) : facts.varp(t.p);
		if (t.bit != null)
		{
			return t.bit >= 0 && t.bit < 32 && (v >>> t.bit & 1) == 1;
		}
		if (t.is != null)
		{
			return v == t.is;
		}
		return (t.min != null || t.max != null) && (t.min == null || v >= t.min) && (t.max == null || v <= t.max);
	}

	static boolean finished(Guide.Quest q, Facts facts)
	{
		return q != null && q.id != null && facts.finished(q.id);
	}

	/**
	 * For a line of an achievement diary: whether the game marks its task as done. A task that counts, such as five bananas, is done only
	 * when the game says so; and when the reward of its tier is collected, every task of that tier is done.
	 */
	static boolean taskDone(Line l, Facts facts)
	{
		return l.task != null && (facts.diary(l.task) || (l.tier != null && facts.diary(l.tier)));
	}

	/** Whether the game shows that this line of a quest or a diary is behind the player. A finished quest has every step behind it. */
	static boolean stepProven(Line l, Facts facts)
	{
		return taskDone(l, facts) || l.step != null && l.quest != null && (shown(l.quest, l.step, facts) || finished(l.quest, facts));
	}

	/** Whether the game has anything at all that could show this step to be over. */
	static boolean tells(Guide.Step s)
	{
		return s != null && (s.done > 0 || !proofs(s).isEmpty() || Gather.tells(s));
	}

	static Known stepDone(Line l, Facts facts)
	{
		if (l.kind != Line.Kind.STEP || l.quest == null)
		{
			return Known.UNKNOWN;
		}
		if (stepProven(l, facts) || finished(l.quest, facts))
		{
			return Known.YES;
		}
		if (l.quest.id != null && facts.untouched(l.quest.id))
		{
			return Known.NO;
		}
		if (l.step == null)
		{
			return Known.UNKNOWN;
		}
		if (l.step.hint > 0 && number(l.quest, facts) >= l.step.hint)
		{
			return Known.PROBABLY;
		}
		return Known.UNKNOWN;
	}

	/**
	 * Whether the part of a quest that this line is in is over: the steps of one quest that follow each other in the route, from this line
	 * on. That is so when the quest is finished, when the quest's own number has passed the last step of the part, or when every step of
	 * it is shown to be over by itself. This is also the answer to "has the stopping point been reached".
	 */
	static Known partDone(Route route, int line, Facts facts)
	{
		Line from = route.lines.get(line);
		if (from.kind != Line.Kind.STEP)
		{
			return Known.UNKNOWN;
		}
		int end = route.endOfRun(line);
		if (over(route, line, facts) >= end)
		{
			return Known.YES;
		}
		boolean each = true;
		Line last = null;
		for (int i = line; i < end; i++)
		{
			Line l = route.lines.get(i);
			each &= stepProven(l, facts);
			last = l.step != null ? l : last;
		}
		if (each)
		{
			return Known.YES;
		}
		return last == null ? Known.UNKNOWN : stepDone(last, facts);
	}

	/**
	 * How far this part of a quest is over for certain, counted from this line: one past the last line that the quest's own number has
	 * passed, or the end of the part for a finished quest. Lines before it are over too, also those without a number of their own.
	 * The line itself when nothing shows.
	 */
	static int over(Route route, int line, Facts facts)
	{
		Line from = route.lines.get(line);
		if (from.kind != Line.Kind.STEP)
		{
			return line;
		}
		int end = route.endOfRun(line);
		for (int i = end - 1; i >= line; i--)
		{
			Line l = route.lines.get(i);
			if (l.quest != null && (finished(l.quest, facts) || byNumber(l.quest, l.step, facts)))
			{
				return i + 1;
			}
		}
		return line;
	}

	/** Whether the number says that this part is probably over, without proving it. */
	static boolean probablyOver(Route route, int line, Facts facts)
	{
		Line from = route.lines.get(line);
		if (from.kind != Line.Kind.STEP)
		{
			return false;
		}
		Line last = route.lines.get(route.endOfRun(line) - 1);
		return last.step != null && last.quest != null && last.step.hint > 0 && number(last.quest, facts) >= last.step.hint;
	}

	/** The first line of this part of a quest that the game does not show to be over, or the end of the part. For our own steps. */
	static int firstOpen(Route route, int line, Facts facts)
	{
		int end = route.endOfRun(line);
		int sure = over(route, route.startOfRun(line), facts);
		for (int i = Math.max(sure, route.startOfRun(line)); i < end; i++)
		{
			if (!stepProven(route.lines.get(i), facts))
			{
				return i;
			}
		}
		return end;
	}

	/** Whether the player is somewhere in this quest. */
	static boolean underWay(Guide.Quest q, Facts facts)
	{
		return q != null && !finished(q, facts) && (number(q, facts) > 0 || (q.id != null && facts.started(q.id)));
	}

	/**
	 * A few plain words about how sure the place in this quest is, or null: when the quest is not under way, or when the game's number
	 * belongs to this very step. For a quest that the player follows in Quest Helper nobody needs to see this.
	 */
	static String note(Line l, Facts facts)
	{
		if (l == null || l.kind != Line.Kind.STEP || l.quest == null || l.step == null || !underWay(l.quest, facts) || shown(l.quest, l.step, facts))
		{
			return null;
		}
		if (!tells(l.step))
		{
			return "The game does not say how far you are in " + l.quest.name + ". In the list, right-click the step you are at and choose I am here.";
		}
		int first = l.step.n;
		int last = l.step.n;
		if (proofs(l.step).isEmpty())
		{
			for (Guide.Step s : l.quest.all())
			{
				if (s.done == l.step.done && proofs(s).isEmpty())
				{
					first = Math.min(first, s.n);
					last = Math.max(last, s.n);
				}
			}
		}
		return first == last ? null : "The game's number is the same for steps " + first + " to " + last + " of " + l.quest.name + ": you may be further. In the list, right-click the step you are at and choose I am here.";
	}
}
