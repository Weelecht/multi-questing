package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The 28 places of the pack against what the lines up to the next bank fill them with: what the route has picked up, bought or made, and
 * what a quest hands out on the way (RoomTable), less what is used up or handed in. Something that stacks takes one place, what is worn
 * none. Where the table does not know an amount the number is a lower bound, and is said as "at least". No RuneLite in here.
 *
 * <p>The plan has its own count, and a better one: it knows what every step uses up, which the table only knows of what a quest hands
 * out. A route made after 30 December 2026 has it at each stop (RouteFile.Stop.bag): the places taken on arrival and the most at any
 * moment of the stop. A stop that lies whole in the stretch is counted with those two numbers, from what is really in the pack now; a
 * stop that the player is in the middle of, and an older route, with the walk of this class.
 */
final class Room
{
	static final int PLACES = 28;

	/** Free places now, or -1 when not known. */
	final int free;
	/** Places to have free now so that everything up to the next bank fits. */
	final int peak;
	/** The number is a lower bound. */
	final boolean least;
	/** The quest that fills most of them, or null. */
	final String quest;
	/** Places that putting away what is marked frees. */
	final int out;
	/** Places that what is still to take out of the bank fills. */
	final int in;
	/** Above 0 at a bank: so many places are missing even with everything put away that can go. */
	final int shortBy;
	/** The number of the stop before which to come back to a bank, or 0. */
	final int splitStop;
	final String splitQuest;
	/** What can stay in the bank until then. */
	final List<String> second;
	/** The number of the stop of the next bank, or 0. */
	final int bankStop;
	/** The name of the nearest bank, or null. */
	final String near;
	/** At a bank visit whose list asks for food: how many pieces the plan names, or 0. */
	final int food;
	final boolean atBank;
	/** The plan itself goes more than once on this stretch, at a stop that the bank visit in the box does not speak for: how often, or 0. */
	final int rounds;
	/** The number of the stop it does that at, or 0. */
	final int roundsStop;
	/** Whole stops of the stretch were counted with the plan's numbers. */
	final boolean planned;
	/** The bank visit in the box says itself how often to go (BankStep.rounds): then there is nothing to add about room. */
	final boolean trips;
	/** Places that food takes or is to take: it gives way, so they count as free for everything else. */
	final int flex;
	/** A pickup of the stop the player is at that is more than a pack holds: its name and how many pieces, or null. It is not in the count. */
	final String bulk;
	final int bulkUnits;
	/** The bank visit says to go more than once, and with what is really carried it fits in one go: the plan packs to fewer places than there are. */
	final boolean once;

	private Room(int free, Walk w, int out, int in, int shortBy, int splitStop, String splitQuest, List<String> second, int bankStop, String near, int food, boolean atBank, boolean trips, int flex, String bulk)
	{
		this.trips = trips;
		this.flex = flex;
		// By the walk alone: the plan's numbers of a stop that goes in turns have the turns in them, and the walk is never too low.
		this.once = trips && atBank && free >= 0 && w.bulk < 0 && free + out - in + flex >= Math.max(w.own, w.plan ? 0 : w.peak);
		this.bulk = bulk;
		this.bulkUnits = bulk == null ? 0 : w.bulkUnits;
		this.free = free;
		this.peak = w.peak;
		this.least = w.least;
		this.quest = w.quest;
		this.out = out;
		this.in = in;
		this.shortBy = shortBy;
		this.splitStop = splitStop;
		this.splitQuest = splitQuest;
		this.second = second;
		this.bankStop = bankStop;
		this.near = near;
		this.food = food;
		this.atBank = atBank;
		this.rounds = trips ? 0 : w.rounds;
		this.roundsStop = trips ? 0 : w.roundsStop;
		this.planned = w.plan;
	}

	/** One pass over the lines up to the next bank. */
	static final class Walk
	{
		int peak;
		boolean least;
		/** The first line at which more is carried than there is room for, or -1. */
		int over = -1;
		String quest;
		/** By line, counted from the first one: the places filled before the line, and the most during it. last: the places filled after the last line. */
		int[] before = {};
		int[] high = {};
		int last;
		/** By line: the places that a guide asks to have free at that line on top of what is filled before it, as the most during it; -1 where none asks. */
		int[] asks = {};
		/**
		 * By line: the places that were not counted up to and with that line because the player has already what the route picks up, buys
		 * or makes there. The plan counts them: it has the player get them at that line.
		 */
		int[] saved = {};
		/** The most by the walk alone, before the plan's numbers went over it: it knows of nothing that is used up, so it is never too low. */
		int own;
		/** The first pickup of more pieces than a pack holds, or -1: it is not in the count. */
		int bulk = -1;
		int bulkUnits;
		/** Stops were counted with the plan's numbers. */
		boolean plan;
		/** The plan goes more than once at a stop of the stretch: how often, and the number of that stop. */
		int rounds;
		int roundsStop;
	}

	/** Free places once what is marked is put away and what is listed is taken out. */
	int after()
	{
		return free < 0 ? -1 : free + out - in;
	}

	/** How many pieces of food fit beside everything else, or -1 when not known. */
	int foodFits()
	{
		return free < 0 ? -1 : Math.max(0, after() + flex - peak);
	}

	/**
	 * taking: what is still to come out of the bank, by item. capacity: the free places to count the first overflow against, or -1.
	 */
	static Walk walk(Tracker t, Stock.Index x, Stock.Held h, int from, int end, int capacity, Map<Integer, Integer> taking)
	{
		Walk w = new Walk();
		Route r = t.route;
		Map<Integer, Integer> sim = new HashMap<>(h.pack);
		taking.forEach((id, n) -> sim.merge(id, n, Bag::plus));
		Map<String, Integer> byQuest = new HashMap<>();
		java.util.Set<int[]> asked = new java.util.HashSet<>();
		int now = 0;
		int start = Math.max(0, from);
		int count = Math.max(0, Math.min(end, r.lines.size() - 1) - start + 1);
		w.before = new int[count];
		w.high = new int[count];
		w.asks = new int[count];
		w.saved = new int[count];
		int top = 0;
		int saved = 0;
		for (int i = start; i <= end && i < r.lines.size(); i++)
		{
			if (i > start)
			{
				w.high[i - start - 1] = top;
				w.saved[i - start - 1] = saved;
			}
			w.before[i - start] = now;
			w.asks[i - start] = -1;
			top = now;
			if (t.tick(i) != Tracker.Tick.OPEN)
			{
				continue;
			}
			Line l = r.lines.get(i);
			if (l.kind == Line.Kind.PICKUP)
			{
				if (l.item == null || Needs.COINS == (l.ids.length > 0 ? l.ids[0] : -1))
				{
					continue;
				}
				int[] has = l.has().length > 0 ? l.has() : l.ids;
				int there = Stock.count(sim, has) + Stock.count(h.worn, has);
				// What is owned already is not got again: with 3 of 5 in the bank it is 2 (Line.toGet).
				int owned = there + Stock.count(h.notes, has) + (h.bank == null ? 0 : Math.max(0, Stock.count(h.bank, has) - Stock.count(taking, has)));
				// Never more than this pickup itself brings: what an earlier one was to bring is not fetched here.
				int units = Math.min(l.toGet(owned, there), Math.max(1, l.quantity));
				boolean stack = l.ids.length > 0 && h.stack(l.ids);
				if (!stack && units > PLACES)
				{
					// More pieces than a pack holds: that goes in turns whatever else is carried, and is no reason to pack differently.
					if (w.bulk < 0)
					{
						w.bulk = i;
						w.bulkUnits = units;
					}
					continue;
				}
				if (x.food(l.ids))
				{
					// Food fills what is left, here as at a bank.
					continue;
				}
				// The plan counts the whole pickup: what the player has of it already is in the plan's number and not in the pack again.
				saved += stack || l.ids.length == 0 ? 0 : Math.max(0, Math.min(PLACES, Math.max(1, l.quantity)) - units);
				int places = l.ids.length == 0 ? 1 : stack ? (there > 0 || units == 0 ? 0 : 1) : units;
				w.least |= l.ids.length == 0;
				if (l.ids.length > 0 && units > 0)
				{
					sim.merge(l.ids[0], units, Bag::plus);
				}
				// Something made takes the place of what it is made from, piece by piece: the pack is never fuller than before or after.
				int freed = 0;
				if (!l.guess)
				{
					for (Line.Use u : l.uses)
					{
						if (!u.tool && u.ids.length > 0)
						{
							freed += take(sim, u.ids, u.quantity, h);
						}
					}
				}
				now += places - freed;
				byQuest.merge(l.quests.isEmpty() ? "" : l.quests.get(0), places, Integer::sum);
				w.peak = Math.max(w.peak, now);
				top = Math.max(top, now);
				if (capacity >= 0 && now > capacity && w.over < 0)
				{
					w.over = i;
				}
				continue;
			}
			if (l.kind != Line.Kind.STEP || l.step == null)
			{
				continue;
			}
			RoomTable.Quest q = x.table.quest(l.title);
			for (int[] a : q == null ? Collections.<int[]>emptyList() : q.asks)
			{
				// The guide of the quest asks for free places in so many words: at this step, or from the first step of its section that the route has.
				if (l.step.n < a[0] || l.step.n > a[1] || !asked.add(a))
				{
					continue;
				}
				w.peak = Math.max(w.peak, now + a[2]);
				top = Math.max(top, now + a[2]);
				w.asks[i - start] = Math.max(w.asks[i - start], now + a[2]);
				w.least |= a[3] != 0;
				byQuest.merge(l.title, a[2], Math::max);
				if (capacity >= 0 && now + a[2] > capacity && w.over < 0)
				{
					w.over = i;
				}
			}
			List<RoomTable.Event> events = x.table.events(l.title, l.step.n);
			for (RoomTable.Event e : events)
			{
				if (e.places <= 0)
				{
					continue;
				}
				int there = Stock.count(sim, e.ids) + Stock.count(h.worn, e.ids);
				int want = e.stack ? 1 : e.places;
				if (there >= want)
				{
					// The player has it already: the quest was begun before.
					continue;
				}
				int add = want - there;
				if (e.ids.length > 0)
				{
					sim.merge(e.ids[0], add, Bag::plus);
				}
				now += add;
				w.least |= e.least;
				byQuest.merge(l.title, add, Integer::sum);
			}
			w.peak = Math.max(w.peak, now);
			top = Math.max(top, now);
			if (capacity >= 0 && now > capacity && w.over < 0)
			{
				w.over = i;
			}
			for (RoomTable.Event e : events)
			{
				if (e.places < 0 && !e.stack && e.ids.length > 0)
				{
					now -= take(sim, e.ids, -e.places, h);
					w.least |= e.least;
				}
			}
		}
		if (count > 0)
		{
			w.high[count - 1] = top;
			w.saved[count - 1] = saved;
		}
		w.last = now;
		int most = 0;
		for (Map.Entry<String, Integer> e : byQuest.entrySet())
		{
			if (e.getValue() > most && !e.getKey().isEmpty())
			{
				most = e.getValue();
				w.quest = e.getKey();
			}
		}
		// Only one quest fills places: then the number is for that quest. Else it is for the whole way to the bank.
		long filling = byQuest.entrySet().stream().filter(e -> e.getValue() > 0).count();
		w.quest = filling == 1 ? w.quest : null;
		return w;
	}

	/** The walk, and over it the plan's own numbers for every stop that lies whole in the stretch. */
	static Walk count(Tracker t, Stock.Index x, Stock.Held h, int from, int end, int capacity, Map<Integer, Integer> taking)
	{
		Walk w = walk(t, x, h, from, end, capacity, taking);
		w.own = w.peak;
		plan(t.route, w, Math.max(0, from), end, capacity);
		return w;
	}

	/** The plan's count of a stop: { places taken on arrival, the most at the stop, how often it goes when once is not enough }, or null. */
	private static int[] numbers(Route r, int stop)
	{
		int[] n = stop < 0 || stop >= r.file.stops.size() ? null : r.file.stops.get(stop).bag;
		return n == null || n.length < 2 || n[0] < 1 || n[1] < 1 ? null : n;
	}

	private static boolean work(Line l)
	{
		return l.kind != Line.Kind.TRAVEL && l.kind != Line.Kind.BANK;
	}

	/** Everything that happens at the stop lies in the stretch: outside it there is only its journey and its bank visits. */
	private static boolean whole(Route r, int stop, int from, int last)
	{
		for (int i = r.firstLine(stop); i < r.endLine(stop); i++)
		{
			if ((i < from || i > last) && work(r.lines.get(i)))
			{
				return false;
			}
		}
		return true;
	}

	/** The first line of the stop in the stretch at which something happens, or -1. */
	private static int begins(Route r, int stop, int from, int last)
	{
		for (int i = Math.max(from, r.firstLine(stop)); i <= last && i < r.endLine(stop); i++)
		{
			if (work(r.lines.get(i)))
			{
				return i;
			}
		}
		return -1;
	}

	/**
	 * Goes over the stretch stop by stop. A stop that lies whole in it and has the plan's numbers rises by (most - arrive) above the
	 * places filled when it begins, and ends where the plan arrives at the next stop; any other stop goes by the walk. The plan's
	 * numbers are differences here: what is really in the pack is where the count starts, so things the plan does not know of stay in it.
	 * At a bank visit in the middle of a stop the count starts from the visit's own number (places), where the plan gives one.
	 */
	static void plan(Route r, Walk w, int from, int end, int capacity)
	{
		int last = Math.min(end, r.lines.size() - 1);
		if (from > last || w.before.length < last - from + 1)
		{
			return;
		}
		int s = r.lines.get(from).stop;
		int e = r.lines.get(last).stop;
		boolean any = false;
		for (int j = s; j <= e && !any; j++)
		{
			any = numbers(r, j) != null && begins(r, j, from, last) >= 0 && whole(r, j, from, last);
		}
		if (!any)
		{
			return;
		}
		int level = 0;
		int peak = 0;
		int over = -1;
		for (int j = s; j <= e; j++)
		{
			int a = Math.max(from, r.firstLine(j));
			int b = Math.min(last, r.endLine(j) - 1);
			if (a > b)
			{
				continue;
			}
			int first = begins(r, j, from, last);
			// A bank visit in the middle of a stop: the stop's numbers are from before it and from both sides of it. They count from the
			// visit on only when the plan says how full the pack is when it leaves that bank.
			Line at = r.lines.get(from);
			boolean bank = j == s && at.kind == Line.Kind.BANK && at.bank != null && !at.bank.box;
			int left = bank ? at.bank.places : 0;
			boolean mid = bank && !BankVisit.WAY.equals(at.bank.when) && !BankVisit.AFTER.equals(at.bank.when);
			int[] n = first >= 0 && whole(r, j, from, last) && !(mid && left <= 0) ? numbers(r, j) : null;
			int[] next = j + 1 <= e && begins(r, j + 1, from, last) >= 0 ? numbers(r, j + 1) : null;
			int was = a > from ? w.saved[a - from - 1] : 0;
			int base = w.before[a - from];
			int after = b + 1 <= last ? w.before[b + 1 - from] : w.last;
			if (n == null)
			{
				for (int k = a; k <= b; k++)
				{
					int top = level + w.high[k - from] - base;
					peak = Math.max(peak, top);
					if (capacity >= 0 && top > capacity && over < 0)
					{
						over = k;
					}
				}
				// From a visit in the middle of the stop on: the walk says how high it goes here, the plan where it ends.
				level += left > 0 && next != null ? next[0] - left - (w.saved[b - from] - was) : after - base;
				continue;
			}
			// What the plan picks up or is handed at this stop and the player has already is in the plan's rise and not in the pack again:
			// the walk knows how much lower its own highest point is for that, and so much comes off.
			int in = left > 0 ? left : n[0];
			int own = 0;
			int full = 0;
			int ask = Integer.MIN_VALUE;
			for (int k = a; k <= b; k++)
			{
				own = Math.max(own, w.high[k - from] - base);
				full = Math.max(full, w.high[k - from] - base + w.saved[k - from] - was);
				// The free places that a guide asks for are not in the plan's numbers: they are added where the walk has them.
				ask = w.asks[k - from] < 0 ? ask : Math.max(ask, w.asks[k - from] - base);
			}
			int top = level + Math.max(Math.max(0, n[1] - in - (full - own)), ask);
			peak = Math.max(peak, top);
			if (capacity >= 0 && top > capacity && over < 0)
			{
				over = first;
			}
			if (n.length > 2 && n[2] > 1 && w.rounds == 0)
			{
				w.rounds = n[2];
				w.roundsStop = r.file.stops.get(j).n;
			}
			// Where the plan arrives at the next stop is where this one ends, as long as no bank lies between: the stretch ends before one.
			// Without that, the walk's own count of what is left, but never more than the plan has at this stop at its fullest.
			level += next != null ? next[0] - in - (w.saved[b - from] - was) : Math.min(after - base, Math.max(0, n[1] - in));
		}
		w.peak = Math.max(0, peak);
		w.over = over;
		w.plan = true;
	}

	/** Takes up to n of these out of what is carried in thought. @return the places that frees: none for something that stacks */
	private static int take(Map<Integer, Integer> sim, int[] ids, int n, Stock.Held h)
	{
		int left = n;
		int freed = 0;
		for (int id : ids)
		{
			int have = sim.getOrDefault(id, 0);
			int go = Math.min(have, left);
			if (go > 0)
			{
				sim.put(id, have - go);
				left -= go;
				freed += h.stacks.test(id) ? 0 : go;
			}
		}
		return freed;
	}

	/**
	 * out, in: the places that the marks free and that what is taken out fills. tools: what stays with the player by rule and could go
	 * when places are missing, the first to go first. soon: what is needed before the next bank.
	 */
	static Room of(Tracker t, Stock.Index x, Stock.Held h, int from, int end, int out, int in, Map<Integer, Integer> taking, List<Stock.Row> tools, List<Stock.Row> soon, boolean atBank, int bankStop, String near, int food, int flex)
	{
		Route r = t.route;
		Walk w = count(t, x, h, from, end, -1, atBank ? taking : Collections.emptyMap());
		Line here = from >= 0 && from < r.lines.size() ? r.lines.get(from) : null;
		boolean trips = atBank && here != null && here.kind == Line.Kind.BANK && here.bank != null && here.bank.trips > 1;
		int shortBy = 0;
		int splitStop = 0;
		String splitQuest = null;
		List<String> second = new ArrayList<>();
		if (h.free >= 0 && atBank && !trips)
		{
			// Food is left out: where the rest fits, the line about food says how much of it still does.
			int after = h.free + out - in + flex;
			for (Stock.Row row : tools)
			{
				if (w.peak <= after)
				{
					break;
				}
				row.put = row.pack;
				row.forRoom = true;
				row.frees = Stock.frees(row);
				out += row.frees;
				after += row.frees;
			}
			if (w.peak > after)
			{
				shortBy = w.peak - after;
				Walk again = count(t, x, h, from, end, Math.max(0, after), taking);
				if (again.over > from)
				{
					int split = again.over;
					for (int i = again.over; i > from; i--)
					{
						if (r.lines.get(i).kind == Line.Kind.TRAVEL)
						{
							split = i;
							break;
						}
					}
					// Only when that is another stop than this one: else there is nothing to come back from.
					if (r.lines.get(split).stop != r.lines.get(Math.min(from, r.lines.size() - 1)).stop)
					{
						splitStop = r.file.stops.get(r.lines.get(split).stop).n;
						Line over = r.lines.get(again.over);
						splitQuest = over.kind == Line.Kind.PICKUP && over.item != null ? over.item : over.title;
						for (Stock.Row row : soon)
						{
							if (row.at >= split && second.size() < Needs.NAMED)
							{
								second.add(row.name);
							}
						}
					}
				}
			}
		}
		// More than a pack of one thing at the stop the player is at: said there, where it is picked up.
		String bulk = w.bulk >= 0 && here != null && r.lines.get(w.bulk).stop == here.stop ? r.lines.get(w.bulk).item : null;
		return new Room(h.free, w, out, in, shortBy, splitStop, splitQuest, second, bankStop, near, food, atBank, trips, flex, bulk);
	}

	private static String places(int n)
	{
		return n == 1 ? "1 place" : n + " places";
	}

	/** "Keep at least 9 places free for Song of the Elves", or null when nothing is known to fill a place. */
	String keep()
	{
		if (peak <= 0 || trips)
		{
			return null;
		}
		return "Keep " + (least ? "at least " : "") + places(peak) + " free" + (quest != null ? " for " + quest : bankStop > 0 ? " up to the bank of stop " + bankStop : " for the coming steps");
	}

	/** At a bank, when it cannot fit: how much is missing and where to come back to a bank. Null when it fits. */
	String split()
	{
		if (shortBy <= 0)
		{
			// The plan goes more than once further on, and no bank visit says so.
			return atBank && rounds > 1 ? "Does not fit in one go at stop " + roundsStop + ": the plan goes " + rounds + " times there." : null;
		}
		String s = "Does not fit in one go: " + places(shortBy) + " short" + (quest != null ? " for " + quest : "") + ".";
		if (splitStop > 0)
		{
			s += " Come back to a bank before stop " + splitStop + (splitQuest == null || splitQuest.equals(quest) ? "" : " (" + splitQuest + ")") + "."
				+ (second.isEmpty() ? "" : " Can stay in the bank until then: " + String.join(", ", second) + ".");
		}
		return s;
	}

	/** At a bank visit where the plan goes more than once: that it fits in one go with what is carried now. Null otherwise. */
	String onceWords()
	{
		return once ? "With what you carry now it fits in one go." : null;
	}

	/** Away from a bank: nothing while there is room; else how much room is left against what is still to come. */
	String tight()
	{
		if (!atBank && bulk != null)
		{
			return bulkUnits + " " + bulk + " are more than the inventory holds: take what fits and bring it to the bank in turns."
				+ (bankStop > 0 ? " Next bank: stop " + bankStop + "." : near != null ? " Nearest bank: " + near + "." : "");
		}
		if (atBank || free < 0 || peak <= free + flex)
		{
			return null;
		}
		return "Room for " + (free + flex) + " more" + (flex > 0 ? " without the food" : "") + ", " + (least ? "at least " : "") + peak + " still to pick up" + (quest != null ? " in " + quest : "") + "."
			+ (bankStop > 0 ? " Next bank: stop " + bankStop + "." : near != null ? " Nearest bank: " + near + "." : "");
	}

	/** At a bank visit that lists food: null while it fits; else how many pieces leave the places free that the steps fill. */
	String foodWords()
	{
		int fits = foodFits();
		if (!atBank || food <= 0 || fits < 0 || peak <= 0 || fits >= food)
		{
			return null;
		}
		return "Food: " + fits + " at most, not " + food + ", to keep " + (least ? "at least " : "") + places(peak) + " free.";
	}

	/** Everything it has to say, for comparing two moments. */
	String words()
	{
		return free + "/" + peak + "/" + least + "/" + quest + "/" + out + "/" + in + "/" + shortBy + "/" + splitStop + "/" + second + "/" + bankStop + "/" + near + "/" + food + "/" + atBank + "/" + rounds + "/" + roundsStop
			+ "/" + trips + "/" + once + "/" + flex + "/" + bulk + "/" + bulkUnits;
	}
}
