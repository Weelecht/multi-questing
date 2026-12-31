package com.osrsquestplanner;

import java.util.Set;

/**
 * Keeps our line and Quest Helper's step side by side. Which step Quest Helper shows is worked out from the game with its own conditions
 * (Reckon), and in the developer client its bridge says it outright. HelperSteps says where that step lies among ours. No RuneLite in here.
 *
 * Certain only: a step of Quest Helper that is a sure partner of a step of ours. When several steps are possible, all of them have to
 * agree. A step that shows only because something is not carried proves nothing: the thing may be in the bank, used up or handed in. So
 * the step that Quest Helper would show with the thing in the pack has to lie past the same line, by Quest Helper's own order.
 * And nothing counts before it has stayed the same for a moment, longer when a fight would be left behind.
 */
class HelperWatch
{
	static final int STEADY = StepWatch.STEADY;
	static final int CERTAIN = StepWatch.CERTAIN;

	/** What one look gave. */
	static class Look
	{
		static final Look UNKNOWN = new Look(-1, -1, false, 0);

		/** Index in the route: every line of this part of the quest before it is done, for certain. -1: not known. */
		final int line;
		/** Index of the one line that Quest Helper is at, or -1. */
		final int exact;
		/** Quest Helper is probably past this part of the quest: its step comes after a sure partner of the part's last step in its own order. */
		final boolean probably;
		/** How many steps Quest Helper can be showing, as far as the game tells; 0 when nothing is known. */
		final int possible;

		Look(int line, int exact, boolean probably, int possible)
		{
			this.line = line;
			this.exact = exact;
			this.probably = probably;
			this.possible = possible;
		}
	}

	final HelperSteps steps;
	private int line = -1;
	private int exact = -1;
	private boolean probably;
	private int lineFor;
	private int exactFor;
	private int probablyFor;

	HelperWatch(HelperSteps steps)
	{
		this.steps = steps;
	}

	/**
	 * Once a tick. at: our line. told: the step that the developer client's bridge names (HelperSteps.Quest.walk decides whether it
	 * counts), or -1 when nobody says.
	 */
	Look look(Route route, int at, Facts facts, int told)
	{
		Look now = now(route, at, facts, told);
		lineFor = now.line == line ? lineFor + 1 : 0;
		exactFor = now.exact == exact ? exactFor + 1 : 0;
		probablyFor = now.probably == probably ? probablyFor + 1 : 0;
		line = now.line;
		exact = now.exact;
		probably = now.probably;
		int sure = lineFor >= STEADY ? line : -1;
		// Leaving a fight behind takes longer: the warning must not go while the player is still in it.
		if (sure > at && lineFor < CERTAIN && route.lines.subList(at, Math.min(sure, route.lines.size())).stream().anyMatch(Next::dangerous))
		{
			sure = -1;
		}
		return new Look(sure, exactFor >= STEADY ? exact : -1, probably && probablyFor >= STEADY, now.possible);
	}

	void forget()
	{
		line = -1;
		exact = -1;
		probably = false;
		lineFor = 0;
		exactFor = 0;
		probablyFor = 0;
	}

	/** What this moment says by itself. */
	Look now(Route route, int at, Facts facts, int told)
	{
		Line l = at >= 0 && at < route.lines.size() ? route.lines.get(at) : null;
		HelperSteps.Quest q = steps == null || l == null || l.kind != Line.Kind.STEP || l.quest == null || l.step == null ? null : steps.quest(l.quest.name);
		if (q == null)
		{
			return Look.UNKNOWN;
		}
		Integer number = l.quest.varbit != null || l.quest.varp != null ? (Integer) Tracker.number(l, facts) : null;
		Set<Integer> proven = Reckon.showing(q, number, facts, true);
		Set<Integer> shown = proven == null ? null : Reckon.showing(q, number, facts, false);
		if (shown == null || proven.isEmpty())
		{
			return Look.UNKNOWN;
		}
		String key = q.key(number);
		int theirs = -1;
		int first = Integer.MAX_VALUE;
		int about = Integer.MAX_VALUE;
		if (told >= 0)
		{
			theirs = q.inner != null && q.inner.containsKey(told) ? q.inner.get(told) : told;
			if (!proven.contains(theirs))
			{
				// Quest Helper shows something that we cannot account for: then we do not understand it well enough here to conclude anything.
				return new Look(-1, -1, false, proven.size());
			}
			first = q.first(key, theirs, HelperSteps.CERTAIN);
			about = q.first(key, theirs, HelperSteps.RANGE);
			for (int c : Reckon.hanging(q, number, facts))
			{
				// Where Quest Helper would be if something that is not carried were there: its step may hang on that alone. It is not
				// at that step, so its place in Quest Helper's own order is enough.
				if (c != theirs)
				{
					first = Math.min(first, q.first(key, c, HelperSteps.RANGE));
					about = Math.min(about, q.first(key, c, HelperSteps.RANGE));
				}
			}
		}
		else
		{
			for (int c : proven)
			{
				// A step that Quest Helper may be showing has to be a sure partner. One that it would show only if something that is not
				// carried were there is not on screen: for that one its place in Quest Helper's own order is enough.
				first = Math.min(first, q.first(key, c, shown.contains(c) ? HelperSteps.CERTAIN : HelperSteps.RANGE));
				about = Math.min(about, q.first(key, c, HelperSteps.RANGE));
			}
			theirs = shown.size() == 1 ? shown.iterator().next() : -1;
		}
		int only = theirs < 0 ? 0 : q.only(key, theirs);
		int start = route.startOfRun(at);
		int end = route.endOfRun(at);
		int last = 0;
		int line = first > 0 ? end : -1;
		int exact = -1;
		for (int i = end - 1; i >= start; i--)
		{
			Guide.Step s = route.lines.get(i).step;
			if (s == null)
			{
				continue;
			}
			last = Math.max(last, s.n);
			if (first > 0 && s.n >= first)
			{
				line = i;
			}
			if (only > 0 && s.n == only)
			{
				exact = i;
			}
		}
		return new Look(line, exact, line < end && about > last && last > 0, proven.size());
	}
}
