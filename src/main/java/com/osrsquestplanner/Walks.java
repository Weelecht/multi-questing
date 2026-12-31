package com.osrsquestplanner;

import com.osrsquestplanner.connect.ShortestPathConnection;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.coords.WorldPoint;

/**
 * The walks between the next steps, tile by tile. Shortest Path works them out without showing them.
 * It drops every question that waits when a new path comes on screen, so with each page and also when the player leaves the path.
 * So an interrupted question is asked again, always, and nothing but a real answer counts as one. All on the client thread.
 */
@Slf4j
class Walks
{
	/** Without the world map, a walk is only asked for when one of its ends is this near: others cannot be on the minimap. */
	private static final int NEAR = 100;
	/** Ticks to wait for an answer that does not come at all. */
	private static final int PATIENCE = 25;
	/** Ticks until the same question is asked again: after no way was found, and after one was found, since teleports and doors change. The old walk stays until then. */
	private static final int AGAIN = 50;
	private static final int FRESH = 500;
	private static final int PAUSE = 5;
	private static final int KEPT = 400;

	private static final String WHO = "walk:";

	/** What we know of one walk. */
	private static class Known
	{
		private List<WorldPoint> squares = Collections.emptyList();
		/** When to ask, or to ask again. */
		private int due;
		/** The free teleports it does without. */
		private Set<Cooldown> without = Cooldown.ALL;
		/** Where it was asked from. */
		private Spot start;
		/** Where it ends, or null. */
		private Spot end;
		/** What there is to click on it, in order: doors, ladders, boats. */
		private List<Passage> passages = Collections.emptyList();
		/** Shortest Path has told this walk. */
		private boolean told;
	}

	private final ShortestPathConnection shortestPath;
	private final Map<String, Known> known = new LinkedHashMap<String, Known>(16, 0.75f, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Known> e)
		{
			return size() > KEPT;
		}
	};
	/** The walks that matter now, the most important first. */
	private Map<String, Ahead.Leg> wanted = Collections.emptyMap();
	/** For which walks a free teleport is kept, by their keys. */
	private Map<String, Set<Cooldown>> kept = Collections.emptyMap();
	/** Where the player will stand at the current step, or null. */
	private Spot stand;
	private int now;
	/** You stand at most this far from the place of a step. */
	private static final int BESIDE = 12;

	@Inject
	Walks(ShortestPathConnection shortestPath)
	{
		this.shortestPath = shortestPath;
	}

	void clear()
	{
		known.clear();
		wanted = Collections.emptyMap();
		kept = Collections.emptyMap();
		shortestPath.drop(WHO);
	}

	/** The squares of a walk, or an empty list while it is not known. */
	List<WorldPoint> of(Ahead.Leg l)
	{
		Known k = known.get(l.key());
		return k == null ? Collections.emptyList() : k.squares;
	}

	/** What there is to click on a walk, in order, or null while it is not known. For the marks in the world (Coming). */
	List<Passage> passages(Ahead.Leg l)
	{
		Known k = known.get(l.key());
		return k == null || !k.told ? null : k.passages;
	}

	/**
	 * After want: more walks to work out, for the marks in the world alone. Only those that begin or end near the player, and nothing of
	 * them is drawn as a way.
	 */
	void also(Collection<Ahead.Leg> legs, Spot here)
	{
		Map<String, Ahead.Leg> out = new LinkedHashMap<>(wanted);
		for (Ahead.Leg l : legs)
		{
			if (here != null && (l.from.distance(here) <= NEAR || l.to.distance(here) <= NEAR))
			{
				out.putIfAbsent(l.key(), l);
			}
		}
		if (out.size() != wanted.size())
		{
			wanted = out;
			ask();
		}
	}

	/** Once a tick. */
	void tick()
	{
		now++;
		ask();
	}

	/** A free teleport used on one walk has to wait on the next. So none is counted on, except where it is kept for. */
	void keep(Map<String, Set<Cooldown>> forWalks)
	{
		kept = forWalks;
	}

	/** Where the way to the current step ends. */
	void stand(Spot at)
	{
		stand = at;
	}

	/**
	 * The square where the walk before this one ends. The place of a step can be a cave entrance or a person, and from such a square
	 * the way may start on the wrong side of a wall. Null when it is not known.
	 */
	private Spot start(Ahead.Leg leg)
	{
		Spot end = leg.first ? stand : null;
		for (Map.Entry<String, Ahead.Leg> e : wanted.entrySet())
		{
			Known k = e.getValue().to.same(leg.from) ? known.get(e.getKey()) : null;
			end = end == null && k != null ? k.end : end;
		}
		return end != null && end.plane == leg.from.plane && end.distance(leg.from) <= BESIDE ? end : null;
	}

	private Set<Cooldown> without(String key)
	{
		Set<Cooldown> without = EnumSet.allOf(Cooldown.class);
		without.removeAll(kept.getOrDefault(key, Collections.emptySet()));
		return without;
	}

	/** Which walks matter from now on. far: also those that cannot be on the minimap. */
	void want(Collection<Ahead.Leg> legs, Spot here, boolean far)
	{
		Map<String, Ahead.Leg> out = new LinkedHashMap<>();
		for (Ahead.Leg l : legs)
		{
			if (far || (here != null && (l.from.distance(here) <= NEAR || l.to.distance(here) <= NEAR)))
			{
				out.put(l.key(), l);
			}
		}
		wanted = out;
		ask();
	}

	/** Take in the answers. As soon as they come, so that a walk is drawn in the next frame and not at the next tick. */
	void heard()
	{
		Map<String, String> news = new HashMap<>();
		for (ShortestPathConnection.Walk w = shortestPath.next(WHO); w != null; w = shortestPath.next(WHO))
		{
			String id = w.id.substring(WHO.length());
			Known k = known.get(id);
			if (k == null)
			{
				continue;
			}
			if (!w.answered || Ride.of(w.transports, w.path).stream().anyMatch(r -> k.without.contains(r.cooldown)))
			{
				// This says nothing about the way: a failure, or Shortest Path had not read our settings yet.
				k.due = now + PAUSE;
				continue;
			}
			k.end = Costs.last(w.path);
			k.passages = Passage.of(w.transports, w.path);
			k.told = true;
			k.due = now + (w.squares.isEmpty() ? AGAIN : FRESH);
			if (k.squares.isEmpty() || !w.squares.isEmpty())
			{
				k.squares = w.squares;
			}
			news.put(id, w.squares.isEmpty() ? "none, " + w.reason : w.squares.size() + " squares");
		}
		news.forEach((id, what) -> log.debug("Walk between next steps {}: {}", id, what));
		ask();
	}

	private void ask()
	{
		if (!shortestPath.there())
		{
			return;
		}
		for (Map.Entry<String, Ahead.Leg> e : wanted.entrySet())
		{
			Known k = known.computeIfAbsent(e.getKey(), x -> new Known());
			Set<Cooldown> without = without(e.getKey());
			Spot start = start(e.getValue());
			start = start != null ? start : k.start != null ? k.start : e.getValue().from;
			if (k.due > now && k.without.equals(without) && start.same(k.start))
			{
				continue;
			}
			k.due = now + PATIENCE;
			k.without = without;
			k.start = start;
			shortestPath.ask(WHO + e.getKey(), point(start), point(e.getValue().to), Cooldown.settings(without));
		}
	}

	private static WorldPoint point(Spot s)
	{
		return new WorldPoint(s.x, s.y, s.plane);
	}
}
