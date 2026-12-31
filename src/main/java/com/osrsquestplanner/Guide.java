package com.osrsquestplanner;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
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
	/** By quest: what it hands out itself and nobody can buy, such as the mission reports of Cold War. */
	private Map<String, int[]> keys;
	/** Quest Helper's names for the achievement diaries: "Karamja Easy" to "Karamja Easy Diary". */
	private Map<String, String> diaries;
	/** Who opens each shop, by the shop's name on the wiki. */
	private Map<String, Shop> shops;
	private transient Map<String, Shop> shopByKey;
	/** Where things are made and gathered, by the name the route uses: a furnace, a spinning wheel, a person, a kind of tree. */
	private Map<String, Shop> stations;
	private transient Map<String, Shop> stationByKey;
	/** The ways to make a thing, in the wiki's order. */
	private Map<String, List<Make>> makes;
	private List<Quest> quests;
	/** The tasks of the achievement diaries by the game's id for them, such as "KE1". Empty in steps made before the plugin read them. */
	private Map<String, Task> tasks;
	private transient Map<String, Quest> byName;

	/** One diary task: the name of its tier, such as "Karamja Easy", its number in the game's list, and its words. */
	static class Task
	{
		String tier;
		int n;
		String text;
	}

	/** The people, or the stall or chest, that open a shop. */
	static class Shop
	{
		int[] npcs;
		int[] objects;
		/** The menu option that opens it, such as "Trade", or null when the wiki has none. */
		String option;
		/** By how many thousandths of its first price an item gets dearer there with each one bought, or null when the wiki does not say. */
		Integer rise;
		/** For a place to make or gather things: where they stand, each [x, y, floor]. Not always all of them. */
		int[][] spots;
		/**
		 * Set by the route for a farming patch: also everything that offers this menu option right now, whatever its number. A patch has
		 * a number for each state, and only one with weeds in it can be raked.
		 */
		transient String works;

		/**
		 * Where to go for it from a stop of the route, when the route names no place: the nearest one beside the stop. Null when there is
		 * none that near, also when the list has one place only, since the list need not be whole; then the one in sight is looked for in
		 * the game.
		 */
		Spot beside(Spot stop)
		{
			Spot best = null;
			for (int[] s : spots == null ? new int[0][] : spots)
			{
				if (s == null || s.length < 2)
				{
					continue;
				}
				Spot at = new Spot(s[0], s[1], s.length > 2 ? s[2] : 0);
				if (stop != null && at.distance(stop) <= BESIDE && (best == null || at.distance(stop) < best.distance(stop)))
				{
					best = at;
				}
			}
			return best;
		}
	}

	/** How far from its stop a furnace, range or tree may stand to be the one the route means. */
	static final int BESIDE = 30;

	/** One way to make an item. */
	static class Make
	{
		List<RouteFile.Use> uses;
		List<String> tools;
		/** The name of the place to make it at, or null when it is made in the hand. */
		String at;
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
		/** Quest Helper's own steps for this quest, in the order of its side panel: for the light grey marks of what comes later (Coming). Empty without a helper. */
		List<Thing> things;
		private List<Step> steps;
		private transient Map<Integer, Step> byNumber;

		/** Whether the step of Quest Helper with this short name (StepWatch.key) is a fight, as far as we know. */
		boolean fight(String key)
		{
			return things.stream().anyMatch(t -> t.f && Arrays.asList(t.k).contains(key));
		}

		/** Every step, in the quest's own order. */
		List<Step> all()
		{
			return steps;
		}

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
		/** What this step makes, and from what: see Made. Only what is certain, from runelite/data/step-products.json. */
		List<Product> makes;
		/** Who you meet or fight in this step. */
		List<Foe> foes;
		/** The quest is finished after this step. */
		boolean finish;
		/** The quest's progress number from which this step is behind you; 0 when unknown. */
		int done;
		/** That number belongs to a later step: it says that this one is over too, but not when. */
		boolean later;
		/**
		 * This is the last step that is over at its number, so the game reaches the number when this step is done. Of the steps before it
		 * with the same number nobody can say when they are over: below the number they may be done or not.
		 */
		transient boolean closes;
		/** The number at which this step is probably over; 0 when unknown. Never enough to move on by itself. */
		int hint;
		/**
		 * Further numbers of the game that show this step, and only this step, to be over: see QuestProgress. One of the inner lists is
		 * enough, and in it every test has to hold. From runelite/data/finer-progress.json.
		 */
		List<List<Test>> proof;
		/**
		 * What this step only gathers, in a known number: it is behind the player when so many are carried or worn. See Gather. From
		 * runelite/data/finer-progress.json.
		 */
		List<Gathered> gather;

		/** Done in the player's own house, which stands where they chose: no place, and no path to one. */
		boolean home;

		Spot spot()
		{
			return at == null || at.length < 3 ? null : new Spot(at[0], at[1], at[2], !about, near, top);
		}
	}

	/** One number of the game and what it has to be: a varbit (b) or a varp (p); at least min, at most max, exactly is, or with this bit set. */
	static class Test
	{
		Integer b;
		Integer p;
		Integer min;
		Integer max;
		Integer is;
		Integer bit;
	}

	/** One step of Quest Helper: when it shows it, and who or what it is about. Made by runelite/scripts/lib/coming.mjs. */
	static class Thing
	{
		/** The lowest and the highest progress number of the quest at which Quest Helper shows this step. */
		int a;
		int b;
		/** Where, or null when the thing can stand in several places. */
		int[] at;
		/** People, objects, and items to take from the ground. */
		int[] n;
		int[] o;
		int[] t;
		/** A fight: nothing of it is marked. */
		boolean f;
		/** The short names of its texts (StepWatch.key), when no other step of the quest has the same words. */
		String[] k;
	}

	/** A thing to gather in a known number, and what else counts as one of it: see Gather. */
	static class Gathered
	{
		String name;
		int[] ids;
		int quantity;
		/** What the quest turns it into: each counts as one of it, up to 'most'. */
		List<Form> forms;
		/** Only while all of these hold. After that some of it is handed in or used up, and the count says nothing. */
		List<Test> when;
	}

	static class Form
	{
		String name;
		int[] ids;
		int most;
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
		/** The step itself wants it worn: Quest Helper marks it so there, or our own words say so. */
		boolean wear;
		/** Worn together with other things of this part of the quest, under this name: "Ardougne knight disguise". Else null. */
		String set;
		/** For a material of something made (Product.from): the last step whose list still means this same use. 0: the step that makes it. */
		int until;
	}

	/** Something that a step of a quest makes. With the product in hand the step is behind you and its materials are used up: see Made. */
	static class Product
	{
		String name;
		int[] ids;
		/** How many it makes; 1 when the file does not say. */
		int quantity;
		/** The materials that are used up. A tool is not among them. */
		List<Item> from;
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
		g.tasks = g.tasks == null ? Collections.emptyMap() : g.tasks;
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
		g.stationByKey = new HashMap<>();
		if (g.stations != null)
		{
			g.stations.forEach((name, s) ->
			{
				if (s != null)
				{
					s.npcs = s.npcs == null ? NONE : s.npcs;
					s.objects = s.objects == null ? NONE : s.objects;
					g.stationByKey.put(ShopList.key(name), s);
				}
			});
		}
		if (g.makes != null)
		{
			g.makes.values().removeIf(java.util.Objects::isNull);
			g.makes.values().forEach(ways ->
			{
				ways.removeIf(java.util.Objects::isNull);
				ways.forEach(m ->
				{
					m.uses = all(m.uses);
					m.uses.removeIf(u -> u.item == null);
					m.uses.forEach(u -> u.quantity = Math.max(1, u.quantity));
					m.tools = all(m.tools);
				});
			});
		}
		g.byName = new HashMap<>();
		for (Quest q : g.quests)
		{
			q.needs = all(q.needs);
			q.helpers = all(q.helpers);
			q.foes = all(q.foes);
			q.seen = q.seen == null ? Collections.emptyMap() : q.seen;
			q.things = all(q.things);
			for (Thing t : q.things)
			{
				t.n = t.n == null ? NONE : t.n;
				t.o = t.o == null ? NONE : t.o;
				t.t = t.t == null ? NONE : t.t;
				t.k = t.k == null ? new String[0] : t.k;
			}
			q.byNumber = new HashMap<>();
			q.steps = all(q.steps);
			Map<Integer, Step> lastAt = new HashMap<>();
			for (Step s : q.steps)
			{
				if (s.done > 0)
				{
					lastAt.put(s.done, s);
				}
			}
			for (Step s : lastAt.values())
			{
				s.closes = !s.later;
			}
			for (Step s : q.steps)
			{
				s.proof = all(s.proof);
				s.gather = all(s.gather);
				s.gather.removeIf(x -> x == null || x.name == null || x.ids == null || x.ids.length == 0 || x.quantity <= 0);
				for (Gathered x : s.gather)
				{
					x.forms = all(x.forms);
					x.forms.removeIf(f -> f == null || f.ids == null || f.ids.length == 0 || f.most <= 0);
					x.when = all(x.when);
				}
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
				s.makes = all(s.makes);
				for (Product m : s.makes)
				{
					m.name = m.name == null ? "" : m.name;
					m.ids = m.ids == null ? NONE : m.ids;
					m.quantity = Math.max(1, m.quantity);
					m.from = all(m.from);
					for (Item f : m.from)
					{
						f.name = f.name == null ? "" : f.name;
						f.ids = f.ids == null ? NONE : f.ids;
						f.quantity = Math.max(1, f.quantity);
					}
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

	/** Who drops what, beside the quest steps (made by runelite/scripts/plugin-monsters.mjs). */
	static final String MONSTERS = "monsters.json";
	private static final String MONSTERS_FORMAT = "osrs-quest-planner-monsters";
	/** The monsters that drop something, by the name of their page on the wiki, which is how a route names them. Null when the plugin has no such file. */
	private Map<String, Monster> monsters;
	/** For an item: who drops it, the best chance first. Not everybody for things that half the game drops, such as bones. */
	private Map<String, List<Giver>> drops;

	/** Things that stand somewhere and give an item when searched, picked from or raked, by the name of their page on the wiki. */
	private transient Map<String, Shop> thingByKey = new HashMap<>();

	/** For a tool or bait of something gathered: the items that do the job. Any axe is an axe. */
	private transient Map<String, int[]> toolByKey = new HashMap<>();

	/** The numbers of a tool: of the item of that name, else of every item that does its job, such as all axes for "Axe". */
	int[] toolIds(String name)
	{
		int[] own = itemIds(name);
		if (own.length > 0 || name == null || toolByKey == null)
		{
			return own;
		}
		return toolByKey.getOrDefault(ShopList.key(name), NONE);
	}

	/** What to mark for a crate, a bush or a farming patch that a route gets something from, with its menu option, or null. */
	Shop thing(String name)
	{
		return name == null || name.isEmpty() || thingByKey == null ? null : thingByKey.get(ShopList.key(name));
	}

	private static class Hunted
	{
		String format;
		Map<String, Shop> things;
		Map<String, int[]> tools;
		Map<String, Monster> monsters;
		Map<String, List<Giver>> drops;
	}

	/**
	 * Takes in monsters.json. A file that is missing or cannot be read costs only this: monsters are then found by their name alone,
	 * and the box keeps the route's own words.
	 * @return how many monsters the plugin knows now
	 */
	int readMonsters(Gson gson, Reader in)
	{
		try
		{
			Hunted h = in == null ? null : gson.fromJson(in, Hunted.class);
			if (h != null && MONSTERS_FORMAT.equals(h.format) && h.monsters != null)
			{
				h.monsters.values().removeIf(Objects::isNull);
				monsters = h.monsters;
				drops = h.drops;
				Map<String, Shop> things = new HashMap<>();
				if (h.things != null)
				{
					h.things.forEach((name, t) ->
					{
						if (t != null)
						{
							t.npcs = t.npcs == null ? NONE : t.npcs;
							t.objects = t.objects == null ? NONE : t.objects;
							things.put(ShopList.key(name), t);
						}
					});
				}
				thingByKey = things;
				Map<String, int[]> kinds = new HashMap<>();
				if (h.tools != null)
				{
					h.tools.forEach((name, ids) ->
					{
						if (name != null && ids != null)
						{
							kinds.put(ShopList.key(name), ids);
						}
					});
				}
				toolByKey = kinds;
			}
		}
		catch (JsonParseException e)
		{
			// As if there were no file.
		}
		return monsters == null ? 0 : monsters.size();
	}

	static class Monster
	{
		/** As the game shows it, when that is not the name of the page: "Monkey" for "Monkey (monster)". */
		String name;
		int[] npcs;
		int[] levels;
	}

	static class Giver
	{
		String by;
		/** The combat levels that drop it, when not all of them do. */
		int[] levels;
	}

	/**
	 * Who to kill for an item that the route gets as a drop: first the one the route names, then others that drop it too. Empty when the
	 * name is no monster, such as a crate or a bush. With steps made before the plugin knew the monsters: the name alone, not for certain.
	 */
	List<Hunt.Prey> prey(String item, String from)
	{
		String named = from == null ? "" : from;
		List<Hunt.Prey> out = new ArrayList<>();
		if (monsters == null || monsters.isEmpty())
		{
			if (!named.isEmpty())
			{
				out.add(new Hunt.Prey(bare(named), NONE, NONE, false));
			}
			return out;
		}
		Monster first = monsters.get(named);
		if (first == null && !named.isEmpty())
		{
			return out;
		}
		List<Giver> givers = drops == null || drops.get(item) == null ? Collections.emptyList() : drops.get(item);
		if (first != null)
		{
			Giver own = givers.stream().filter(g -> g != null && named.equals(g.by)).findFirst().orElse(null);
			out.add(prey(named, first, own == null ? null : own.levels));
		}
		for (Giver g : givers)
		{
			Monster m = g == null || g.by == null || g.by.equals(named) ? null : monsters.get(g.by);
			if (m != null)
			{
				out.add(prey(g.by, m, g.levels));
			}
		}
		return out;
	}

	private static Hunt.Prey prey(String page, Monster m, int[] levels)
	{
		return new Hunt.Prey(m.name == null || m.name.isEmpty() ? bare(page) : m.name, m.npcs, levels == null || levels.length == 0 ? m.levels : levels, true);
	}

	/** A page's name without what the wiki adds to tell pages apart: "Monkey (monster)" is "Monkey" in the game. */
	private static String bare(String page)
	{
		return page.replaceAll(" \\([^()]*\\)$", "");
	}

	/** The words of a diary task, or null. */
	String taskText(String task)
	{
		Task t = task == null ? null : tasks.get(task);
		return t == null ? null : t.text;
	}

	/** The name of the tier that this diary task belongs to, or null for an id the plugin does not have. */
	String tierOf(String task)
	{
		Task t = task == null ? null : tasks.get(task);
		return t == null ? null : t.tier;
	}

	private static final java.util.regex.Pattern DIARY_VISIT = java.util.regex.Pattern.compile("^(.+) Diary: (\\w+) (\\d+|reward)$");

	/**
	 * For a route that was copied before its diary lines carried the game's id: what this line stands for, found by the name of the visit
	 * ("Karamja Diary: Easy 3", or "... reward") and the words of the task. Only when both agree; null when that is not certain.
	 * @return the id of the task, or the name of the tier for the line that collects its reward
	 */
	String diaryMark(String visit, String words)
	{
		java.util.regex.Matcher m = DIARY_VISIT.matcher(visit == null ? "" : visit);
		if (!m.matches() || words == null)
		{
			return null;
		}
		String tier = m.group(1) + " " + m.group(2);
		if ("reward".equals(m.group(3)))
		{
			return diaries != null && diaries.containsKey(tier) && words.startsWith("Collect ") ? tier : null;
		}
		String found = null;
		for (Map.Entry<String, Task> e : tasks.entrySet())
		{
			Task t = e.getValue();
			if (t != null && tier.equals(t.tier) && String.valueOf(t.n).equals(m.group(3)) && plain(words).equals(plain(t.text)))
			{
				if (found != null)
				{
					return null;
				}
				found = e.getKey();
			}
		}
		return found;
	}

	private static String plain(String s)
	{
		return s == null ? "" : s.toLowerCase(java.util.Locale.ENGLISH).replaceAll("[^a-z0-9]+", " ").trim();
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

	/** What to mark where this is made or gathered, or null when the plugin does not know the place by that name. */
	Shop station(String name)
	{
		return name == null || name.isEmpty() ? null : stationByKey.get(ShopList.key(name));
	}

	/**
	 * The ways to make an item that fit the place the route names: at that place, or in the hand when it names none. The first is the one
	 * to say; with more than one, nobody can tell which the route meant. A spell that does the same with runes comes after the plain way.
	 */
	List<Make> ways(String item, String from)
	{
		return ways(item, from, false);
	}

	/** Every item the plugin knows a way to make. */
	java.util.Set<String> made()
	{
		return makes == null ? Collections.emptySet() : Collections.unmodifiableSet(makes.keySet());
	}

	/** all: every way there is, whatever the place. */
	List<Make> ways(String item, String from, boolean all)
	{
		if (all)
		{
			return makes == null || makes.get(item) == null ? Collections.emptyList() : Collections.unmodifiableList(makes.get(item));
		}
		return fitting(item, from);
	}

	private List<Make> fitting(String item, String from)
	{
		List<Make> all = makes == null || makes.get(item) == null ? Collections.emptyList() : makes.get(item);
		boolean named = from != null && !from.isEmpty();
		List<Make> fit = new ArrayList<>();
		for (Make m : all)
		{
			if (named ? m.at != null && ShopList.key(m.at).equals(ShopList.key(from)) : m.at == null)
			{
				fit.add(m);
			}
		}
		if (fit.isEmpty() && !named)
		{
			// Only made at a furnace or the like, and the route does not say so.
			fit.addAll(all);
		}
		fit.sort(java.util.Comparator.comparing(m -> m.uses.stream().anyMatch(u -> u.item.toLowerCase(java.util.Locale.ENGLISH).endsWith(" rune"))));
		return fit;
	}

	Quest quest(String name)
	{
		return byName.get(name);
	}

	/** Whether this is a key item of that quest: handed out by the quest itself, and not to be bought. */
	boolean key(String quest, int[] ids)
	{
		int[] own = keys == null || quest == null ? NONE : keys.getOrDefault(quest, NONE);
		return Arrays.stream(ids).anyMatch(id -> Arrays.stream(own).anyMatch(k -> k == id));
	}

	/** The item's ids by its wiki name, or an empty array for a name the plugin does not have. */
	int[] itemIds(String name)
	{
		return items.getOrDefault(name, NONE);
	}
}
