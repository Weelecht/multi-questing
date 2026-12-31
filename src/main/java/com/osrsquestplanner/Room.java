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

	private Room(int free, Walk w, int out, int in, int shortBy, int splitStop, String splitQuest, List<String> second, int bankStop, String near, int food, boolean atBank)
	{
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
	}

	/** One pass over the lines up to the next bank. */
	static final class Walk
	{
		int peak;
		boolean least;
		/** The first line at which more is carried than there is room for, or -1. */
		int over = -1;
		String quest;
	}

	/** Free places once what is marked is put away and what is listed is taken out. */
	int after()
	{
		return free < 0 ? -1 : free + out - in;
	}

	/** How many pieces of food fit beside everything else, or -1 when not known. */
	int foodFits()
	{
		return free < 0 ? -1 : Math.max(0, after() - peak);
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
		for (int i = Math.max(0, from); i <= end && i < r.lines.size(); i++)
		{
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
				int there = Stock.count(sim, l.ids) + Stock.count(h.worn, l.ids);
				int units = Math.max(0, l.toCarry() - there);
				boolean stack = l.ids.length > 0 && h.stack(l.ids);
				int places = l.ids.length == 0 ? 1 : stack ? (there > 0 || units == 0 ? 0 : 1) : units;
				w.least |= l.ids.length == 0;
				if (l.ids.length > 0 && units > 0)
				{
					sim.merge(l.ids[0], units, Bag::plus);
				}
				now += places;
				byQuest.merge(l.quests.isEmpty() ? "" : l.quests.get(0), places, Integer::sum);
				w.peak = Math.max(w.peak, now);
				if (capacity >= 0 && now > capacity && w.over < 0)
				{
					w.over = i;
				}
				if (!l.guess)
				{
					for (Line.Use u : l.uses)
					{
						if (!u.tool && u.ids.length > 0)
						{
							now -= take(sim, u.ids, u.quantity, h);
						}
					}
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
	static Room of(Tracker t, Stock.Index x, Stock.Held h, int from, int end, int out, int in, Map<Integer, Integer> taking, List<Stock.Row> tools, List<Stock.Row> soon, boolean atBank, int bankStop, String near, int food)
	{
		Route r = t.route;
		Walk w = walk(t, x, h, from, end, -1, atBank ? taking : Collections.emptyMap());
		int shortBy = 0;
		int splitStop = 0;
		String splitQuest = null;
		List<String> second = new ArrayList<>();
		if (h.free >= 0 && atBank && w.peak > 0)
		{
			int after = h.free + out - in;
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
				Walk again = walk(t, x, h, from, end, Math.max(0, after), taking);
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
		return new Room(h.free, w, out, in, shortBy, splitStop, splitQuest, second, bankStop, near, food, atBank);
	}

	private static String places(int n)
	{
		return n == 1 ? "1 place" : n + " places";
	}

	/** "Keep at least 9 places free for Song of the Elves", or null when nothing is known to fill a place. */
	String keep()
	{
		if (peak <= 0)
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
			return null;
		}
		String s = "Does not fit in one go: " + places(shortBy) + " short" + (quest != null ? " for " + quest : "") + ".";
		if (splitStop > 0)
		{
			s += " Come back to a bank before stop " + splitStop + (splitQuest == null || splitQuest.equals(quest) ? "" : " (" + splitQuest + ")") + "."
				+ (second.isEmpty() ? "" : " Can stay in the bank until then: " + String.join(", ", second) + ".");
		}
		return s;
	}

	/** Away from a bank: nothing while there is room; else how much room is left against what is still to come. */
	String tight()
	{
		if (atBank || free < 0 || peak <= free)
		{
			return null;
		}
		return "Room for " + free + " more, " + (least ? "at least " : "") + peak + " still to pick up" + (quest != null ? " in " + quest : "") + "."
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
		return free + "/" + peak + "/" + least + "/" + quest + "/" + out + "/" + in + "/" + shortBy + "/" + splitStop + "/" + second + "/" + bankStop + "/" + near + "/" + food + "/" + atBank;
	}
}
