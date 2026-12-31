package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The coins to have with you for the lines up to the next stop with a bank: what the shops ask for the things that are still missing, the fares,
 * the fees, and what a quest takes. What comes in on the way is never counted: nobody is told to rely on coins they do not have yet.
 * Other things a shop takes, such as Tokkul, are counted by their own name. No RuneLite in here, so it can be tested without the game.
 */
final class Coins
{
	static final String COINS = "Coins";
	/** Always looked this many lines ahead, also when the next bank is nearer: "a few steps in front of us". */
	static final int FEW = 6;
	/** In thousandths of the first price: how much dearer each next one is in a shop whose own figure the plugin does not have. A general store's. */
	static final int RISE = 30;
	/** Never counted dearer than this, in hundredths on top: nobody buys on at a shop that is nearly empty. */
	private static final int MOST_RISE = 50;
	/** Things named in the sentence; the rest is "and more". */
	private static final int NAMED = 3;
	private static final String SHOP = "shop";

	static final Coins NOTHING = new Coins(Collections.emptyMap(), Collections.emptyList());

	/** One thing that takes coins. */
	static final class Part
	{
		final String what;
		final long coins;

		Part(String what, long coins)
		{
			this.what = what;
			this.coins = coins;
		}
	}

	/** Everything that is paid in one kind of money. */
	static final class Sum
	{
		/** "Coins", or the name of another item that a shop takes. */
		final String coin;
		final List<Part> parts = new ArrayList<>();
		long need;

		Sum(String coin)
		{
			this.coin = coin;
		}

		/** The need rounded up to a round figure, as it is said and marked. */
		long about()
		{
			return up(need);
		}

		/** "5 Bucket, Ship to Karamja": the dearest first. */
		String what()
		{
			List<Part> sorted = new ArrayList<>(parts);
			sorted.sort((a, b) -> Long.compare(b.coins, a.coins));
			List<String> names = new ArrayList<>();
			for (Part p : sorted)
			{
				if (names.size() < NAMED && !names.contains(p.what))
				{
					names.add(p.what);
				}
			}
			return String.join(", ", names) + (parts.size() > names.size() ? " and more" : "");
		}
	}

	/** The line for the box. quiet: nothing to do, only to know. */
	static final class Say
	{
		final String text;
		final boolean quiet;

		Say(String text, boolean quiet)
		{
			this.text = text;
			this.quiet = quiet;
		}
	}

	/** By the kind of money, coins first when there are any. */
	final Map<String, Sum> sums;
	/** Things to buy whose price the route does not say. */
	final List<String> unpriced;

	private Coins(Map<String, Sum> sums, List<String> unpriced)
	{
		this.sums = Collections.unmodifiableMap(sums);
		this.unpriced = Collections.unmodifiableList(unpriced);
	}

	/** The exact count for one kind of money, 0 when nothing is paid in it. */
	long need(String coin)
	{
		Sum s = sums.get(coin);
		return s == null ? 0 : s.need;
	}

	/**
	 * stretch: from the line in the box to the next stop with a bank. A purchase counts while its line is open, with what is still missing of
	 * it: what the player owns, the bank included, is not bought again. Also what Quest Helper buys inside a quest: the coins are needed all
	 * the same. A fare counts until its journey is behind the player, what a quest takes until the steps of that quest at the stop are done.
	 */
	static Coins of(Tracker t, Bag bag, BankStretch stretch)
	{
		if (t == null || bag == null || stretch == null || stretch.end < stretch.from || stretch.from >= t.route.lines.size())
		{
			return NOTHING;
		}
		Route r = t.route;
		int from = stretch.from;
		int end = Math.min(r.lines.size() - 1, Math.max(stretch.end, from + FEW));
		Map<String, Sum> sums = new LinkedHashMap<>();
		List<String> unpriced = new ArrayList<>();
		Map<String, Integer> spare = new HashMap<>();
		// Nothing is bought for what is made already: see Made.
		Made made = Made.of(r, Needs.have(bag));
		for (int s = r.lines.get(from).stop; s < r.stops() && r.firstLine(s) <= end; s++)
		{
			RouteFile.Stop stop = r.file.stops.get(s);
			int first = r.firstLine(s);
			int last = Math.min(end, r.endLine(s) - 1);
			boolean open = false;
			int k = 0;
			for (int i = first; i <= last; i++)
			{
				Line l = r.lines.get(i);
				boolean todo = i >= from && t.tick(i) == Tracker.Tick.OPEN;
				open |= todo;
				if (l.kind != Line.Kind.PICKUP)
				{
					continue;
				}
				// Route makes one line for each pickup of a stop, in their order.
				RouteFile.Pickup p = k < stop.pickups.size() && stop.pickups.get(k).item.equals(l.item) ? stop.pickups.get(k) : null;
				k++;
				if (!todo || p == null || !SHOP.equals(p.how) || made.needless(l))
				{
					continue;
				}
				int missing = missing(l, bag, spare);
				if (missing <= 0)
				{
					continue;
				}
				if (p.price <= 0)
				{
					if (!unpriced.contains(l.item))
					{
						unpriced.add(l.item);
					}
					continue;
				}
				String coin = p.coin == null || p.coin.isEmpty() ? COINS : p.coin;
				add(sums, coin, (missing > 1 ? missing + " " : "") + l.item, cost(p.price, missing, l.seller == null || l.seller.rise == null ? RISE : l.seller.rise));
			}
			boolean journey = first >= from && t.tick(first) == Tracker.Tick.OPEN;
			for (RouteFile.Pay p : stop.pay)
			{
				boolean counts;
				switch (p.kind)
				{
					case "fare":
					case "errand":
						counts = journey;
						break;
					case "quest":
						counts = questOpen(t, r, p.quest == null || p.quest.isEmpty() ? p.what : p.quest, first, r.endLine(s) - 1, from, last, open);
						break;
					default:
						counts = open;
				}
				// Coins that stand for an item, such as the price of a shield: not with the item in hand.
				if (counts && !(p.ids.length > 0 && bag.owned(p.ids) > 0))
				{
					add(sums, COINS, p.what, p.coins);
				}
			}
		}
		return sums.isEmpty() && unpriced.isEmpty() ? NOTHING : new Coins(sums, unpriced);
	}

	/** Whether a step of this quest at the stop is still to do within the lines looked at. A quest without lines of its own there: as long as anything is. */
	private static boolean questOpen(Tracker t, Route r, String quest, int first, int end, int from, int last, boolean open)
	{
		boolean any = false;
		for (int i = first; i <= end; i++)
		{
			Line l = r.lines.get(i);
			if (l.kind == Line.Kind.STEP && l.title.equalsIgnoreCase(quest))
			{
				any = true;
				if (i >= from && i <= last && t.tick(i) == Tracker.Tick.OPEN)
				{
					return true;
				}
			}
		}
		return !any && open;
	}

	/**
	 * How many of this purchase are still to buy. The first purchase of an item is measured against what the player owns; what they own beyond
	 * it goes towards the next purchases of the same item, which the route makes after it has used some up.
	 */
	private static int missing(Line l, Bag bag, Map<String, Integer> spare)
	{
		if (l.has().length == 0)
		{
			// The plugin cannot see this item: count all of it.
			return l.quantity;
		}
		if (l.stock > 0 && l.parts.stream().anyMatch(x -> x.ids.length > 0 && bag.owned(x.ids) >= x.stock))
		{
			return 0;
		}
		Integer left = spare.get(l.item);
		if (left == null)
		{
			// A route that says how many to own counts the bank; an older one only what is carried.
			int have = l.stock > 0 ? bag.owned(l.has()) : bag.carried(l.has());
			for (Map.Entry<Integer, ShopList.Pack> e : Packs.ALL.entrySet())
			{
				if (has(l.ids, e.getValue().item))
				{
					int[] pack = {e.getKey()};
					have = Bag.plus(have, (int) Math.min((long) (l.stock > 0 ? bag.owned(pack) : bag.carried(pack)) * e.getValue().holds, Integer.MAX_VALUE));
				}
			}
			int want = l.stock > 0 ? l.stock : l.quantity;
			spare.put(l.item, Math.max(0, have - want));
			return Math.max(0, want - have);
		}
		int use = Math.min(left, l.quantity);
		spare.put(l.item, left - use);
		return l.quantity - use;
	}

	/**
	 * What n of them cost in a shop that starts at its usual stock: each one bought makes the next dearer by a fixed part of the first price
	 * (wiki, "Shop", Pricing). rise: that part in thousandths.
	 */
	static long cost(int price, int n, int rise)
	{
		long base = (long) price * n;
		long more = (long) Math.ceil((double) price * Math.max(0, rise) * n * (n - 1) / 2000.0);
		return base + Math.min(more, base * MOST_RISE / 100);
	}

	/** Up to a round figure: 47 is 50, 1,137 is 1,200, 23,400 is 24,000. */
	static long up(long n)
	{
		long step = n <= 20 ? 5 : n <= 100 ? 10 : n <= 1_000 ? 50 : n <= 10_000 ? 100 : n <= 100_000 ? 1_000 : 10_000;
		return n <= 0 ? 0 : (n + step - 1) / step * step;
	}

	private static void add(Map<String, Sum> sums, String coin, String what, long coins)
	{
		if (coins <= 0)
		{
			return;
		}
		Sum s = sums.computeIfAbsent(coin, Sum::new);
		s.need += coins;
		s.parts.add(new Part(what, coins));
	}

	/**
	 * The sentence for the box, or null when there is nothing to say. Too few with you: how many more to take. Not enough with the bank either:
	 * how many are missing. The bank never opened: that it is not known. Enough: a quiet word, and only at a bank.
	 */
	Say say(Bag bag, boolean atBank)
	{
		List<String> loud = new ArrayList<>();
		List<String> quiet = new ArrayList<>();
		for (Sum s : sums.values())
		{
			int[] ids = Packs.COINS.get(s.coin);
			String name = COINS.equals(s.coin) ? "coins" : s.coin;
			long need = s.about();
			if (ids == null)
			{
				// Something the plugin cannot count in the inventory.
				loud.add("Take about " + number(need) + " " + name + ": " + s.what() + ".");
				continue;
			}
			long with = bag.carried(ids);
			if (with >= need)
			{
				quiet.add(Character.toUpperCase(name.charAt(0)) + name.substring(1) + " ready: about " + number(need) + " for " + s.what() + ".");
				continue;
			}
			long inBank = bag.bankSeen() ? count(bag.bank(), ids) : -1;
			String take = "Take about " + number(up(need - with)) + (with > 0 ? " more " : " ") + name + ": " + s.what() + ".";
			if (inBank < 0)
			{
				loud.add(take + " What your bank holds is not known: open it once.");
			}
			else if (with + inBank >= need)
			{
				loud.add(take);
			}
			else
			{
				loud.add("About " + number(up(need - with - inBank)) + " " + name + " short: about " + number(need) + " needed for " + s.what() + ".");
			}
		}
		if (!unpriced.isEmpty())
		{
			String names = String.join(", ", unpriced.subList(0, Math.min(NAMED, unpriced.size()))) + (unpriced.size() > NAMED ? " and more" : "");
			// With coins in hand this is only worth a word when something else is said.
			(bag.carried(Packs.COINS.get(COINS)) > 0 ? quiet : loud).add("Coins also for " + names + ": the price is not known.");
		}
		if (!loud.isEmpty())
		{
			return new Say(String.join(" ", loud), false);
		}
		return atBank && !quiet.isEmpty() ? new Say(String.join(" ", quiet), true) : null;
	}

	/** For the marks in the bank: one row for each kind of money that the plugin can count. */
	List<Take> takes()
	{
		List<Take> out = new ArrayList<>();
		for (Sum s : sums.values())
		{
			int[] ids = Packs.COINS.get(s.coin);
			if (ids != null && s.need > 0)
			{
				out.add(new Take(s.coin, ids, (int) Math.min(s.about(), Integer.MAX_VALUE), "shops and fares", true));
			}
		}
		return out;
	}

	static String number(long n)
	{
		return String.format(Locale.ENGLISH, "%,d", n);
	}

	private static long count(Map<Integer, Integer> items, int[] ids)
	{
		long n = 0;
		for (int id : ids)
		{
			n += items.getOrDefault(id, 0);
		}
		return n;
	}

	private static boolean has(int[] ids, int id)
	{
		for (int i : ids)
		{
			if (i == id)
			{
				return true;
			}
		}
		return false;
	}
}
