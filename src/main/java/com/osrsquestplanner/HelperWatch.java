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
		static final Look UNKNOWN = new Look(-1, -1, false, 0, -1, null);

		/** Index in the route: every line of this part of the quest before it is done, for certain. -1: not known. */
		final int line;
		/** Index of the one line that Quest Helper is at, or -1. */
		final int exact;
		/** Quest Helper is probably past this part of the quest: its step comes after a sure partner of the part's last step in its own order. */
		final boolean probably;
		/** How many steps Quest Helper can be showing, as far as the game tells; 0 when nothing is known. */
		final int possible;
		/** Which step Quest Helper shows, by its own number, or -1 when that is not known. */
		final int theirs;
		final String key;
		/** Index of the line the player is at least at, since Quest Helper left the step before it: never past this part of the quest. -1: no news. */
		int left = -1;

		Look(int line, int exact, boolean probably, int possible, int theirs, String key)
		{
			this.theirs = theirs;
			this.key = key;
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
	private int theirs = -1;
	private int theirsFor;
	/** The last step of ours that Quest Helper was at for certain, its own number for it, and of which quest. */
	private int was;
	private int wasTheirs;
	private String wasQuest;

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
		Look out = new Look(sure, exactFor >= STEADY ? exact : -1, probably && probablyFor >= STEADY, now.possible, now.theirs, now.key);
		out.left = left(route, at, now, out.exact);
		return out;
	}

	/**
	 * Most steps of Quest Helper have no single partner among ours: "Cross the stepping stones" lies somewhere in our "Navigate to the end
	 * of the caves". When it was at our step before that and has gone on, that step is done all the same.
	 */
	private int left(Route route, int at, Look now, int exactly)
	{
		theirsFor = now.theirs == theirs ? theirsFor + 1 : 0;
		theirs = now.theirs;
		Line l = at >= 0 && at < route.lines.size() ? route.lines.get(at) : null;
		if (l == null || l.step == null || l.quest == null || theirs < 0 || theirsFor < STEADY)
		{
			return -1;
		}
		if (exactly >= 0)
		{
			was = route.lines.get(exactly).step.n;
			wasTheirs = theirs;
			wasQuest = l.quest.name;
			return -1;
		}
		HelperSteps.Quest q = steps.quest(l.quest.name);
		boolean saw = l.quest.name.equals(wasQuest);
		// Not seen at the step before: the player was further from the start. Then its place alone has to say it, for longer.
		int to = saw ? q.left(now.key, was, wasTheirs, theirs) : theirsFor >= 2 * CERTAIN ? q.left(now.key, l.step.n, Integer.MAX_VALUE, theirs) : 0;
		int end = route.endOfRun(at);
		int line = -1;
		for (int i = at; to > 0 && i < end; i++)
		{
			if (route.lines.get(i).step != null && route.lines.get(i).step.n >= to)
			{
				line = i;
				break;
			}
		}
		line = to > 0 && line < 0 ? end - 1 : line;
		return line > at && (theirsFor >= CERTAIN || route.lines.subList(at, line).stream().noneMatch(Next::dangerous)) ? line : -1;
	}

	void forget()
	{
		line = -1;
		exact = -1;
		probably = false;
		lineFor = 0;
		exactFor = 0;
		probablyFor = 0;
		theirs = -1;
		theirsFor = 0;
		wasQuest = null;
	}

	/**
	 * For any quest of the route, also one that Quest Helper does not have open: the first step of ours that can still be to do, by Quest
	 * Helper's own conditions. Every step before it is done, for certain. 0 when that is not known. The same rule as in now().
	 */
	int behind(Guide.Quest quest, Facts facts)
	{
		HelperSteps.Quest q = steps == null || quest == null || (quest.varbit == null && quest.varp == null) ? null : steps.quest(quest.name);
		int number = q == null ? 0 : QuestProgress.number(quest, facts);
		if (number <= 0)
		{
			return 0;
		}
		Set<Integer> proven = Reckon.showing(q, number, facts, true);
		Set<Integer> shown = proven == null ? null : Reckon.showing(q, number, facts, false);
		if (shown == null || proven.isEmpty())
		{
			return 0;
		}
		String key = q.key(number);
		int first = Integer.MAX_VALUE;
		for (int c : proven)
		{
			first = Math.min(first, q.first(key, c, shown.contains(c) ? HelperSteps.CERTAIN : HelperSteps.RANGE));
		}
		return first == Integer.MAX_VALUE ? 0 : Math.max(0, first);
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
				return new Look(-1, -1, false, proven.size(), -1, null);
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
		return new Look(line, exact, line < end && about > last && last > 0, proven.size(), theirs, key);
	}
}
