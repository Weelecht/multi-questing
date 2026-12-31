package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;

/**
 * What to take out of the bank for the lines up to the next stop with a bank, from everyone who knows of something: the teleports, the purchases.
 * Worked out again only when a tick has passed or the inventory or the bank changed; in between the overlays read the same list. On the client thread.
 */
@Singleton
final class BankList
{
	/** Asked at most once a tick, on the client thread. Never null: an empty list when nothing is needed. */
	interface Source
	{
		List<Take> takes(Tracker tracker, BankStretch stretch);
	}

	static final class Row
	{
		final String name;
		final int[] ids;
		/** Needed in all, or for a source that counts by itself what is still to take. */
		final int amount;
		/** In the inventory or worn; runes also in the rune pouch that is carried. Notes do not count. */
		final int with;
		/** In the bank as it was last seen, or -1 when it was never opened. A placeholder is nothing. */
		final int inBank;
		/** Still to take out. */
		final int left;
		final String why;
		final boolean about;
		/** "tab 3" or "main tab" while the bank is open and has it, else null. */
		String place;

		Row(String name, int[] ids, int amount, int with, int inBank, int left, String why, boolean about)
		{
			this.name = name;
			this.ids = ids;
			this.amount = amount;
			this.with = with;
			this.inBank = inBank;
			this.left = left;
			this.why = why;
			this.about = about;
		}

		boolean has(int id)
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

	/** The game's numbers for how many things each tab holds. */
	static final int[] TABS = {VarbitID.BANK_TAB_1, VarbitID.BANK_TAB_2, VarbitID.BANK_TAB_3, VarbitID.BANK_TAB_4, VarbitID.BANK_TAB_5, VarbitID.BANK_TAB_6, VarbitID.BANK_TAB_7, VarbitID.BANK_TAB_8, VarbitID.BANK_TAB_9};

	private final List<Source> sources = new CopyOnWriteArrayList<>();
	private final Supplier<Tracker> tracker;
	private final Client client;
	private final Banks banks;
	private Bag bag;
	private List<Row> rows = Collections.emptyList();
	private BankStretch stretch;
	private int tick = -1;
	private int position = -1;
	private Object carried;
	private Object bank;
	private Tracker seen;

	@Inject
	BankList(PlannerRoutePlugin plugin, Client client, Banks banks)
	{
		this(plugin::tracker, client, banks);
	}

	BankList(Supplier<Tracker> tracker, Client client, Banks banks)
	{
		this.tracker = tracker;
		this.client = client;
		this.banks = banks;
	}

	void add(Source s)
	{
		if (!sources.contains(s))
		{
			sources.add(s);
		}
	}

	void remove(Source s)
	{
		sources.remove(s);
	}

	/** bag: what the plugin knows of the inventory and of the bank. */
	void start(Bag bag)
	{
		this.bag = bag;
		again();
	}

	void stop()
	{
		bag = null;
		rows = Collections.emptyList();
		stretch = null;
	}

	Bag bag()
	{
		return bag;
	}

	Banks banks()
	{
		return banks;
	}

	/** Work it out again at the next look, whatever changed. */
	void again()
	{
		tick = -1;
	}

	/** The stretch of the last rows(), or null without a route. */
	BankStretch stretch()
	{
		rows();
		return stretch;
	}

	/** The rows, the same list until something changes. Rows with nothing left to take are in it too. */
	List<Row> rows()
	{
		Tracker t = tracker.get();
		if (t == null || bag == null)
		{
			rows = Collections.emptyList();
			stretch = null;
			seen = null;
			return rows;
		}
		int now = client.getTickCount();
		if (now == tick && t == seen && t.position() == position && carried == bag.carried() && bank == bag.bank())
		{
			return rows;
		}
		tick = now;
		seen = t;
		position = t.position();
		carried = bag.carried();
		bank = bag.bank();
		stretch = BankStretch.of(t.route, position, banks);
		List<Take> takes = new ArrayList<>();
		for (Source s : sources)
		{
			takes.addAll(s.takes(t, stretch));
		}
		rows = rows(takes);
		return rows;
	}

	/** The same item asked for twice is one row. */
	private List<Row> rows(List<Take> takes)
	{
		Map<String, List<Take>> same = new LinkedHashMap<>();
		for (Take t : takes)
		{
			if (t.amount > 0 && t.ids.length > 0)
			{
				int[] ids = t.ids.clone();
				Arrays.sort(ids);
				same.computeIfAbsent((t.net ? "n" : "a") + Arrays.toString(ids), k -> new ArrayList<>()).add(t);
			}
		}
		Map<Integer, Integer> pouch = Pouch.in(bag.carried()) ? Pouch.runes(client) : Collections.emptyMap();
		ItemContainer open = client.getItemContainer(InventoryID.BANK);
		Item[] items = open == null ? null : open.getItems();
		List<Row> out = new ArrayList<>();
		for (List<Take> list : same.values())
		{
			Take first = list.get(0);
			long amount = 0;
			boolean about = false;
			String why = first.why;
			for (Take t : list)
			{
				amount += t.amount;
				about |= t.about;
				if (!t.why.equals(first.why))
				{
					why = first.why + " and more";
				}
			}
			int all = (int) Math.min(amount, Integer.MAX_VALUE);
			int with = first.net ? 0 : Bag.plus(bag.carried(first.ids), count(pouch, first.ids));
			int inBank = bag.bankSeen() ? count(bag.bank(), first.ids) : -1;
			Row r = new Row(first.name, first.ids, all, with, inBank, Math.max(0, all - with), why, about);
			r.place = items == null || r.left == 0 ? null : place(items, r);
			out.add(r);
		}
		return Collections.unmodifiableList(out);
	}

	/** The tab of the bank that the item lies in: the game keeps the tabs one after the other and the main tab last. */
	private String place(Item[] items, Row r)
	{
		for (int i = 0; i < items.length; i++)
		{
			if (items[i] != null && items[i].getQuantity() > 0 && r.has(items[i].getId()))
			{
				int end = 0;
				for (int tab = 0; tab < TABS.length; tab++)
				{
					end += client.getVarbitValue(TABS[tab]);
					if (i < end)
					{
						return "tab " + (tab + 1);
					}
				}
				return "main tab";
			}
		}
		return null;
	}

	/** The row to mark on this item of the bank, or null: something is still to take, and this is it. */
	Row mark(int itemId)
	{
		for (Row r : rows())
		{
			if (r.left > 0 && r.has(itemId))
			{
				return r;
			}
		}
		return null;
	}

	private static int count(Map<Integer, Integer> items, int[] ids)
	{
		long n = 0;
		for (int id : ids)
		{
			n += items.getOrDefault(id, 0);
		}
		return (int) Math.min(n, Integer.MAX_VALUE);
	}
}
