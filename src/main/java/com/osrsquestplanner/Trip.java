package com.osrsquestplanner;

import com.osrsquestplanner.connect.ShortestPathConnection;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.coords.WorldPoint;

/**
 * The boats and teleports between the player and the current step. The route only names those between two stops, and Shortest Path knows
 * what this player can use, so it is asked. It searches as it does for the path on screen. All on the client thread.
 */
@Slf4j
class Trip
{
	/** This far off the path, Shortest Path works out a new one as well. */
	private static final int OFF = 12;
	private static final int PATIENCE = 25;
	private static final int PAUSE = 5;
	/** At least this long between two searches for the same place. */
	private static final int AGAIN = 10;

	/** A teleport takes up to 25 ticks. If you have not arrived by then, it was used for something else. */
	private static final int CAST = 30;
	/** From this many squares on, a free teleport would have been worth it. */
	private static final int LONG = 100;

	private static final String WHO = "trip:";
	/** Ticks that the path and the box wait for the comparison, so that they do not show one way and then another. */
	private static final int HOLD = 3;
	/** Ticks that a comparison may take. After that the teleport is simply used now. */
	private static final int LOOK = 40;
	/** What a later step has to save more, in ticks, to be worth another way now. */
	private static final int MARGIN = 20;
	/** Doing something takes about this long, in ticks. Little on purpose, like the planner: a teleport is rather thought to wait still. */
	private static final int DOING = 10;
	/** What a teleport saves when there is no way without it. */
	private static final int NO_OTHER = 5000;

	private final ShortestPathConnection shortestPath;
	private final Costs costs;
	private final Client client;
	/** The free teleports that are left out here, with the number of the step they are better for. Replaced as a whole. */
	private volatile Map<Cooldown, String> saved = Collections.emptyMap();
	/** The same for the walk they are for, by its key. */
	private Map<String, Set<Cooldown>> kept = Collections.emptyMap();
	/** Those that were compared with the steps after this. */
	private volatile Set<Cooldown> compared = Collections.emptySet();
	private int since;
	private int cost;
	private boolean redraw;
	private int aimed;
	/** Whether the comparison for this place is over. */
	private boolean ready;
	/** Whether there is something to show. */
	private volatile boolean open;
	private Spot here;
	private List<Line> next = Collections.emptyList();
	private Function<Line, String> number = l -> "";
	/** Minutes until each can be used again. Replaced as a whole. */
	private volatile int[] waits = new int[Cooldown.values().length];
	/** When a teleport of this trip was used, or -1. */
	private int used = -1;
	private Spot goal;
	private int asked;
	private int askedAt;
	/** For the log: only what is new. */
	private String said = "";
	/** The tick to ask at, or -1 when we have an answer. */
	private int due = -1;
	private int now;
	private List<WorldPoint> path = Collections.emptyList();
	private List<Ride> all = Collections.emptyList();
	/** What there is to click on the whole way, in order: doors, ladders, boats. For the marks in the world (Coming). */
	private List<Passage> ways = Collections.emptyList();
	/** How far along the path the player is. */
	private int at;
	private volatile List<Ride> rides = Collections.emptyList();
	private volatile List<Passage> passages = Collections.emptyList();
	private volatile boolean noWay;
	private volatile int squares;

	@Inject
	Trip(ShortestPathConnection shortestPath, Costs costs, Client client)
	{
		this.costs = costs;
		this.client = client;
		this.shortestPath = shortestPath;
	}

	/** What is still to come, in order. */
	List<Ride> rides()
	{
		return rides;
	}

	/** The doors, ladders and boats that are still to come on the way, in order. */
	List<Passage> passages()
	{
		return passages;
	}

	/** Whether Shortest Path has told the way to the present goal. Not yet, never without it, and not while its path is switched off. */
	boolean told()
	{
		return !path.isEmpty();
	}

	/** Minutes until this one can be used, 0 when it can now. */
	int wait(Cooldown c)
	{
		return waits[c.ordinal()];
	}

	/** Whether it is known which teleports to leave out, or that takes too long. */
	boolean ready()
	{
		return goal == null || ready || now - aimed >= HOLD || !shortestPath.there();
	}

	/** Whether the box can show this way. False at first, until it is sure. */
	boolean open()
	{
		return open;
	}

	/** The free teleports that can be used now but are worth more later, with the number of that step. */
	Map<Cooldown, String> saved()
	{
		return saved;
	}

	/** Whether this one is still being compared with the steps after this. */
	boolean looking(Cooldown c)
	{
		return wait(c) == 0 && !compared.contains(c);
	}

	/** Which walk between later steps a free teleport is kept for. */
	Map<String, Set<Cooldown>> kept()
	{
		return kept;
	}

	/** The free teleports that have to wait now, when the way is so long that they matter and does not use them. */
	List<Cooldown> missed()
	{
		List<Ride> now = rides;
		return now.isEmpty() && squares < LONG ? Collections.emptyList()
			: Arrays.stream(Cooldown.values()).filter(c -> wait(c) > 0 && now.stream().noneMatch(r -> r.cooldown == c)).collect(Collectors.toList());
	}

	/** Where the way ends, or null while it is not known. */
	Spot end()
	{
		return Costs.last(path);
	}

	/** How many squares are left. */
	int squares()
	{
		return squares;
	}

	/**
	 * Look at the clocks of the free teleports. Shortest Path leaves out one that has to wait, but does not look again by itself.
	 * @return whether the way has to be worked out again, the one on screen too
	 */
	boolean turned()
	{
		int[] before = waits;
		int[] after = new int[before.length];
		long minute = System.currentTimeMillis() / 60000;
		boolean ready = false;
		for (Cooldown c : Cooldown.values())
		{
			int i = c.ordinal();
			after[i] = c.left(client.getVarpValue(c.varp), minute);
			ready |= before[i] > 0 && after[i] == 0;
			if (before[i] == 0 && after[i] > 0 && rides.stream().anyMatch(r -> r.cooldown == c))
			{
				used = now;
			}
		}
		// First whether it matters, with what was known until now.
		boolean better = ready && goal != null && due < 0 && !missed().isEmpty();
		waits = after;
		if (better)
		{
			forgetSaved();
		}
		boolean again = redraw;
		redraw = false;
		boolean gone = used >= 0 && now - used >= CAST;
		if (gone)
		{
			used = -1;
			gone = rides.stream().anyMatch(r -> r.cooldown != null && wait(r.cooldown) > 0);
		}
		if (better || gone)
		{
			log.debug("The way is worked out again: {}", better ? "a free teleport can be used again" : "the teleport on it has to wait now");
			due = now;
			return true;
		}
		return again;
	}

	/** Whether Shortest Path does not get to the place at all. */
	boolean noWay()
	{
		return noWay;
	}

	void clear()
	{
		goal = null;
		due = -1;
		asked++;
		shortestPath.drop(WHO);
		costs.stop();
		forgetSaved();
		empty();
		ready = false;
		open = false;
	}

	/** Also what is known about later steps: for another route or another player. */
	void forget()
	{
		clear();
		costs.clear();
	}

	private void forgetSaved()
	{
		saved = Collections.emptyMap();
		kept = Collections.emptyMap();
		compared = Collections.emptySet();
		redraw = false;
	}

	/** After every change. */
	private void show()
	{
		open |= goal != null && due < 0 && (ready || now - aimed >= HOLD);
	}

	private void empty()
	{
		path = Collections.emptyList();
		all = Collections.emptyList();
		rides = Collections.emptyList();
		ways = Collections.emptyList();
		passages = Collections.emptyList();
		at = 0;
		squares = 0;
		used = -1;
		noWay = false;
	}

	/** Where to, or null for nowhere. Before the path on screen is asked for: that leaves out the same teleports. */
	void aim(Spot to)
	{
		if (to == null)
		{
			if (goal != null)
			{
				clear();
			}
			return;
		}
		if (!to.same(goal))
		{
			clear();
			goal = to;
			due = now;
			aimed = now;
		}
	}

	/** After the path on screen was asked for. next: the steps after this one. number: how the box calls a step. */
	void want(Spot here, List<Line> next, Function<Line, String> number)
	{
		this.here = here;
		this.next = next;
		this.number = number;
		follow(here);
		compare();
		show();
		ask();
	}

	/**
	 * A free teleport used here has to wait when one of the next steps would need it. Where does it save the most?
	 * Only the steps before it is ready again count, and no further than a training, which takes long.
	 */
	private void compare()
	{
		if (goal == null || due >= 0 || here == null)
		{
			return;
		}
		boolean over = true;
		for (Cooldown c : Cooldown.values())
		{
			if (compared.contains(c) || wait(c) > 0 || rides.stream().noneMatch(r -> r.cooldown == c))
			{
				continue;
			}
			Set<Cooldown> with = saved.keySet();
			Set<Cooldown> without = new HashSet<>(with);
			without.add(c);
			boolean patient = now - since < LOOK;
			boolean known = true;
			Line best = null;
			String walk = null;
			int most = 0;
			Spot last = goal;
			Spot from = end() == null ? goal : end();
			int time = cost + DOING;
			for (Line l : next)
			{
				if (l.kind == Line.Kind.TRAIN || time >= c.minutes * 100)
				{
					break;
				}
				if (l.spot == null || Ahead.together(last, l.spot))
				{
					time += DOING;
					continue;
				}
				Costs.Cost quick = costs.of(from, false, l.spot, with);
				if (quick == null)
				{
					// Where the next walk starts is only known after this one.
					known = false;
					break;
				}
				boolean uses = quick.reached && quick.uses(c);
				Costs.Cost slow = uses ? costs.of(from, false, l.spot, without) : null;
				known &= slow != null || !uses;
				int saves = slow == null ? 0 : slow.reached ? slow.ticks - quick.ticks : NO_OTHER;
				if (saves > most)
				{
					most = saves;
					best = l;
					walk = Ahead.key(last, l.spot);
				}
				time += quick.ticks + DOING;
				last = l.spot;
				from = quick.end == null ? from : quick.end;
			}
			// Only when a later step wants it at all.
			Costs.Cost other = best == null ? null : costs.of(here, true, goal, without);
			known &= best == null || other != null;
			if (!known && patient)
			{
				over = false;
				continue;
			}
			Set<Cooldown> done = new HashSet<>(compared);
			done.add(c);
			compared = done;
			if (best == null || other == null || !other.reached || most <= other.ticks - cost + MARGIN)
			{
				log.debug("{} is best used now{}", c.label, best == null ? ": none of the next steps wants it" : ": it saves " + (other == null ? "?" : other.ticks - cost) + " ticks here and " + most + " at " + number.apply(best));
				continue;
			}
			log.debug("{} is kept for {}: it saves {} ticks here and {} there", c.label, number.apply(best), other.ticks - cost, most);
			Map<Cooldown, String> more = new EnumMap<>(Cooldown.class);
			more.putAll(saved);
			more.put(c, number.apply(best));
			saved = more;
			Map<String, Set<Cooldown>> walks = new HashMap<>(kept);
			walks.computeIfAbsent(walk, x -> EnumSet.noneOf(Cooldown.class)).add(c);
			kept = walks;
			// When the path is not on screen yet, it is drawn right the first time.
			redraw = ready();
			ready = true;
			due = now;
			return;
		}
		ready |= over;
	}

	/** Once a tick. */
	void tick()
	{
		now++;
		costs.tick();
	}

	private void ask()
	{
		// The path on screen comes first: it leaves out the same.
		if (goal == null || redraw || due < 0 || due > now || !shortestPath.there())
		{
			return;
		}
		due = now + PATIENCE;
		askedAt = now;
		shortestPath.ask(WHO + ++asked, null, new WorldPoint(goal.x, goal.y, goal.plane), Cooldown.settings(saved.keySet()));
	}

	/** Take away what lies behind the player, and ask again when they went another way. */
	private void follow(Spot here)
	{
		if (here == null || path.isEmpty() || due >= 0)
		{
			return;
		}
		int best = Integer.MAX_VALUE;
		int place = at;
		for (int i = at; i < path.size(); i++)
		{
			WorldPoint p = path.get(i);
			int d = Math.max(Math.abs(p.getX() - here.x), Math.abs(p.getY() - here.y));
			if (d < best)
			{
				best = d;
				place = i;
			}
		}
		if (best > OFF)
		{
			due = Math.max(now, askedAt + AGAIN);
			return;
		}
		if (place != at)
		{
			at = place;
			left();
		}
	}

	private void left()
	{
		squares = Math.max(0, path.size() - at);
		rides = all.stream().filter(r -> r.at > at).collect(Collectors.toList());
		passages = ways.stream().filter(p -> p.at > at).collect(Collectors.toList());
	}

	void heard()
	{
		costs.heard();
		for (ShortestPathConnection.Walk w = shortestPath.next(WHO); w != null; w = shortestPath.next(WHO))
		{
			if (goal == null || !w.id.equals(WHO + asked))
			{
				continue;
			}
			List<Ride> found = Ride.of(w.transports, w.path);
			if (!w.answered || found.stream().anyMatch(r -> saved.containsKey(r.cooldown)))
			{
				// A failure, or Shortest Path had not read our settings yet.
				due = now + PAUSE;
				continue;
			}
			due = -1;
			empty();
			path = w.path;
			all = found;
			ways = Passage.of(w.transports, w.path);
			cost = w.cost;
			since = now;
			// Next to it is near enough: people and chests stand on squares that nobody can walk on.
			noWay = w.squares.isEmpty() && (w.closest == null || goal.distance(new Spot(w.closest.getX(), w.closest.getY(), 0)) > OFF);
			left();
			String news = goal.x + "," + goal.y + "," + goal.plane + ": " + (all.isEmpty() ? "none" : all.stream().map(r -> r.what).collect(Collectors.joining(", "))) + (noWay ? ". No way to the place itself, " + w.reason : "")
				+ Arrays.stream(Cooldown.values()).map(c -> ". " + c.label + " " + (wait(c) == 0 ? "available" : "in " + wait(c) + " min")).collect(Collectors.joining());
			if (!news.equals(said))
			{
				said = news;
				log.debug("Transport to {}", news);
			}
		}
		compare();
		show();
		ask();
	}
}
