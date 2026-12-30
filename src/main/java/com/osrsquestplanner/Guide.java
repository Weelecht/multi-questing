package com.osrsquestplanner;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The quest steps inside the plugin (guide.json, made by runelite/scripts/plugin-guide.mjs). A route only says which of these comes when. */
class Guide
{
	static final String FILE = "guide.json";
	private static final String FORMAT = "osrs-quest-planner-guide";
	private static final int VERSION = 1;
	private static final int[] NONE = {};

	private String format;
	private int version;
	String credit;
	/** Changes when the steps change. A route carries the stamp of the steps it was made with. */
	String stamp;
	private Map<String, int[]> items;
	/** Quest Helper's names for the achievement diaries: "Karamja Easy" to "Karamja Easy Diary". */
	private Map<String, String> diaries;
	/** Who opens each shop, by the shop's name on the wiki. */
	private Map<String, Shop> shops;
	private transient Map<String, Shop> shopByKey;
	private List<Quest> quests;
	private transient Map<String, Quest> byName;

	/** The people, or the stall or chest, that open a shop. */
	static class Shop
	{
		int[] npcs;
		int[] objects;
		/** The menu option that opens it, such as "Trade", or null when the wiki has none. */
		String option;
		/** By how many thousandths of its first price an item gets dearer there with each one bought, or null when the wiki does not say. */
		Integer rise;
	}

	static class Quest
	{
		String name;
		/** RuneLite's name for it in net.runelite.api.Quest, or null. */
		String id;
		Integer varbit;
		Integer varp;
		/** Our own rating, 0 (no fight) to 5. Null when unknown. */
		Integer danger;
		List<String> needs;
		/** Monsters of this quest that we cannot place at a step. */
		List<Foe> foes;
		/** What Quest Helper calls it: the name to ask for, then others that are just as good. Empty when it has no helper. */
		List<String> helpers;
		/** For a step of Quest Helper (StepWatch.key): the first and last step of ours it can stand for, and 1 when that is certain. */
		Map<String, int[]> seen;
		private List<Step> steps;
		private transient Map<Integer, Step> byNumber;

		Step step(int n)
		{
			return byNumber.get(n);
		}

		int steps()
		{
			return steps.size();
		}
	}

	static class Step
	{
		int n;
		String text;
		List<String> notes;
		List<String> chat;
		/** Index in the quest's needs: what to bring for this part. */
		Integer need;
		boolean optional;
		boolean fight;
		int[] at;
		/** The place is only about right. */
		boolean about;
		String near;
		/** Where this is on the surface, for a place underground. */
		int[] top;
		String npc;
		int[] npcs;
		int[] objects;
		/** Items to pick up from the ground in this step. */
		int[] take;
		List<Item> items;
		/** Who you meet or fight in this step. */
		List<Foe> foes;
		/** The quest is finished after this step. */
		boolean finish;
		/** The quest's progress number from which this step is behind you; 0 when unknown. */
		int done;
		/** That number belongs to a later step: it says that this one is over too, but not when. */
		boolean later;
		/** The number at which this step is probably over; 0 when unknown. Never enough to move on by itself. */
		int hint;

		Spot spot()
		{
			return at == null || at.length < 3 ? null : new Spot(at[0], at[1], at[2], !about, near, top);
		}
	}

	/** A monster: only who it is, never how to fight it. */
	static class Foe
	{
		String name;
		/** Combat level, 0 when unknown. */
		int level;
		/** The quest does not go on until it is dead. */
		boolean must;
	}

	static class Item
	{
		String name;
		int quantity;
		int[] ids;
		/** Only needed in some cases. */
		boolean maybe;
		/** Found, bought, made or given in the quest itself, at this step or before it: nothing to bring. */
		boolean here;
	}

	/** @throws IllegalStateException when the file inside the plugin is damaged */
	static Guide read(Gson gson, Reader in)
	{
		Guide g;
		try
		{
			g = gson.fromJson(in, Guide.class);
		}
		catch (JsonParseException e)
		{
			throw new IllegalStateException("The quest steps inside the plugin cannot be read. Build the plugin again.", e);
		}
		if (g == null || !FORMAT.equals(g.format) || g.version != VERSION || g.quests == null)
		{
			throw new IllegalStateException("The quest steps inside the plugin are of another version. Build the plugin again.");
		}
		g.items = g.items == null ? Collections.emptyMap() : g.items;
		g.shopByKey = new HashMap<>();
		if (g.shops != null)
		{
			g.shops.forEach((name, s) ->
			{
				if (s != null)
				{
					s.npcs = s.npcs == null ? NONE : s.npcs;
					s.objects = s.objects == null ? NONE : s.objects;
					g.shopByKey.put(ShopList.key(name), s);
				}
			});
		}
		g.byName = new HashMap<>();
		for (Quest q : g.quests)
		{
			q.needs = all(q.needs);
			q.helpers = all(q.helpers);
			q.foes = all(q.foes);
			q.seen = q.seen == null ? Collections.emptyMap() : q.seen;
			q.byNumber = new HashMap<>();
			for (Step s : all(q.steps))
			{
				s.text = s.text == null ? "" : s.text;
				s.notes = all(s.notes);
				s.chat = all(s.chat);
				s.items = all(s.items);
				s.foes = all(s.foes);
				s.npcs = s.npcs == null ? NONE : s.npcs;
				s.objects = s.objects == null ? NONE : s.objects;
				s.take = s.take == null ? NONE : s.take;
				for (Item i : s.items)
				{
					i.ids = i.ids == null ? NONE : i.ids;
				}
				q.byNumber.put(s.n, s);
			}
			g.byName.put(q.name, q);
		}
		return g;
	}

	List<Quest> quests()
	{
		return quests;
	}

	/** Every name that Quest Helper has for a diary. */
	Collection<String> diaryHelpers()
	{
		return diaries == null ? Collections.emptyList() : diaries.values();
	}

	/** The quest behind one of Quest Helper's names, or null. */
	Quest questOfHelper(String helper)
	{
		return quests.stream().filter(q -> q.helpers.contains(helper)).findFirst().orElse(null);
	}

	/** Quest Helper's names for a visit's quest or diary. */
	List<String> helpers(String name, String kind)
	{
		if ("diary".equals(kind))
		{
			String h = diaries == null ? null : diaries.get(name);
			return h == null ? Collections.emptyList() : Collections.singletonList(h);
		}
		Quest q = kind == null ? byName.get(name) : null;
		return q == null ? Collections.emptyList() : q.helpers;
	}

	private static <T> List<T> all(List<T> list)
	{
		if (list == null)
		{
			return Collections.emptyList();
		}
		List<T> out = new ArrayList<>(list);
		out.removeIf(Objects::isNull);
		return out;
	}

	/** Who opens the shop of this name, or null. Capitals, dots and spaces do not matter. */
	Shop shop(String name)
	{
		return name == null || name.isEmpty() ? null : shopByKey.get(ShopList.key(name));
	}

	Quest quest(String name)
	{
		return byName.get(name);
	}

	/** The item's ids by its wiki name, or an empty array for a name the plugin does not have. */
	int[] itemIds(String name)
	{
		return items.getOrDefault(name, NONE);
	}
}
