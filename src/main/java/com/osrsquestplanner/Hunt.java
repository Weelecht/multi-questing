package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Who to kill for a thing that a monster drops, and what of it lies on the floor already. Only who gives the item, never how to fight.
 * Worked out once a game tick, for the thing that is to get right now. No RuneLite in here.
 */
final class Hunt
{
	/** The nearest few get a mark, not a whole field of them. */
	static final int MOST = 5;
	/** Farther away than this many tiles a monster gets no mark. */
	static final int NEAR = 30;
	/** One that has a mark keeps it until another is this much nearer, so that the marks do not jump about. */
	static final int KEEPS = 3;
	/** The game's word for what another player dropped or killed for (TileItem.OWNERSHIP_OTHER): not ours to take, least of all for an ironman. */
	static final int OTHERS = 2;
	/** This many kinds are named in the box. */
	static final int MOST_KINDS = 3;
	private static final int[] NONE = {};

	/** A kind of monster that drops the item. */
	static final class Prey
	{
		/** As the game shows it: "Monkey" for the wiki's "Monkey (monster)". */
		final String name;
		/** The game's numbers for it. Without any it is found by its name alone. */
		final int[] npcs;
		/** The combat levels of those that drop the item, or none when the data does not say. */
		final int[] levels;
		/** The plugin's own data says that this is a monster. False for a name it only read in the route. */
		final boolean sure;

		Prey(String name, int[] npcs, int[] levels, boolean sure)
		{
			this.name = name == null ? "" : name;
			this.npcs = npcs == null ? NONE : npcs;
			this.levels = levels == null ? NONE : levels;
			this.sure = sure;
		}

		/** Whether one of this level drops the item, as far as the data says. A level of 0 is unknown. */
		boolean fits(int level)
		{
			return levels.length == 0 || level <= 0 || has(levels, level);
		}

		/** The lowest level that drops it, or 0. */
		int level()
		{
			return IntStream.of(levels).filter(l -> l > 0).min().orElse(0);
		}
	}

	/** One monster around the player. */
	static final class Beast
	{
		/** The game's own object for it. */
		final Object npc;
		final Prey kind;
		/** Its combat level, or 0. */
		final int level;
		/** Tiles from the player. */
		final int distance;
		final boolean dead;
		/** Somebody else fights it: an ironman gets nothing from it. */
		final boolean taken;

		Beast(Object npc, Prey kind, int level, int distance, boolean dead, boolean taken)
		{
			this.npc = npc;
			this.kind = kind;
			this.level = level;
			this.distance = distance;
			this.dead = dead;
			this.taken = taken;
		}
	}

	/** One heap of the item on the floor the player is on. */
	static final class Lying
	{
		final int quantity;
		/** As TileItem.getOwnership says it. */
		final int ownership;

		Lying(int quantity, int ownership)
		{
			this.quantity = quantity;
			this.ownership = ownership;
		}

		/** The player's own, or nobody's, as something that lies there by itself. */
		boolean free()
		{
			return ownership != OTHERS;
		}
	}

	final Line get;
	/** The monsters to outline, the nearest first. */
	final List<Beast> marked;
	/** How many of the item lie on the floor for the player to take. */
	final int lying;
	/** One lies there: it is the first thing to go for, and the monsters are drawn thin meanwhile. */
	final boolean thin;
	/** With the player, of what is needed. */
	final int have;
	final int need;
	/** The words of the box in place of the line's own, or null to leave those. */
	final String text;
	/** One quiet line under it: the levels, or null. */
	final String note;
	/** One line that asks for something, such as room in a full inventory, or null. */
	final String warn;
	/** They are of a higher level than the player. */
	final boolean danger;
	/** For the red part of the box: who they are and their level. Filled only when it is dangerous. */
	final List<Guide.Foe> foes;

	private Hunt(Line get, List<Beast> marked, int lying, int have, int need, String text, String note, String warn, boolean danger, List<Guide.Foe> foes)
	{
		this.get = get;
		this.marked = Collections.unmodifiableList(marked);
		this.lying = lying;
		this.thin = lying > 0;
		this.have = have;
		this.need = need;
		this.text = text;
		this.note = note;
		this.warn = warn;
		this.danger = danger;
		this.foes = Collections.unmodifiableList(foes);
	}

	/**
	 * get: the thing to get, with those who drop it. around: every such monster in sight. floor: the heaps of the item on the player's floor.
	 * room: free places in the inventory, or -1 when that is not known. stacks: the item takes one place however many there are.
	 * before: a tick ago, or null.
	 * @return null for something that no monster drops
	 */
	static Hunt of(Line get, Facts facts, List<Beast> around, List<Lying> floor, int room, boolean stacks, Hunt before)
	{
		if (get == null || get.prey.isEmpty())
		{
			return null;
		}
		int carried = get.has().length == 0 ? 0 : facts.carried(get.has());
		int need = Math.max(get.toCarry(), get.stock);
		// What the player has already is not killed for again, wherever it is: with 3 of 5 in the bank, 2 are to get.
		int more = get.has().length == 0 ? need : get.toGet(facts);
		int have = Math.max(0, need - Math.max(0, more));
		int lying = (int) Math.min(Integer.MAX_VALUE, floor.stream().filter(Lying::free).mapToLong(l -> Math.max(1, l.quantity)).sum());
		List<Beast> can = around.stream().filter(b -> !b.dead && !b.taken && b.distance <= NEAR).collect(Collectors.toList());
		// Where the data says which levels drop it, only those; unless none of them is here, then the data may be behind the game.
		if (can.stream().anyMatch(b -> b.kind.fits(b.level)))
		{
			can.removeIf(b -> !b.kind.fits(b.level));
		}
		List<Object> had = before == null || before.get != get ? Collections.emptyList() : before.marked.stream().map(b -> b.npc).collect(Collectors.toList());
		can.sort(Comparator.<Beast>comparingInt(b -> b.distance - (had.contains(b.npc) ? KEEPS : 0)).thenComparingInt(b -> b.distance));
		List<Beast> marked = new ArrayList<>(can.subList(0, Math.min(MOST, can.size())));
		marked.sort(Comparator.comparingInt(b -> b.distance));

		Prey first = get.prey.get(0);
		// The kinds to name: the one the route sends the player to, then the others that are marked right now.
		Map<Prey, Integer> kinds = new LinkedHashMap<>();
		kinds.put(first, level(first, marked));
		marked.stream().filter(b -> b.kind != first).forEach(b -> kinds.putIfAbsent(b.kind, level(b.kind, marked)));
		String count = need > 1 ? ": " + have + " of " + need : ".";
		String text = lying > 0 ? "Pick up " + get.item + count : first.sure ? "Kill " + first.name + " for " + get.item + count : null;
		int own = combat(facts);
		boolean danger = own > 0 && kinds.get(first) > own;
		List<Guide.Foe> foes = new ArrayList<>();
		List<String> said = new ArrayList<>();
		kinds.entrySet().stream().limit(MOST_KINDS).forEach(e ->
		{
			Guide.Foe f = new Guide.Foe();
			f.name = e.getKey().name;
			f.level = e.getValue();
			f.must = e.getKey() == first;
			foes.add(f);
			String levels = levels(e.getKey(), marked);
			if (levels != null)
			{
				said.add(e.getKey().name + ": " + levels);
			}
		});
		String note = danger ? "Above your combat level of " + own + "." : said.isEmpty() ? null : String.join("; ", said) + ".";
		String warn = lying > 0 && room == 0 && !(stacks && carried > 0) ? "Your inventory is full: make room to pick it up." : null;
		return new Hunt(get, marked, lying, have, need, text, note, warn, danger, danger ? foes : Collections.emptyList());
	}

	/** The lowest level of this kind that drops the item: from the data, or else from those in sight. 0 when nobody knows. */
	private static int level(Prey kind, List<Beast> marked)
	{
		int known = kind.level();
		return known > 0 ? known : marked.stream().filter(b -> b.kind == kind && b.level > 0).mapToInt(b -> b.level).min().orElse(0);
	}

	/** "level 2", "level 2 or 5", "level 2 to 13", or null. */
	private static String levels(Prey kind, List<Beast> marked)
	{
		int[] all = IntStream.of(kind.levels).filter(l -> l > 0).sorted().distinct().toArray();
		if (all.length == 0)
		{
			all = marked.stream().filter(b -> b.kind == kind && b.level > 0).mapToInt(b -> b.level).sorted().distinct().toArray();
		}
		return all.length == 0 ? null : all.length == 1 ? "level " + all[0] : all.length == 2 ? "level " + all[0] + " or " + all[1] : "level " + all[0] + " to " + all[all.length - 1];
	}

	/**
	 * Which of these kinds a monster of the game is, or null: by its number, the one it has now or the one it was made with, or else by
	 * its exact name when it can be attacked. Many people share a name with a monster, but they have no such option.
	 */
	static Prey kind(List<Prey> prey, int id, int shape, String name, boolean attack)
	{
		for (Prey p : prey)
		{
			if (has(p.npcs, id) || has(p.npcs, shape))
			{
				return p;
			}
		}
		for (Prey p : prey)
		{
			if (attack && name != null && !p.name.isEmpty() && p.name.equalsIgnoreCase(name))
			{
				return p;
			}
		}
		return null;
	}

	/** The player's combat level as the game works it out, or 0 when the levels are not known. */
	static int combat(Facts f)
	{
		int hitpoints = f.level("Hitpoints");
		if (hitpoints <= 0)
		{
			return 0;
		}
		double base = 0.25 * (f.level("Defence") + hitpoints + f.level("Prayer") / 2);
		double melee = 0.325 * (f.level("Attack") + f.level("Strength"));
		double ranged = 0.325 * (f.level("Ranged") * 3 / 2);
		double magic = 0.325 * (f.level("Magic") * 3 / 2);
		return (int) Math.floor(base + Math.max(melee, Math.max(ranged, magic)));
	}

	/** Whether the box and the marks say the same. */
	boolean same(Hunt o)
	{
		return o != null && get == o.get && thin == o.thin && danger == o.danger && Objects.equals(text, o.text) && Objects.equals(note, o.note) && Objects.equals(warn, o.warn);
	}

	private static boolean has(int[] ids, int id)
	{
		return IntStream.of(ids).anyMatch(i -> i == id);
	}
}
