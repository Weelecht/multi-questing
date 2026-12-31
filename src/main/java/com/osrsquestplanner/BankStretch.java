package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.List;

/**
 * The part of the route from the line in the box up to the next stop with a bank: what is needed in it has to leave the bank now.
 * A stop has a bank when the route marks it (the planner's own bank visits), or in a route without any mark when a bank is close to it.
 */
final class BankStretch
{
	/** Never further ahead than this: nobody packs for the whole route. */
	static final int MOST_STOPS = 15;
	/** Tiles from a stop to a bank that still make it a stop with a bank. */
	static final int NEAR = 30;

	/** The line in the box. */
	final int from;
	/** The last line of the stretch: the journey to the stop with the bank, or the last line looked at. Before from when the route is over. */
	final int end;
	/** The stop with the next bank, counted from 0, or -1 when none is in sight. */
	final int bankStop;

	BankStretch(int from, int end, int bankStop)
	{
		this.from = from;
		this.end = end;
		this.bankStop = bankStop;
	}

	/** position: the line the player is at, as Tracker.position() gives it. The stop that the player is at does not end the stretch. */
	static BankStretch of(Route route, int position, Banks banks)
	{
		if (route == null || position < 0 || position >= route.lines.size())
		{
			return new BankStretch(Math.max(0, position), Math.max(0, position) - 1, -1);
		}
		int here = route.lines.get(position).stop;
		boolean marked = route.file.stops.stream().anyMatch(s -> s.bank);
		int last = Math.min(route.stops() - 1, here + MOST_STOPS);
		if (route.bankSteps())
		{
			// The planner's bank visits are lines of their own (BankStep): the stretch ends right before the next one, wherever in a stop it is.
			// Not before a deposit box, which gives nothing out.
			int end = route.endLine(last) - 1;
			for (int i = position + 1; i <= end; i++)
			{
				if (route.lines.get(i).kind == Line.Kind.BANK && !route.lines.get(i).bank.box)
				{
					return new BankStretch(position, i - 1, route.lines.get(i).stop);
				}
			}
			return new BankStretch(position, Math.max(position, end), -1);
		}
		for (int s = here + 1; s <= last; s++)
		{
			if (marked ? route.file.stops.get(s).bank : banks != null && banks.near(route.file.stops.get(s).spot(), NEAR))
			{
				return new BankStretch(position, Math.max(position, route.firstLine(s)), s);
			}
		}
		return new BankStretch(position, Math.max(position, route.endLine(last) - 1), -1);
	}

	boolean has(int line)
	{
		return line >= from && line <= end;
	}

	/** The stops whose journey lies in the stretch, in order: the one of the line in the box only while that line is its journey. */
	List<RouteFile.Stop> journeys(Route route)
	{
		List<RouteFile.Stop> out = new ArrayList<>();
		for (int i = from; i <= end && i < route.lines.size(); i++)
		{
			Line l = route.lines.get(i);
			boolean first = i == route.firstLine(l.stop);
			if (first && (i > from || l.kind == Line.Kind.TRAVEL))
			{
				out.add(route.stop(l));
			}
		}
		return out;
	}
}
