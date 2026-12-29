package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;

/** The steps after this one, as numbered signs and the walks between them. Like the points inside a stop on the web page's map. No RuneLite in here. */
class Ahead
{
	static final Ahead NOTHING = new Ahead(Collections.emptyList(), Collections.emptyList());
	/** Places as close as this share one sign, as on the web page. */
	private static final int TOGETHER = 3;

	/** One place: 1 is the next step, 2 the one after it. */
	static class Sign
	{
		final Spot spot;
		/** Of the first step here. */
		final Line.Kind kind;
		/** Its numbers, each with its step. */
		final TreeMap<Integer, Line> steps = new TreeMap<>();
		/** Only for the flag where the route starts: what to read there. Else null. */
		final String start;

		private Sign(Spot spot, Line.Kind kind)
		{
			this(spot, kind, null);
		}

		private Sign(Spot spot, Line.Kind kind, String start)
		{
			this.spot = spot;
			this.kind = kind;
			this.start = start;
		}
	}

	/** From one place to the next. */
	static class Leg
	{
		final Spot from;
		final Spot to;
		/** The walk that starts at the current step. */
		final boolean first;

		private Leg(Spot from, Spot to, boolean first)
		{
			this.from = from;
			this.to = to;
			this.first = first;
		}

		boolean exact()
		{
			return from.exact && to.exact;
		}

		String key()
		{
			return Ahead.key(from, to);
		}
	}

	final List<Sign> signs;
	final List<Leg> legs;

	private Ahead(List<Sign> signs, List<Leg> legs)
	{
		this.signs = signs;
		this.legs = legs;
	}

	/** quiet: this close to a fight its sign is left out. A step without a place keeps its number, so 5 is always the fifth step from now. */
	static Ahead of(Line now, List<Line> next, Spot here, int quiet)
	{
		List<Sign> signs = new ArrayList<>();
		List<Leg> legs = new ArrayList<>();
		Spot last = now == null ? null : now.spot;
		boolean first = true;
		for (int i = 0; i < next.size(); i++)
		{
			Line l = next.get(i);
			if (l.spot == null || (l.fight() && here != null && l.spot.distance(here) <= quiet))
			{
				continue;
			}
			Sign at = signs.stream().filter(s -> together(s.spot, l.spot)).findFirst().orElse(null);
			if (at == null)
			{
				at = new Sign(l.spot, l.kind);
				signs.add(at);
			}
			at.steps.put(i + 1, l);
			if (last != null && !together(last, l.spot))
			{
				legs.add(new Leg(last, l.spot, first));
				first = false;
			}
			last = l.spot;
		}
		return new Ahead(signs, legs);
	}

	/**
	 * With the flag where the route starts and the walk from there to the first place, for as long as nothing at the first stop is done.
	 * The way from the player to that place is drawn as always, so somebody who stands elsewhere does not have to go to the start first.
	 */
	Ahead from(Tracker t)
	{
		Line now = t.current();
		RouteFile.Start start = t.route.file.start;
		if (start == null || now == null || now.stop != 0)
		{
			return this;
		}
		for (int i = 0; i < t.route.endLine(0); i++)
		{
			// A journey is passed on arriving, so then the start is behind the player as well.
			if (t.tick(i) != Tracker.Tick.OPEN)
			{
				return this;
			}
		}
		Spot from = start.spot();
		RouteFile.Stop first = t.route.file.stops.get(0);
		Spot to = now.spot != null ? now.spot : first.spot();
		List<Sign> more = new ArrayList<>(signs);
		more.add(new Sign(from, null, "The route starts here" + (start.place.isEmpty() ? "" : ": " + start.place) + ". First go to " + first.place + (first.travel != null ? ": " + first.travel : first.boat ? " by boat" : "") + "."));
		List<Leg> walks = new ArrayList<>(legs);
		if (to != null && !together(from, to))
		{
			walks.add(new Leg(from, to, false));
		}
		return new Ahead(more, walks);
	}

	static String key(Spot from, Spot to)
	{
		return from.x + "," + from.y + "," + from.plane + ">" + to.x + "," + to.y + "," + to.plane;
	}

	static boolean together(Spot a, Spot b)
	{
		return a.plane == b.plane && a.distance(b) <= TOGETHER;
	}

	/** 1, 2, 3 and 5 as "1-3,5". */
	static String label(Collection<Integer> numbers)
	{
		StringBuilder b = new StringBuilder();
		int from = 0;
		int to = 0;
		for (int n : new TreeSet<>(numbers))
		{
			if (from > 0 && n == to + 1)
			{
				to = n;
				continue;
			}
			add(b, from, to);
			from = n;
			to = n;
		}
		add(b, from, to);
		return b.toString();
	}

	private static void add(StringBuilder b, int from, int to)
	{
		if (from > 0)
		{
			b.append(b.length() == 0 ? "" : ",").append(from).append(to == from ? "" : "-" + to);
		}
	}
}
