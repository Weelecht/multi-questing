package com.osrsquestplanner;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Watches what the player does at the current step, to notice that it is done when the quest's number does not tell. Only what is certain
 * enough: a wrong guess takes away the step that the player is at. No RuneLite in here.
 */
class Doing
{
	/** What there is to see in one game tick. */
	static class Sight
	{
		Spot here;
		/** Some conversation or message is on screen. */
		boolean talking;
		/** Who speaks, or null. */
		String speaker;
		/** The answers to choose from. */
		List<String> options = Collections.emptyList();
		/** The quest's number. */
		int number;
		/** What is carried, by its name in the game. */
		Map<String, Integer> carried = Collections.emptyMap();
		/** Items leave the bag for the bank, or because the player drops them. */
		boolean puttingAway;
	}

	/** You have reached an exact place when you are this close. */
	static final int THERE = 4;
	/** Ticks without a conversation before it is over: between two pages there can be a gap. */
	static final int OVER = 2;
	private static final int NEAR = 8;
	/** More than anyone runs in a tick. */
	private static final int LEAP = 15;

	private Line line;
	private Deed deed;
	private Answers answers;
	private Spot last;
	private int number;
	private boolean rose;
	/** This conversation began before the step came up, so it belongs to the step before it. */
	private boolean stale;
	private boolean met;
	private boolean answered;
	private int silent;
	private boolean brokenOff;
	private boolean wasTalking;
	private Map<String, Integer> start = Collections.emptyMap();
	private Map<String, Integer> most = new HashMap<>();
	private String done;

	void clear()
	{
		line = null;
	}

	/** Once a tick. next: the line after this one when it belongs to the same quest, or null. @return why this step is done, or null */
	String tick(Line now, Line next, Sight s)
	{
		if (now != line)
		{
			line = now;
			deed = Deed.of(now);
			answers = now == null || now.step == null || now.step.chat.isEmpty() ? null : new Answers(now.step.chat);
			last = s.here;
			number = s.number;
			rose = false;
			stale = s.talking;
			met = false;
			answered = answers == null;
			silent = 0;
			brokenOff = false;
			wasTalking = s.talking;
			start = s.carried;
			most = new HashMap<>(s.carried);
			done = null;
		}
		if (!Deed.open(now))
		{
			return null;
		}
		talk(s);
		if (s.number > number)
		{
			rose = true;
		}
		number = s.number;
		boolean quiet = !s.talking && silent >= OVER;
		// These stay true. Reaching a place and having an item are looked at afresh each time.
		if (done == null && quiet && deed != null && deed.kind == Deed.Kind.TALK && met && answered && !brokenOff)
		{
			done = "you talked to " + now.step.npc;
		}
		if (done == null && quiet && rose && (met || (now.spot != null && now.spot.exact && s.here != null && now.spot.distance(s.here) <= NEAR)))
		{
			done = "the quest went on while you were at this step";
		}
		String why = done != null ? done : deed == null ? null : deed.kind == Deed.Kind.GO ? go(next, s) : deed.kind == Deed.Kind.GET ? get(s) : deed.kind == Deed.Kind.USE ? use(s) : null;
		last = s.here;
		return why;
	}

	private void talk(Sight s)
	{
		if (!s.talking)
		{
			if (wasTalking && !stale && met)
			{
				// Walking away ends a conversation in the tick of the first step. At its real end you stand still, or are taken elsewhere.
				int moved = last == null || s.here == null ? 0 : last.distance(s.here);
				brokenOff = moved > 0 && moved <= 2;
				met = !brokenOff;
			}
			stale = false;
			silent++;
		}
		else if (!stale)
		{
			silent = 0;
			met |= deed != null && deed.who != null && s.speaker != null && same(Deed.plain(s.speaker), deed.who);
			answered |= answers != null && !s.options.isEmpty() && answers.find(s.options) >= 0;
			brokenOff &= !met;
		}
		wasTalking = s.talking;
	}

	/** The guide may say "Martin" where the game says "Martin the Master Gardener". */
	private static boolean same(String a, String b)
	{
		return a.length() > 2 && (a.startsWith(b) || b.startsWith(a));
	}

	private String go(Line next, Sight s)
	{
		Spot to = line.spot;
		if (s.here == null || to == null)
		{
			return null;
		}
		if (to.exact && !deed.passage && to.distance(s.here) <= THERE && to.plane == s.here.plane)
		{
			return "you are there";
		}
		if (to.exact && deed.passage && last != null && to.distance(last) <= THERE + 2 && (last.plane != s.here.plane || last.distance(s.here) > LEAP))
		{
			done = "you went through";
			return done;
		}
		Spot after = next == null ? null : next.spot;
		return after != null && after.exact && after.distance(to) > 12 && after.distance(s.here) <= THERE && after.plane == s.here.plane ? "you are at the place of the next step" : null;
	}

	private String get(Sight s)
	{
		for (Map.Entry<String, Integer> e : s.carried.entrySet())
		{
			int asks = deed.asks(e.getKey());
			if (asks > 0 && e.getValue() - (deed.fresh ? start.getOrDefault(e.getKey(), 0) : 0) >= asks)
			{
				return "you have the " + e.getKey();
			}
		}
		return null;
	}

	private String use(Sight s)
	{
		for (Map.Entry<String, Integer> e : most.entrySet())
		{
			int left = s.carried.getOrDefault(e.getKey(), 0);
			if (s.puttingAway)
			{
				e.setValue(left);
				continue;
			}
			int asks = deed.asks(e.getKey());
			if (asks > 0 && e.getValue() - left >= asks)
			{
				done = "you used the " + e.getKey();
			}
		}
		s.carried.forEach((k, n) -> most.merge(k, n, Math::max));
		return done;
	}
}
