package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * How far the player is in every quest of the route that is under way, by Quest Helper's own conditions: see HelperWatch.behind. The
 * quest's number alone is often the same for many steps, so without this a new route began each quest at the first of them. All quests
 * are looked at right after a route is loaded, after signing in and when a number of the route changed; later one at each tick. An answer
 * counts once it was the same a few times. No RuneLite in here.
 */
class Behind
{
	/** Where the player stands decides more here than what is done: away from the quest it would look one step further (BehindTest found them). */
	private static final List<String> BY_PLACE = Arrays.asList("Song of the Elves", "The Garden of Death");
	/** So many ticks everything is looked at. */
	private static final int FRESH = 10;

	private final Map<String, Integer> seen = new HashMap<>();
	private final Map<String, Integer> times = new HashMap<>();
	private final Map<String, Integer> sure = new HashMap<>();
	private int fresh = FRESH;
	private int turn;

	/** Another route, or another account: forget everything and look at all of it. */
	void afresh()
	{
		seen.clear();
		times.clear();
		sure.clear();
		fresh = FRESH;
	}

	/** A number of the route changed: look at everything again for a moment. */
	void again()
	{
		fresh = Math.max(fresh, HelperWatch.STEADY + 1);
	}

	/** Once a tick. @return whether something new is certain */
	boolean tick(HelperWatch watch, Collection<Guide.Quest> quests, Facts facts)
	{
		if (watch.steps == null || quests.isEmpty())
		{
			return false;
		}
		List<Guide.Quest> list = new ArrayList<>(quests);
		boolean news = false;
		if (fresh > 0)
		{
			fresh--;
		}
		else
		{
			list = Collections.singletonList(list.get(Math.floorMod(turn++, list.size())));
		}
		for (Guide.Quest q : list)
		{
			int n = step(watch, q, facts);
			Integer before = seen.put(q.name, n);
			int same = before != null && before == n ? times.merge(q.name, 1, Integer::sum) : 0;
			if (same == 0)
			{
				times.put(q.name, 0);
			}
			if (n > 0 && same >= HelperWatch.STEADY && !Integer.valueOf(n).equals(sure.put(q.name, n)))
			{
				news = true;
			}
		}
		return news;
	}

	/** For the copy of the account, at this moment: by RuneLite's name of each quest under way { every step before this one is done, how many steps it has }. */
	static Map<String, int[]> places(HelperWatch watch, Collection<Guide.Quest> quests, Facts facts)
	{
		Map<String, int[]> out = new TreeMap<>();
		for (Guide.Quest q : quests)
		{
			int n = q.id == null ? 0 : step(watch, q, facts);
			if (n > 1)
			{
				out.put(q.id, new int[]{n, q.steps()});
			}
		}
		return out;
	}

	private static int step(HelperWatch watch, Guide.Quest q, Facts facts)
	{
		return QuestProgress.underWay(q, facts) && !BY_PLACE.contains(q.name) ? watch.behind(q, facts) : 0;
	}

	/** By quest: every step before this one is done. */
	Map<String, Integer> sure()
	{
		return sure;
	}
}
