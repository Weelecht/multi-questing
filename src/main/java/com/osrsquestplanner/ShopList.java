package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * What to buy in the shop that is open: which of its items the route still wants, and how many more of each. It only counts; nothing is
 * bought for the player. No RuneLite in here, so it can be tested without the game.
 */
class ShopList
{
	/** Stops after the current one whose purchases in this same shop are shown as well. */
	static final int AHEAD = 5;
	/** A purchase of a later stop belongs to this shop when the route has it this close to the player, or under the shop's name. */
	static final int NEAR = 30;
	private static final String SHOP = "shop";
	private static final String COINS = "Coins";

	private ShopList()
	{
	}

	/** What the player has. */
	interface Have
	{
		/** With you, worn, as notes, and in the bank as it was last seen. */
		int owned(int[] ids);

		/** With you, worn or as notes. Not the bank. */
		int withYou(int[] ids);
	}

	/** One place in the shop's stock. */
	static class Slot
	{
		final int index;
		/** The item itself, never its bank note or placeholder. */
		final int item;
		final int stock;

		Slot(int index, int item, int stock)
		{
			this.index = index;
			this.item = item;
			this.stock = stock;
		}
	}

	/** A pack that a shop sells: opened, it becomes so many loose items. */
	static class Pack
	{
		final int item;
		final int holds;

		Pack(int item, int holds)
		{
			this.item = item;
			this.holds = holds;
		}
	}

	/** One item that the route wants from a shop. */
	static class Want
	{
		final String name;
		final int[] ids;
		/** How many more for the stop you are at. */
		final int now;
		/** How many more on top of that for the next stops, which the route buys in this same shop. */
		final int later;
		/** The number of the first of those stops, or 0. */
		final int stop;
		/** What one costs at the usual stock, or 0 when the route does not say. */
		final int price;
		/** What the shop takes: "Coins", or the name of another item. */
		final String coin;
		/** Enough once the pack that you have is opened. */
		final boolean packed;
		/** The route buys it in this very shop, by the shop's name or place. */
		final boolean here;

		Want(String name, int[] ids, int now, int later, int stop, int price, String coin, boolean packed)
		{
			this(name, ids, now, later, stop, price, coin, packed, false);
		}

		Want(String name, int[] ids, int now, int later, int stop, int price, String coin, boolean packed, boolean here)
		{
			this.here = here;
			this.name = name;
			this.ids = ids;
			this.now = now;
			this.later = later;
			this.stop = stop;
			this.price = price;
			this.coin = coin;
			this.packed = packed;
		}
	}

	/** An item in the shop's stock to outline. */
	static class Mark
	{
		final int slot;
		final int item;
		/** Loose items, or packs. */
		final int buy;
		final boolean pack;
		/** Not for this stop, but for one of the next. */
		final boolean later;
		/** How many the shop has now. */
		final int stock;
		/** That is fewer than to buy. */
		final boolean low;
		/** The few words beside the item: "12 more", "2 packs", "12, has 5". */
		final String label;

		Mark(Slot slot, int buy, boolean pack, boolean later)
		{
			this.slot = slot.index;
			this.item = slot.item;
			this.buy = buy;
			this.pack = pack;
			this.later = later;
			stock = slot.stock;
			low = stock < buy;
			String what = pack ? (buy == 1 ? " pack" : " packs") : " more";
			label = low ? buy + (pack ? what : "") + ", has " + stock : buy + what;
		}
	}

	/** A line of the list beside the shop window. */
	static class Row
	{
		final String left;
		final String right;
		final boolean later;

		Row(String left, String right, boolean later)
		{
			this.left = left;
			this.right = right;
			this.later = later;
		}
	}

	/** Everything to show for one shop window. */
	static class Plan
	{
		static final Plan NOTHING = new Plan(Collections.emptyList(), Collections.emptyList(), Collections.emptyList());

		final List<Mark> marks;
		final List<Row> rows;
		/** Whole sentences: too little stock, too few coins, a pack. */
		final List<String> notes;

		Plan(List<Mark> marks, List<Row> rows, List<String> notes)
		{
			this.marks = Collections.unmodifiableList(marks);
			this.rows = Collections.unmodifiableList(rows);
			this.notes = Collections.unmodifiableList(notes);
		}

		boolean isEmpty()
		{
			return marks.isEmpty() && rows.isEmpty() && notes.isEmpty();
		}

		/** The mark for a place in the stock, or null. */
		Mark mark(int slot, int item)
		{
			for (Mark m : marks)
			{
				if (m.slot == slot && m.item == item)
				{
					return m;
				}
			}
			return null;
		}
	}

	private static class Sum
	{
		private final Line line;
		private final RouteFile.Pickup pickup;
		/** The most to own after a pickup of this stop, and after one of this or a later stop. */
		private int stockNow;
		private int stockAll;
		/** For an older route, which only says how many to get. */
		private int getNow;
		private int stop;

		private Sum(Line line, RouteFile.Pickup pickup)
		{
			this.line = line;
			this.pickup = pickup;
		}
	}

	/**
	 * What the route still wants bought, whatever this shop sells. For the stop of the current line: every purchase that is not ticked, in any
	 * shop. For the next stops: only what the route buys in this shop. A ticked line never comes back, also when the items are used or banked
	 * afterwards; an open one comes and goes with what the player has.
	 * here: where the player stands, or null. shop: the name on the shop window, or null.
	 */
	static List<Want> wants(Tracker t, Have have, Spot here, String shop, Map<Integer, Pack> packs)
	{
		Line current = t.current();
		if (current == null)
		{
			return Collections.emptyList();
		}
		Route r = t.route;
		Map<String, Sum> sums = new LinkedHashMap<>();
		// Nothing is bought for what is made already: see Made.
		Made made = Made.owning(r, have::owned);
		for (int s = current.stop; s < r.stops() && s <= current.stop + AHEAD; s++)
		{
			boolean later = s > current.stop;
			List<RouteFile.Pickup> all = r.file.stops.get(s).pickups;
			int k = 0;
			for (int i = r.firstLine(s); i < r.endLine(s); i++)
			{
				Line l = r.lines.get(i);
				if (l.kind != Line.Kind.PICKUP)
				{
					continue;
				}
				// Route makes one line for each pickup of a stop, in their order.
				RouteFile.Pickup p = k < all.size() && all.get(k).item.equals(l.item) && t.tick(i) == Tracker.Tick.OPEN && l.ids.length > 0 ? all.get(k) : null;
				k++;
				// An older route does not say how many to own, so buying ahead cannot be counted.
				// What Quest Helper gets in the quest itself is not bought first.
				if (p == null || made.needless(l) || t.inQuest(i) || !SHOP.equals(p.how) || (later && (l.stock <= 0 || !here(p, here, shop))))
				{
					continue;
				}
				// With the thing it is made into there is no need for the ingredient.
				if (l.stock > 0 && l.parts.stream().anyMatch(x -> x.ids.length > 0 && have.owned(x.ids) >= x.stock))
				{
					continue;
				}
				Sum sum = sums.computeIfAbsent(l.item, x -> new Sum(l, p));
				sum.stockAll = Math.max(sum.stockAll, l.stock);
				if (!later)
				{
					sum.stockNow = Math.max(sum.stockNow, l.stock);
					sum.getNow = Bag.plus(sum.getNow, l.stock > 0 ? 0 : l.quantity);
				}
				else if (sum.stop == 0 && l.stock > sum.stockNow)
				{
					sum.stop = r.file.stops.get(s).n;
				}
			}
		}
		List<Want> out = new ArrayList<>();
		for (Sum s : sums.values())
		{
			int[] ids = s.line.ids;
			// What serves in its place counts as owned too: see Line.has.
			int owned = have.owned(s.line.has());
			int withYou = have.withYou(s.line.has());
			// A pack that is not opened yet is as good as what is in it.
			int inPacks = 0;
			int inPacksWithYou = 0;
			for (Map.Entry<Integer, Pack> e : packs.entrySet())
			{
				if (has(ids, e.getValue().item))
				{
					int[] pack = {e.getKey()};
					inPacks = Bag.plus(inPacks, times(have.owned(pack), e.getValue().holds));
					inPacksWithYou = Bag.plus(inPacksWithYou, times(have.withYou(pack), e.getValue().holds));
				}
			}
			int bare = Math.max(Math.max(s.stockNow - owned, s.getNow - withYou), 0);
			int now = Math.max(Math.max(s.stockNow - Bag.plus(owned, inPacks), s.getNow - Bag.plus(withYou, inPacksWithYou)), 0);
			int later = Math.max(s.stockAll - Bag.plus(owned, inPacks) - now, 0);
			if (now > 0 || later > 0 || bare > 0)
			{
				String coin = s.pickup.coin == null || s.pickup.coin.isEmpty() ? COINS : s.pickup.coin;
				out.add(new Want(s.line.item, ids, now, later, later > 0 ? s.stop : 0, Math.max(0, s.pickup.price), coin, now == 0 && bare > 0, here(s.pickup, here, shop)));
			}
		}
		return out;
	}

	private static boolean here(RouteFile.Pickup p, Spot here, String shop)
	{
		Spot at = RouteFile.spot(p.at, true);
		return (at != null && here != null && at.distance(here) <= NEAR) || (shop != null && !key(shop).isEmpty() && key(shop).equals(key(p.from)));
	}

	/** A shop's name without what differs between the game and the wiki: capitals, dots, spaces. */
	static String key(String name)
	{
		return name == null ? "" : name.toLowerCase(Locale.ENGLISH).replaceAll("[^a-z0-9]", "");
	}

	/**
	 * Which of the shop's items to outline, and what to say about them. An item counts by its number only, so that a jug, a jug of water and a
	 * jug of wine are three different things.
	 * coins: for each thing a shop can take in payment, by name, the numbers of that item. names: an item's name in the game, or null.
	 */
	static Plan plan(List<Want> wants, List<Slot> slots, Map<Integer, Pack> packs, Have have, Map<String, int[]> coins, IntFunction<String> names)
	{
		List<Mark> marks = new ArrayList<>();
		List<Row> rows = new ArrayList<>();
		List<String> notes = new ArrayList<>();
		Map<String, Long> bill = new LinkedHashMap<>();
		for (Want w : wants)
		{
			Slot loose = null;
			Slot pack = null;
			for (Slot s : slots)
			{
				if (has(w.ids, s.item))
				{
					loose = loose == null || s.stock > loose.stock ? s : loose;
				}
				else if (packs.containsKey(s.item) && has(w.ids, packs.get(s.item).item))
				{
					pack = pack == null || s.stock > pack.stock ? s : pack;
				}
			}
			if (loose == null && pack == null)
			{
				// The route sends the player to this shop for it, and it is not on the shelf: better said than nothing marked.
				if (w.here && (w.now > 0 || w.later > 0))
				{
					notes.add("This shop does not sell " + w.name + ".");
				}
				continue;
			}
			if (w.packed)
			{
				notes.add("Open the pack you have: it holds enough " + w.name + ".");
			}
			if (w.now == 0 && w.later == 0)
			{
				continue;
			}
			boolean later = w.now == 0;
			int n = later ? w.later : w.now;
			String stop = later ? " (stop " + w.stop + ")" : "";
			int holds = pack == null ? 0 : packs.get(pack.item).holds;
			boolean single = loose != null && loose.stock > 0;
			// A pack when there is nothing else, when all of it is wanted, or when the loose ones run out first.
			if (pack != null && (loose == null || (pack.stock > 0 && (!single || n >= holds || loose.stock < n))))
			{
				int rest = n % holds;
				boolean both = single && n >= holds && rest > 0 && loose.stock >= rest;
				Mark m = new Mark(pack, both ? n / holds : (n + holds - 1) / holds, true, later);
				String packName = names.apply(pack.item) == null ? "Pack of " + w.name : names.apply(pack.item);
				marks.add(m);
				rows.add(new Row(packName + stop, m.buy + (m.buy == 1 ? " pack" : " packs"), later));
				notes.add("A pack holds " + holds + " " + w.name + ". You need " + n + (single && !both && rest > 0 ? ", and the shop has only " + loose.stock + " loose." : "."));
				low(m, packName, notes);
				if (both)
				{
					add(new Mark(loose, rest, false, later), w, stop, marks, rows, notes, bill);
				}
			}
			else if (loose != null)
			{
				add(new Mark(loose, n, false, later), w, stop, marks, rows, notes, bill);
			}
			if (!later && w.later > 0)
			{
				rows.add(new Row("also for stop " + w.stop, w.later + " more", true));
			}
		}
		bill.forEach((coin, cost) ->
		{
			int[] ids = coins.get(coin);
			long missing = ids == null ? 0 : cost - have.withYou(ids);
			if (missing > 0)
			{
				notes.add("About " + String.format(Locale.ENGLISH, "%,d", missing) + " " + (COINS.equals(coin) ? "coins" : coin) + " short.");
			}
		});
		return marks.isEmpty() && notes.isEmpty() ? Plan.NOTHING : new Plan(marks, rows, notes);
	}

	private static void add(Mark m, Want w, String stop, List<Mark> marks, List<Row> rows, List<String> notes, Map<String, Long> bill)
	{
		marks.add(m);
		rows.add(new Row(w.name + stop, m.buy + " more", m.later));
		low(m, w.name, notes);
		// What is for a later stop can wait, so it is not on the bill.
		if (!m.later && w.price > 0)
		{
			bill.merge(w.coin, (long) w.price * m.buy, Long::sum);
		}
	}

	private static void low(Mark m, String name, List<String> notes)
	{
		if (m.low)
		{
			notes.add((m.stock <= 0 ? "The shop has no " + name + " left" : "The shop has only " + m.stock + " " + name) + ": change world or wait.");
		}
	}

	private static int times(int n, int each)
	{
		return (int) Math.min((long) n * each, Integer.MAX_VALUE);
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
