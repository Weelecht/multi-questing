package com.osrsquestplanner;

import java.util.*;
import lombok.RequiredArgsConstructor;
import net.runelite.api.coords.WorldPoint;

/** One transport on a way that Shortest Path worked out, in its own words. Ride makes the lines in the box from it, Passage the marks in the world. */
@RequiredArgsConstructor
final class Transport
{
	private final Map<?, ?> told;
	final Spot from;
	final Spot to;
	/** The place on the path where it brings you. */
	final int at;

	/** In the order of the way, without those that do not say where they begin and end. */
	static List<Transport> of(List<?> transports, List<WorldPoint> path)
	{
		List<Transport> out = new ArrayList<>();
		int at = 0;
		for (Object o : transports)
		{
			Map<?, ?> t = o instanceof Map ? (Map<?, ?>) o : Map.of();
			Object a = t.get("origin");
			Object b = t.get("destination");
			if (!(a instanceof WorldPoint) || !(b instanceof WorldPoint))
			{
				continue;
			}
			for (int i = at + 1; i < path.size(); i++)
			{
				if (path.get(i).equals(b) && path.get(i - 1).equals(a))
				{
					at = i;
					break;
				}
			}
			out.add(new Transport(t, Spot.of((WorldPoint) a), Spot.of((WorldPoint) b), at));
		}
		return out;
	}

	/** Never marks of ours or theirs in the words. */
	String text(String name)
	{
		Object o = told.get(name);
		return o instanceof String ? ((String) o).replaceAll("[<>]", "").trim() : "";
	}
}
