package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * The plan's bank list names a teleport by its tablet, "Camelot teleport (tablet)". The spell does the same, so with the runes for it nobody
 * needs the tablet. This says for the tablets of one list whether the spell can be cast instead: level, spellbook, quest, runes, rune pouch,
 * combination runes and staffs, by the same check that the transport box uses. Two teleports never count the same rune.
 */
final class Spells
{
	private static final String TABLET = " (tablet)";

	/** The spell in place of a tablet. */
	static final class Cast
	{
		/** "Camelot teleport (runes)". */
		final String name;
		/** What of it is still in the bank, by item. Empty: everything is with the player. */
		final Map<Integer, Integer> takes;

		Cast(String name, Map<Integer, Integer> takes)
		{
			this.name = name;
			this.takes = takes;
		}
	}

	/** One tablet of the list, and how many times that teleport is used before the next bank. */
	static final class Want
	{
		final String item;
		final int times;

		Want(String item, int times)
		{
			this.item = item;
			this.times = Math.max(1, times);
		}
	}

	private final Supplier<Teleports> data;
	private final Supplier<Kit> kit;

	Spells(Supplier<Teleports> data, Supplier<Kit> kit)
	{
		this.data = data;
		this.kit = kit;
	}

	/** The teleport that a tablet is for, or null for every other item. */
	static String teleport(String item)
	{
		return item != null && item.toLowerCase(java.util.Locale.ENGLISH).endsWith(TABLET) ? item.substring(0, item.length() - TABLET.length()) : null;
	}

	String item(int id)
	{
		String n = data.get().item(id);
		return n == null ? "Item " + id : n;
	}

	/**
	 * One answer for each want, in their order; null where the tablet is needed after all. kept: what the steps before the next bank ask
	 * for. Runes among it are not there for a teleport.
	 */
	List<Cast> casts(List<Want> wants, List<Needs.Row> kept)
	{
		List<Cast> out = new ArrayList<>();
		Teleports d = data.get();
		Kit k = null;
		List<TeleportCheck.Use> sure = new ArrayList<>();
		for (Want w : wants)
		{
			String name = teleport(w.item);
			List<Teleports.Way> ways = name == null ? Collections.emptyList() : d.ways(name).stream().filter(x -> x.spell).collect(Collectors.toList());
			if (ways.isEmpty())
			{
				out.add(null);
				continue;
			}
			k = k == null ? without(kit.get(), kept) : k;
			List<TeleportCheck.Use> uses = new ArrayList<>(sure);
			for (int i = 0; i < w.times; i++)
			{
				uses.add(TeleportCheck.Use.of(name, ways, true));
			}
			Cast c = cast(name, TeleportCheck.check(d, k, uses).subList(sure.size(), uses.size()));
			out.add(c);
			// The runes of a teleport that goes by tablet are free for the next one.
			sure = c == null ? sure : uses;
		}
		return out;
	}

	private static Cast cast(String name, List<TeleportCheck.Result> results)
	{
		Map<Integer, Integer> takes = new LinkedHashMap<>();
		for (TeleportCheck.Result r : results)
		{
			if (r.state != TeleportCheck.State.READY && r.state != TeleportCheck.State.WIELD && r.state != TeleportCheck.State.BANK)
			{
				return null;
			}
			r.takes.forEach((id, n) -> takes.merge(id, n, Integer::sum));
		}
		return new Cast(name + " (runes)", takes);
	}

	private static Kit without(Kit k, List<Needs.Row> kept)
	{
		Map<Integer, Integer> bag = new HashMap<>(k.bag);
		Map<Integer, Integer> pouch = new HashMap<>(k.pouch);
		Map<Integer, Integer> bank = k.bank == null ? null : new HashMap<>(k.bank);
		for (Needs.Row r : kept)
		{
			int left = r.quantity;
			for (int id : r.ids)
			{
				left = less(bag, id, left);
				left = less(pouch, id, left);
				left = bank == null ? left : less(bank, id, left);
			}
		}
		return new Kit(bag, k.worn, pouch, bank, k.facts, k.level);
	}

	private static int less(Map<Integer, Integer> pile, int id, int n)
	{
		int k = Math.min(n, Math.max(0, pile.getOrDefault(id, 0)));
		if (k > 0)
		{
			pile.merge(id, -k, Integer::sum);
		}
		return n - k;
	}
}
