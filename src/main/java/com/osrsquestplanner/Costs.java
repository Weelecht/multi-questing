package com.osrsquestplanner;

import com.osrsquestplanner.connect.ShortestPathConnection;
import java.util.*;
import javax.inject.Inject;
import lombok.RequiredArgsConstructor;
import net.runelite.api.coords.WorldPoint;

/** How long ways take, with and without a kind of teleport. Shortest Path works them out without showing them. All on the client thread. */
@RequiredArgsConstructor(onConstructor_ = @Inject)
class Costs
{
	private static final String WHO = "cost:";
	/** Ticks that an answer is good for: what you carry changes. */
	private static final int FRESH = 200;

	static class Cost
	{
		/** False too when the search failed. */
		final boolean reached;
		final int ticks;
		private final List<Ride> rides;
		/** Where you stand after it, or null. Not always the place itself: that can be a cave entrance or a person, and from such a square the way starts on the wrong side. */
		final Spot end;

		private Cost(ShortestPathConnection.Walk w)
		{
			reached = !w.squares.isEmpty();
			ticks = w.cost;
			end = last(w.path);
			rides = Ride.of(w.transports, w.path);
		}

		boolean uses(Cooldown c)
		{
			return rides.stream().anyMatch(r -> r.cooldown == c);
		}
	}

	static Spot last(List<WorldPoint> path)
	{
		WorldPoint p = path.isEmpty() ? null : path.get(path.size() - 1);
		return Spot.of(p);
	}

	private static class Known
	{
		private Cost cost;
		private int due;
		private Collection<Cooldown> without;
	}

	private final ShortestPathConnection shortestPath;
	private final Map<String, Known> known = new HashMap<>();
	private int now;

	void clear()
	{
		shortestPath.drop(WHO);
		known.clear();
	}

	/** What is not known yet is no longer needed. */
	void stop()
	{
		shortestPath.drop(WHO);
		known.values().removeIf(k -> k.cost == null);
	}

	void tick()
	{
		now++;
	}

	/** @return null while it is not known; it is asked then. player: from where the player is, which is about at from */
	Cost of(Spot from, boolean player, Spot to, Collection<Cooldown> without)
	{
		String key = (player ? "player " : "") + from.x + "," + from.y + "," + from.plane + ">" + to.x + "," + to.y + "," + to.plane + new TreeSet<>(without);
		Known k = known.get(key);
		if (k == null || k.due <= now)
		{
			k = new Known();
			k.due = now + FRESH;
			k.without = without;
			known.put(key, k);
			shortestPath.ask(WHO + key, player ? null : from.world(), to.world(), Cooldown.settings(without));
		}
		return k.cost;
	}

	void heard()
	{
		for (ShortestPathConnection.Walk w = shortestPath.next(WHO); w != null; w = shortestPath.next(WHO))
		{
			Known k = known.get(w.id.substring(WHO.length()));
			if (k == null)
			{
				continue;
			}
			Cost c = new Cost(w);
			if (k.without.stream().anyMatch(c::uses))
			{
				// Shortest Path had not read our settings yet: as good as no answer.
				k.due = now + 1;
				continue;
			}
			k.cost = c;
		}
	}
}
