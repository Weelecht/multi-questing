package com.osrsquestplanner;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** The short route from our planner: format osrs-quest-planner-route, version 2. Unknown fields are ignored. runelite/README.md describes it. */
class RouteFile
{
	static final String FORMAT = "osrs-quest-planner-route";
	static final int VERSION = 2;
	/** The whole route is about 80 thousand characters. */
	static final int LONGEST = 2_000_000;
	private static final int MOST_STOPS = 5_000;
	private static final int MOST_STEPS = 50_000;
	private static final int LONGEST_TEXT = 600;

	String format;
	int version;
	String name;
	/** The stamp of the quest steps this route was made with. */
	String guide;
	/** Where the route starts, or null in an older route. */
	Start start;
	List<Stop> stops;

	static class Start
	{
		String place;
		int[] at;

		Spot spot()
		{
			return RouteFile.spot(at, true);
		}
	}

	static class Stop
	{
		int n;
		String place;
		String area;
		int[] at;
		/** The teleport or other transport to take, or null for walking. */
		String travel;
		boolean boat;
		/** The planner banks at this stop. */
		boolean bank;
		/** Its visits to a bank at this stop, each with what to take out and what to put away. Empty in a route from before 30 December 2026. */
		List<BankVisit> banks;
		/** Coins that go at this stop besides what its shops ask: fares, fees, what a quest takes. Empty in an older route. */
		List<Pay> pay;
		List<Pickup> pickups;
		List<Visit> visits;
		/** From the stop where the dramen or lunar staff has to be with you up to the stop that needs it; null otherwise, and in an older route. See Staff. */
		StaffUse staff;
		/** A teleport of your own that comes before the ride in travel: by cloak to the monastery, then the fairy ring near it. Null otherwise, and in an older route. */
		Board board;
		/**
		 * The plan's own count of the inventory at this stop: the places taken when the stop begins, the most at any moment of it, and as a
		 * third number how often the plan goes when it does not fit in one go. A stack is one place, something worn none. Null in a route from
		 * before 31 December 2026 and where the planner had nothing to count. See Room.
		 */
		int[] bag;

		Spot spot()
		{
			return RouteFile.spot(at, false);
		}
	}

	static class StaffUse
	{
		/** The number of the stop that needs the staff. */
		int at;
		/** "ring": a fairy ring on the way to that stop. "zanaris": the door to Zanaris there. */
		String why;
		/** The letters of the fairy ring, or null. */
		String code;
	}

	static class Board
	{
		/** The teleport to take first, by the name the planner has for it. */
		String teleport;
		/** The network that travel names, and the stop of it where you get on. */
		String net;
		String stop;
		/** Where that stop is. */
		int[] at;
		/** How far it is on foot from where the teleport arrives. */
		int tiles;
	}

	static class Pay
	{
		/** What it is for, in a few words: the way of travel, the quest, the thing made. */
		String what;
		int coins;
		/** "fare" and "errand" are paid on the way to the stop, "quest" in the steps of that quest, anything else somewhere at the stop. */
		String kind;
		/** For "quest": the quest, when what names something else. */
		String quest;
		/** The item that these coins buy inside a quest, or null: with the item there is nothing to pay. */
		String item;
		transient int[] ids = {};
	}

	static class Pickup
	{
		String item;
		int quantity;
		/** How many to own right after this, in the bank or with you, for everything still to come. 0 in an older route. */
		int stock;
		/** For an ingredient: what it becomes, and how many of that make this pickup needless. */
		List<Part> parts;
		String how;
		String from;
		int[] at;
		boolean about;
		List<String> needs;
		/** The quests it is for. Empty in an older route. */
		List<String> quests;
		/** For a shop: what one costs there at its usual stock, or 0 when the route does not say. */
		int price;
		/** What that shop takes when it is not coins, as the name of the item. */
		String coin;
		/** For something made: what it is made from, as many as this pickup takes in all. Empty when the route does not say. */
		List<Use> uses;
		/** For something made or gathered: the tools, by name. */
		List<String> tools;
		/** The tools must be worn, such as gloves for nettles. */
		boolean worn;
		/** One line on how it is got, such as that a patch where something grows gives no weeds. Null when the route has none. */
		String hint;
	}

	static class Use
	{
		String item;
		int quantity;
	}

	static class Part
	{
		String item;
		int stock;
	}

	static class Visit
	{
		String quest;
		/** Null for a quest. Other kinds, such as "diary" or "prep" (coins to earn or a trip to a shop first), have no steps in the plugin and bring their own text in extra. */
		String kind;
		/** Step numbers as "4-7,9". */
		private String steps;
		List<Extra> extra;
		List<Goal> train;
		List<Goal> check;
		/** For a diary task: its id, such as "KE1". Null in an older route and for everything else. */
		String task;
		/** For collecting a diary's reward: the name of the tier, such as "Karamja Easy". */
		String reward;
		/** For a trip that the planner put in to get things on the way: the names of those things. Null in an older route and for everything else. */
		List<String> trip;
		transient int[] numbers;
	}

	static class Extra
	{
		String text;
		int[] at;
		/** As for a visit, for this line alone. */
		String task;
		String reward;
	}

	static class Goal
	{
		String skill;
		int level;
	}

	static Spot spot(int[] at, boolean exact)
	{
		return at == null || at.length < 2 ? null : new Spot(at[0], at[1], at.length > 2 ? at[2] : 0, exact, null, null);
	}

	/** @throws IllegalArgumentException with a sentence for the player when this is not a route this plugin can read */
	static RouteFile parse(Gson gson, String text)
	{
		String t = text == null ? "" : text.trim();
		if (t.isEmpty())
		{
			throw new IllegalArgumentException("The clipboard is empty. Copy the route first, then press the button again.");
		}
		if (t.length() > LONGEST)
		{
			throw new IllegalArgumentException("The text on the clipboard is far too long for a route.");
		}
		RouteFile r = null;
		try
		{
			r = gson.fromJson(t, RouteFile.class);
		}
		catch (JsonParseException | IllegalArgumentException | IllegalStateException e)
		{
			// Gson throws the last two for some damaged lists.
			if (t.startsWith("{") && t.contains(FORMAT))
			{
				throw new IllegalArgumentException("The route is incomplete or damaged. Copy the whole text again.");
			}
		}
		if (r == null || !FORMAT.equals(r.format))
		{
			throw new IllegalArgumentException("The clipboard does not hold a route of the quest planner. Copy the route first, then press the button again.");
		}
		if (r.version == 1)
		{
			throw new IllegalArgumentException("This is route.json, meant for other tools. Copy the text of route-for-plugin.txt instead.");
		}
		if (r.version != VERSION)
		{
			throw new IllegalArgumentException("This route needs a newer version of the plugin. Build the plugin again.");
		}
		r.check();
		return r;
	}

	private void check()
	{
		name = clean(name);
		if (start != null)
		{
			start.place = clean(start.place);
			start = start.spot() == null ? null : start;
		}
		stops = all(stops);
		if (stops.isEmpty())
		{
			throw new IllegalArgumentException("This route has no stops.");
		}
		if (stops.size() > MOST_STOPS)
		{
			throw new IllegalArgumentException("This route has too many stops.");
		}
		int left = MOST_STEPS;
		for (Stop s : stops)
		{
			s.place = clean(s.place);
			s.area = clean(s.area);
			s.travel = s.travel == null ? null : clean(s.travel);
			if (s.staff != null)
			{
				s.staff.why = clean(s.staff.why);
				s.staff.code = clean(s.staff.code);
			}
			if (s.board != null)
			{
				s.board.teleport = clean(s.board.teleport);
				s.board.net = clean(s.board.net);
				s.board.stop = clean(s.board.stop);
				if (s.board.teleport.isEmpty())
				{
					s.board = null;
				}
			}
			s.pay = all(s.pay);
			s.pay.removeIf(p -> p.coins <= 0);
			for (Pay p : s.pay)
			{
				p.what = clean(p.what);
				p.kind = clean(p.kind);
				p.quest = p.quest == null ? null : clean(p.quest);
				p.item = p.item == null ? null : clean(p.item);
			}
			s.pickups = all(s.pickups);
			s.banks = BankVisit.clean(s.banks);
			if (s.bag != null && (s.bag.length < 2 || s.bag.length > 3 || java.util.Arrays.stream(s.bag).anyMatch(n -> n < 0 || n > 10_000)))
			{
				s.bag = null;
			}
			// A bank visit is a bank at this stop, also in a route text that forgot the mark: BankStretch and the others go by it. Not a deposit box.
			s.bank |= s.banks.stream().anyMatch(b -> !b.box);
			// Every pickup, bank visit, training and line of text becomes a line of its own, like a numbered step.
			left = within(left - s.pickups.size() - s.banks.size());
			for (Pickup p : s.pickups)
			{
				p.item = clean(p.item);
				p.how = clean(p.how);
				p.from = clean(p.from);
				p.quantity = Math.max(1, p.quantity);
				p.stock = p.stock <= 0 ? 0 : Math.max(p.quantity, p.stock);
				p.parts = all(p.parts);
				p.parts.removeIf(x -> x.item == null || x.stock <= 0);
				p.needs = all(p.needs);
				p.needs.replaceAll(RouteFile::clean);
				p.quests = all(p.quests);
				p.quests.replaceAll(RouteFile::clean);
				p.uses = all(p.uses);
				p.uses.removeIf(u -> u.item == null || u.item.isEmpty());
				p.uses.forEach(u ->
				{
					u.item = clean(u.item);
					u.quantity = Math.max(1, u.quantity);
				});
				p.tools = all(p.tools);
				p.tools.replaceAll(RouteFile::clean);
				p.hint = p.hint == null || p.hint.trim().isEmpty() ? null : clean(p.hint);
				p.price = Math.max(0, p.price);
				p.coin = p.coin == null ? null : clean(p.coin);
			}
			s.visits = all(s.visits);
			for (Visit v : s.visits)
			{
				v.quest = clean(v.quest);
				v.extra = all(v.extra);
				v.extra.forEach(e -> e.text = clean(e.text));
				v.extra.forEach(e -> e.task = e.task == null ? null : clean(e.task));
				v.extra.forEach(e -> e.reward = e.reward == null ? null : clean(e.reward));
				v.task = v.task == null ? null : clean(v.task);
				v.reward = v.reward == null ? null : clean(v.reward);
				if (v.trip != null)
				{
					v.trip = all(v.trip).stream().map(RouteFile::clean).collect(java.util.stream.Collectors.toList());
				}
				v.train = all(v.train);
				v.train.forEach(g -> g.skill = clean(g.skill));
				v.check = all(v.check);
				v.check.forEach(g -> g.skill = clean(g.skill));
				left = within(left - v.extra.size() - v.train.size());
				v.numbers = numbers(v.steps, left);
				left -= v.numbers.length;
			}
		}
	}

	private static int within(int left)
	{
		if (left < 0)
		{
			throw new IllegalArgumentException("This route has too many steps.");
		}
		return left;
	}

	private static final int HIGHEST_STEP = 100000;

	/** "4-6,9" as 4, 5, 6, 9. */
	static int[] numbers(String ranges, int most)
	{
		List<Integer> out = new ArrayList<>();
		for (String part : ranges == null || ranges.isEmpty() ? new String[0] : ranges.split(","))
		{
			int dash = part.indexOf('-');
			int from;
			int to;
			try
			{
				from = Integer.parseInt((dash < 0 ? part : part.substring(0, dash)).trim());
				to = dash < 0 ? from : Integer.parseInt(part.substring(dash + 1).trim());
			}
			catch (NumberFormatException e)
			{
				throw new IllegalArgumentException("The route is damaged: \"" + clean(part) + "\" is not a step number. Copy it again.");
			}
			// No quest has that many steps, and a loop up to the largest number there is would never end.
			if (from < 0 || to > HIGHEST_STEP || to < from || (long) to - from + 1 > most - out.size())
			{
				throw new IllegalArgumentException("The route is damaged: \"" + clean(part) + "\" is not a range of steps. Copy it again.");
			}
			for (int i = from; i <= to; i++)
			{
				out.add(i);
			}
		}
		return out.stream().mapToInt(Integer::intValue).toArray();
	}

	/** Text from outside: no markup, no line breaks, and not endless. */
	static String clean(String s)
	{
		if (s == null)
		{
			return "";
		}
		String t = s.replaceAll("[<>\\p{Cntrl}]", " ").replaceAll(" {2,}", " ").trim();
		return t.length() > LONGEST_TEXT ? t.substring(0, LONGEST_TEXT) + "..." : t;
	}

	private static <T> List<T> all(List<T> list)
	{
		if (list == null)
		{
			return new ArrayList<>(Collections.emptyList());
		}
		List<T> out = new ArrayList<>(list);
		out.removeIf(Objects::isNull);
		return out;
	}
}
