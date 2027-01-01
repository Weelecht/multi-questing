package com.osrsquestplanner;

import java.util.*;
import java.util.stream.Collectors;

/**
 * One visit to a bank as the planner put it into the route: where, when during the stop, what to take out and what to put away.
 * Read from the route text (stops, "banks"). A route from before 30 December 2026 has none. What the player really still has to take is worked
 * out from the game by Needs: this is only what the plan expects.
 */
final class BankVisit
{
	/** When during the stop: on the way in, after a pickup, before the steps, before or inside a visit, or before leaving. */
	static final String WAY = "way";
	static final String PICKUPS = "pickups";
	static final String STEPS = "steps";
	static final String BETWEEN = "between";
	static final String AFTER = "after";
	private static final int MOST_ITEMS = 60;

	/** One thing to take out or to put away. */
	static final class Item
	{
		String item;
		int quantity;
		/** The number of the stop that uses it first, as the route shows it, or 0 when the plan does not say. */
		int stop;
		/** The quest it is for there, or null. */
		String quest = "";
		/** What it is made into there, or null. */
		String make = "";
		/** It is for a teleport on the way to that stop. Whether a teleport is ready is said by TeleportItems, which knows runes and charges. */
		boolean teleport;
		/** The last stop before the next bank visit that is known to use it, or 0: then only the first one, or the whole stretch (whole). */
		int until;
		/** There may be more uses than the plan names: needed up to the next bank visit. */
		boolean whole;
		boolean worn;
		boolean food;
		/** To take out as bank notes. */
		boolean noted;
		/** The planner did not know where this comes from. */
		boolean unsure;
		/** No item of the game has this name, such as "Food": nobody can check it. */
		boolean loose;
		/** For something to put away: how many of it the plan keeps in the inventory. */
		int keep;
		/** The item's numbers in the game, from the names inside the plugin. Empty when the plugin does not know the name. */
		transient int[] ids = {};

		/** "for Ratcatchers, stop 9": what it is for, in a few words, or an empty text. */
		String why()
		{
			String what = teleport ? "teleport" : !make.isEmpty() ? "to make " + make : food ? "food" + (quest.isEmpty() ? "" : " for " + quest) : !quest.isEmpty() ? "for " + quest : "";
			String where = stop > 0 ? "stop " + stop : "";
			return what.isEmpty() ? where : where.isEmpty() ? what : what + ", " + where;
		}
	}

	/** What does not fit in one go: how many of it in all, and how many each time. */
	static final class Round
	{
		String item;
		int quantity;
		int each;
	}

	String name;
	int[] at;
	/** A deposit box: it only takes things in. */
	boolean box;
	String when;
	/** For "pickups": the item of the pickup that comes right before the visit. */
	String after;
	/** For "between": the visit of the stop, counted from 0, that the bank comes before or in. */
	Integer visit;
	/** For "between": the step of that visit that the bank comes before, or null for its first one. */
	Integer step;
	/** A teleport that goes to the bank, or null for a walk. */
	String by;
	/** How to get back to the route afterwards, or null. */
	String back;
	String note;
	/** How many times to go when it does not all fit, or 0. */
	int trips;
	/** The places of the inventory that the plan has filled when it leaves this bank, counted as the stop's numbers are (RouteFile.Stop.bag), or 0 when the plan does not say. */
	int places;
	List<Round> rounds;
	List<Item> take;
	List<Item> put;
	/** Tools that the plan leaves with the player over this visit although nothing before the next bank uses them. A route from before 31 December 2026 has none. */
	List<Item> keep;

	Spot spot()
	{
		return RouteFile.spot(at, true);
	}

	/** As RouteFile does for the rest of a route: nothing is null, texts are clean, lists are not endless. */
	static List<BankVisit> clean(List<BankVisit> list)
	{
		List<BankVisit> out = RouteFile.all(list);
		out.removeIf(b -> b.name == null || b.name.trim().isEmpty());
		for (BankVisit b : out)
		{
			b.name = RouteFile.clean(b.name);
			b.when = b.when == null ? WAY : RouteFile.clean(b.when);
			b.after = RouteFile.maybe(b.after);
			b.by = RouteFile.filled(b.by);
			b.back = RouteFile.filled(b.back);
			b.note = RouteFile.filled(b.note);
			b.trips = Math.max(0, b.trips);
			b.places = b.box || b.places < 0 || b.places > 10_000 ? 0 : b.places;
			b.take = items(b.box ? null : b.take);
			b.put = items(b.put);
			b.keep = items(b.box ? null : b.keep);
			b.rounds = RouteFile.all(b.rounds);
			b.rounds.removeIf(r -> r.item == null || r.item.trim().isEmpty());
			for (Round r : b.rounds)
			{
				r.item = RouteFile.clean(r.item);
				r.quantity = Math.max(1, r.quantity);
				r.each = Math.max(0, r.each);
			}
			b.rounds = most(b.rounds);
		}
		return out;
	}

	static List<Item> items(List<Item> list)
	{
		List<Item> out = RouteFile.all(list);
		out.removeIf(i -> i.item == null || i.item.trim().isEmpty());
		for (Item i : out)
		{
			i.item = RouteFile.clean(i.item);
			i.quantity = Math.max(1, i.quantity);
			i.stop = Math.max(0, i.stop);
			i.until = Math.max(0, i.until);
			i.keep = Math.max(0, i.keep);
			i.quest = RouteFile.clean(i.quest);
			i.make = RouteFile.clean(i.make);
		}
		return most(out);
	}

	private static <T> List<T> most(List<T> list)
	{
		return list.stream().limit(MOST_ITEMS).collect(Collectors.toList());
	}
}
