package com.osrsquestplanner;

import com.google.gson.Gson;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What each teleport needs: teleports.json beside guide.json, made by runelite/scripts/plugin-teleports.mjs from the tables of Shortest Path
 * (its names are the ones in the transport box) and from the planner's own list (the names in a route). Read once by TeleportItems; nothing here
 * looks at the game. Not for injecting, so that RuneLite's own injector never holds on to it.
 */
final class Teleports
{
	static final String FILE = "teleports.json";
	static final String FORMAT = "osrs-quest-planner-teleports";
	/** A way to travel that a route can name. */
	static final String TELEPORT = "teleport";
	static final String RING = "ring";

	/** One thing a way needs: so many of a rune, or of any of these items. */
	static final class Part
	{
		/** The key of a rune in runes, or null. */
		String rune;
		int[] ids;
		int n;
		/** Something that is no item and that we cannot see, such as a place unlocked on a talisman. */
		String unknown;
		/** Used up by the teleport, but how many charges one item holds is not known. */
		boolean vague;
	}

	/** One way to do a teleport: the spell, the tablet, the jewellery. */
	static final class Way
	{
		String name;
		boolean spell;
		Map<String, Integer> skills;
		/** By the names of net.runelite.api.Quest. */
		List<String> quests;
		/** "4070=0", "4558<3": the game's numbers that have to hold, as Shortest Path has them. 4070 is the spellbook. */
		List<String> varbits;
		List<String> varps;
		List<Part> parts;
		/** Each teleport uses up the items, or a charge of one. */
		boolean used;
		/** Something about it cannot be checked. Never called ready. */
		boolean unsure;
		/** The game's number for how many charges the item has left, or 0 when the game does not say. */
		int charge;
		/** For a book of teleports: the page that opens this one, or null. */
		Page page;
	}

	/** A page that a quest hands out. It opens its teleport once it is used on the book, and brings charges. */
	static final class Page
	{
		/** The game's number that is 1 once the page is in the book. */
		int varbit;
		int id;
		String name;
		/** By its name in net.runelite.api.Quest, or null. */
		String quest;
		int brings;
	}

	/** A rune with everything that stands for it: combination runes, and staffs and tomes while they are held. The plain rune comes first in ids. */
	static final class Rune
	{
		String name;
		int[] ids;
		int[] staffs;
		int[] held;
	}

	private static final class Entry
	{
		List<String> names;
		List<Way> ways;
	}

	private static final class File
	{
		String format;
		Map<String, String> kinds;
		Map<String, Rune> runes;
		Map<Integer, Integer> uses;
		Map<Integer, String> items;
		List<Entry> teleports;
	}

	private static final int[] NONE = {};
	private final Map<String, Rune> runes = new HashMap<>();
	private final Map<Integer, Integer> uses = new HashMap<>();
	private final Map<Integer, String> items = new HashMap<>();
	private final Map<String, String> kinds = new HashMap<>();
	private final Map<String, List<Way>> ways = new HashMap<>();
	private final List<Way> pages = new ArrayList<>();

	Teleports(Gson gson)
	{
		File f = null;
		try (InputStream in = Teleports.class.getResourceAsStream(FILE))
		{
			if (in != null)
			{
				try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8))
				{
					f = gson.fromJson(r, File.class);
				}
			}
		}
		catch (Exception e)
		{
			// Without the table no teleport gets a word: the box is as it was before.
			f = null;
		}
		if (f == null || !FORMAT.equals(f.format) || f.teleports == null)
		{
			return;
		}
		if (f.runes != null)
		{
			f.runes.forEach((k, r) ->
			{
				r.ids = r.ids == null ? NONE : r.ids;
				r.staffs = r.staffs == null ? NONE : r.staffs;
				r.held = r.held == null ? NONE : r.held;
				runes.put(k, r);
			});
		}
		if (f.uses != null)
		{
			uses.putAll(f.uses);
		}
		if (f.items != null)
		{
			items.putAll(f.items);
		}
		if (f.kinds != null)
		{
			f.kinds.forEach((name, kind) -> kinds.put(key(name), kind));
		}
		for (Entry e : f.teleports)
		{
			if (e == null || e.names == null || e.ways == null)
			{
				continue;
			}
			for (Way w : e.ways)
			{
				w.parts = w.parts == null ? Collections.emptyList() : w.parts;
				w.skills = w.skills == null ? Collections.emptyMap() : w.skills;
				w.quests = w.quests == null ? Collections.emptyList() : w.quests;
				w.varbits = w.varbits == null ? Collections.emptyList() : w.varbits;
				w.varps = w.varps == null ? Collections.emptyList() : w.varps;
				for (Part p : w.parts)
				{
					p.ids = p.ids == null ? NONE : p.ids;
				}
				if (w.page != null && w.parts.size() == 1 && pages.stream().noneMatch(x -> x.page.id == w.page.id))
				{
					pages.add(w);
				}
			}
			// Shortest Path has two spells called Ape Atoll Teleport: under that name both are ways, and the spellbook tells them apart.
			for (String name : e.names)
			{
				List<Way> list = ways.computeIfAbsent(key(name), k -> new ArrayList<>());
				for (Way w : e.ways)
				{
					if (!list.contains(w))
					{
						list.add(w);
					}
				}
			}
		}
	}

	/** Letters and digits only, in small letters: "Ring of dueling: Ferox Enclave" and "ring of dueling - ferox enclave" are the same name. */
	static String key(String s)
	{
		return s == null ? "" : s.toLowerCase(Locale.ENGLISH).replaceAll("[^a-z0-9]", "");
	}

	/** The ways to do the teleport of this name, from a route or from Shortest Path; none when the table does not know it. */
	List<Way> ways(String name)
	{
		String n = name == null ? "" : name.trim();
		while (!n.isEmpty())
		{
			List<Way> found = ways.get(key(n));
			if (found != null)
			{
				return found;
			}
			// "Kharedst's memoirs: Lunch by the Lancalliums (Arceuus)": the route adds what the teleport needs.
			int open = n.endsWith(")") ? n.lastIndexOf(" (") : -1;
			if (open < 0)
			{
				break;
			}
			n = n.substring(0, open).trim();
		}
		return Collections.emptyList();
	}

	/** "teleport" for one with ways, "ring" for a fairy ring, "free" or "other" for the rest that the planner knows, null for a name nobody knows. */
	String kind(String name)
	{
		if (!ways(name).isEmpty())
		{
			return TELEPORT;
		}
		String k = key(name);
		String best = null;
		int longest = 0;
		for (Map.Entry<String, String> e : kinds.entrySet())
		{
			if (e.getKey().length() > longest && k.startsWith(e.getKey()))
			{
				longest = e.getKey().length();
				best = e.getValue();
			}
		}
		return best;
	}

	/** The ways that need a page in a book, each page once. */
	List<Way> pages()
	{
		return pages;
	}

	Rune rune(String key)
	{
		return runes.get(key);
	}

	/** How many teleports one item of this number is good for. */
	int uses(int id)
	{
		return Math.max(1, uses.getOrDefault(id, 1));
	}

	/** The name of an item, or null. */
	String item(int id)
	{
		return items.get(id);
	}

	int size()
	{
		return ways.size();
	}
}
