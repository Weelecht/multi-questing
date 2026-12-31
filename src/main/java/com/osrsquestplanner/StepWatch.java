package com.osrsquestplanner;

import java.util.Locale;

/**
 * Watches which step Quest Helper shows, to notice that a visit is over before the quest's own number tells. No RuneLite in here.
 *
 * Certain only when Quest Helper went from a step that we know is part of this visit to one that we know comes after it, and stays there.
 * If it goes back and forth, or only the place of the new step fits, the visit is "probably over" and the player decides. A player who was
 * further than the plan from the start never shows the visit itself: then one exact step after it, for twice as long, is as good.
 */
class StepWatch
{
	enum Sign
	{
		NONE, PROBABLY, SURE
	}

	/** Ticks that a step has to stay before we believe it. */
	static final int STEADY = 3;
	static final int CERTAIN = 8;

	private Line first;
	private boolean inside;
	private boolean wavered;
	private int beyond;
	private String words;
	private int steady;

	/** Where Quest Helper is in the part of the quest around one line. */
	static class Place
	{
		static final Place UNKNOWN = new Place(-1, false);

		/** Index in the route of the first step of ours that it can be, or -1. */
		final int line;
		/** Whether it is that one step and no other. */
		final boolean exact;

		private Place(int line, boolean exact)
		{
			this.line = line;
			this.exact = exact;
		}
	}

	/**
	 * Once a tick: the step of ours that Quest Helper shows for certain, once it stays there for a moment. Leaving a fight behind takes longer:
	 * the warning must not go while the player is still in it.
	 */
	Place place(Route route, int at, String now)
	{
		steady = now != null && now.equals(words) ? steady + 1 : 0;
		words = now;
		Line line = at < route.lines.size() ? route.lines.get(at) : null;
		int[] seen = now == null || steady < STEADY || line == null || line.quest == null ? null : line.quest.seen.get(key(now));
		if (seen == null || seen.length < 3 || seen[2] != 1)
		{
			return Place.UNKNOWN;
		}
		int end = route.endOfRun(at);
		for (int i = route.startOfRun(at); i < end; i++)
		{
			Guide.Step s = route.lines.get(i).step;
			if (s != null && s.n >= seen[0] && s.n <= seen[1])
			{
				return i > at && steady < CERTAIN && route.lines.subList(at, i).stream().anyMatch(Next::dangerous) ? Place.UNKNOWN : new Place(i, seen[0] == seen[1]);
			}
		}
		return Place.UNKNOWN;
	}

	/** Once a tick. words: the text of the step that Quest Helper shows for this quest, or null. */
	Sign tick(Route route, int at, String words)
	{
		Line now = at < route.lines.size() ? route.lines.get(at) : null;
		if (now == null || now.kind != Line.Kind.STEP || now.quest == null)
		{
			first = null;
			return Sign.NONE;
		}
		int end = route.endOfRun(at);
		// The same visit as long as its last line is the same, also when lines in it get ticked.
		if (route.lines.get(end - 1) != first)
		{
			first = route.lines.get(end - 1);
			inside = false;
			wavered = false;
			beyond = 0;
		}
		int start = at;
		while (start > 0 && route.lines.get(start - 1).kind == Line.Kind.STEP && route.lines.get(start - 1).title.equals(now.title))
		{
			start--;
		}
		int low = Integer.MAX_VALUE;
		int high = 0;
		for (int i = start; i < end; i++)
		{
			Guide.Step s = route.lines.get(i).step;
			if (s != null)
			{
				low = Math.min(low, s.n);
				high = Math.max(high, s.n);
			}
		}
		int[] seen = words == null || high == 0 ? null : now.quest.seen.get(key(words));
		if (seen == null || seen.length < 3)
		{
			beyond = 0;
			return Sign.NONE;
		}
		boolean known = seen[2] == 1;
		if (seen[0] <= high)
		{
			wavered |= beyond >= STEADY;
			inside |= known && seen[1] >= low;
			beyond = 0;
			return Sign.NONE;
		}
		beyond++;
		if (known && inside && !wavered && beyond >= CERTAIN)
		{
			return Sign.SURE;
		}
		if (known && !inside && !wavered && seen[0] == seen[1] && beyond >= 2 * CERTAIN)
		{
			return Sign.SURE;
		}
		return beyond >= STEADY ? Sign.PROBABLY : Sign.NONE;
	}

	/** The same as textKey in runelite/scripts/lib/guide.mjs. */
	static String key(String words)
	{
		return Integer.toString(words.toLowerCase(Locale.ENGLISH).replaceAll("<[^>]*>", "").replaceAll("[^a-z0-9]", "").hashCode(), 36);
	}
}
