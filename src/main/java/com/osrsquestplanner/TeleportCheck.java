package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Whether the player can do a row of teleports one after the other with what the game shows, and what is still to take out of the bank for them.
 * The teleports share one inventory: a rune or a charge that the first one uses is gone for the second. Only what is seen counts; what cannot be
 * checked is never called ready. No game here: Kit has what was read, so this is tested with made-up kits.
 */
final class TeleportCheck
{
	/** The best comes first: that is also the order in which one way is preferred to another. */
	enum State
	{
		/** Everything is in the inventory or worn. */
		READY,
		/** With you, but the staff has to go into your hand first. */
		WIELD,
		/** The items are there; something else cannot be seen, such as the charges inside an item. */
		UNSURE,
		/** Complete with what the bank has. */
		BANK,
		/** Something is not with you, and the bank was never opened. */
		UNSEEN,
		/** Something is neither with you nor in the bank. */
		MISSING,
		/** A level, the spellbook, a quest or something else that no item mends. */
		BLOCKED
	}

	/** So few charges are named. */
	static final int FEW = 10;
	/** Under this less the game's number the used charges of a book are kept, beside those of items. */
	private static final int BOOK = -10_000_000;
	/** The game's number for the spellbook: 0 standard, 1 ancient, 2 lunar, 3 arceuus. */
	static final int SPELLBOOK = 4070;

	/** One teleport to do. */
	static final class Use
	{
		final String name;
		final List<Teleports.Way> ways;
		/** For the walk that the box shows: levels and quests have to be there now. For a later one they may still come, the items not. */
		final boolean now;
		/** A fairy ring or the door to Zanaris: no way, only the staff in your hand. */
		final boolean staff;
		/** The staff is not needed: Staff.free. */
		final boolean free;

		private Use(String name, List<Teleports.Way> ways, boolean now, boolean staff, boolean free)
		{
			this.name = name;
			this.ways = ways;
			this.now = now;
			this.staff = staff;
			this.free = free;
		}

		static Use of(String name, List<Teleports.Way> ways, boolean now)
		{
			return new Use(name, ways, now, false, false);
		}

		/** free: fairy rings work without a staff for this player. */
		static Use staff(String name, boolean free)
		{
			return new Use(name, Collections.emptyList(), true, true, free);
		}
	}

	static final class Result
	{
		final Use use;
		final State state;
		/** For the player, in a few words: "ready", "in bank", "missing 1 law rune". */
		final String word;
		/** The way that was chosen, or null for a staff. */
		final Teleports.Way way;
		/** What to take out of the bank for it: item and amount. */
		final Map<Integer, Integer> takes;

		Result(Use use, State state, String word, Teleports.Way way, Map<Integer, Integer> takes)
		{
			this.use = use;
			this.state = state;
			this.word = word;
			this.way = way;
			this.takes = takes;
		}
	}

	/** What is left as the teleports are done one by one. */
	private static final class Have
	{
		final Map<Integer, Integer> bag;
		final Map<Integer, Integer> worn;
		final Map<Integer, Integer> bank;
		/** Charges used of the items with you. */
		final Map<Integer, Integer> spent;
		/** Items with charges nobody can count that a teleport before this one has used. */
		final Set<String> touched;

		Have(Map<Integer, Integer> bag, Map<Integer, Integer> worn, Map<Integer, Integer> bank, Map<Integer, Integer> spent, Set<String> touched)
		{
			this.bag = new HashMap<>(bag);
			this.worn = new HashMap<>(worn);
			this.bank = bank == null ? null : new HashMap<>(bank);
			this.spent = new HashMap<>(spent);
			this.touched = new HashSet<>(touched);
		}

		Have copy()
		{
			return new Have(bag, worn, bank, spent, touched);
		}

		void out(int id, int n)
		{
			bank.merge(id, -n, Integer::sum);
			bag.merge(id, n, Integer::sum);
		}
	}

	private static final class Plan
	{
		final Teleports.Way way;
		final Have after;
		final Map<Integer, Integer> takes = new LinkedHashMap<>();
		final List<String> missing = new ArrayList<>();
		State state;
		String word;
		boolean wield;
		boolean unsure;
		boolean charges;
		/** The page of a book is there, but not in the book yet. */
		String page;
		/** Its quest is still to be done before this teleport. */
		boolean later;
		/** The charges that the game says are left before this teleport, or -1. */
		int left = -1;

		Plan(Teleports.Way way, Have after)
		{
			this.way = way;
			this.after = after;
		}

		int taken()
		{
			return takes.values().stream().mapToInt(Integer::intValue).sum();
		}
	}

	private final Teleports data;
	private final Kit kit;
	/** How often the teleports still to come ask for the same items: an amulet with enough charges for all of them is the one to take. */
	private final Map<String, Integer> later = new HashMap<>();

	private TeleportCheck(Teleports data, Kit kit)
	{
		this.data = data;
		this.kit = kit;
	}

	/** The teleports in the order in which they are done. One result for each. */
	static List<Result> check(Teleports data, Kit kit, List<Use> uses)
	{
		TeleportCheck c = new TeleportCheck(data, kit);
		Map<Integer, Integer> bag = new HashMap<>(kit.bag);
		kit.pouch.forEach((id, n) -> bag.merge(id, n, Bag::plus));
		Have have = new Have(bag, kit.worn, kit.bank, Collections.emptyMap(), Collections.emptySet());
		for (Use u : uses)
		{
			c.count(u, 1);
		}
		List<Result> out = new ArrayList<>();
		for (Use u : uses)
		{
			c.count(u, -1);
			if (u.staff)
			{
				out.add(c.staff(u, have));
				continue;
			}
			Plan best = null;
			for (Teleports.Way w : u.ways)
			{
				Plan p = c.plan(w, have.copy(), u.now);
				if (best == null || better(p, best, u.name))
				{
					best = p;
				}
			}
			if (best == null)
			{
				continue;
			}
			if (best.state != State.BLOCKED)
			{
				have = best.after;
			}
			out.add(new Result(u, best.state, best.word, best.way, best.takes));
		}
		return out;
	}

	private void count(Use u, int by)
	{
		Set<String> keys = new HashSet<>();
		for (Teleports.Way w : u.ways)
		{
			for (Teleports.Part p : w.parts)
			{
				if (w.used && p.rune == null && p.ids.length > 0)
				{
					keys.add(key(p.ids));
				}
			}
		}
		keys.forEach(k -> later.merge(k, by, Integer::sum));
	}

	/**
	 * A way that is complete with what is carried beats every other; then one that the bank completes; then the rest. Among equals the way
	 * that was named comes first, so that its own reason is the one shown, then the one with the least to take out.
	 */
	private static boolean better(Plan a, Plan b, String named)
	{
		if (tier(a.state) != tier(b.state))
		{
			return tier(a.state) < tier(b.state);
		}
		if (tier(a.state) == 0 && a.state != b.state)
		{
			return a.state.ordinal() < b.state.ordinal();
		}
		String k = Teleports.key(named);
		boolean an = Teleports.key(a.way.name).equals(k);
		boolean bn = Teleports.key(b.way.name).equals(k);
		if (an != bn)
		{
			return an;
		}
		return a.state != b.state ? a.state.ordinal() < b.state.ordinal() : a.taken() < b.taken();
	}

	private static int tier(State s)
	{
		return s == State.READY || s == State.WIELD ? 0 : s == State.UNSURE || s == State.BANK ? 1 : 2;
	}

	private Result staff(Use u, Have have)
	{
		if (u.free || any(have.worn, Staff.IDS))
		{
			return new Result(u, State.READY, "ready", null, Collections.emptyMap());
		}
		if (any(have.bag, Staff.IDS))
		{
			return new Result(u, State.WIELD, "wield staff", null, Collections.emptyMap());
		}
		if (have.bank == null)
		{
			return new Result(u, State.UNSEEN, "bank not seen", null, Collections.emptyMap());
		}
		int id = first(have.bank, Staff.IDS);
		if (id < 0)
		{
			return new Result(u, State.MISSING, "no staff", null, Collections.emptyMap());
		}
		have.out(id, 1);
		return new Result(u, State.BANK, "staff in bank", null, Collections.singletonMap(id, 1));
	}

	private Plan plan(Teleports.Way w, Have have, boolean now)
	{
		Plan p = new Plan(w, have);
		String block = blocked(w, now);
		if (block != null)
		{
			p.state = State.BLOCKED;
			p.word = block;
			return p;
		}
		if (w.page != null && kit.facts.varbit(w.page.varbit) == 0 && !page(p, now))
		{
			p.state = State.BLOCKED;
			p.word = "no page yet";
			return p;
		}
		// A combination rune that one rune of the spell has paid for is also its other element: a dust rune is air and earth at once.
		Map<Integer, Integer> twice = new HashMap<>();
		for (Teleports.Part part : w.parts)
		{
			if (part.unknown != null)
			{
				p.unsure = true;
			}
			else if (part.rune != null)
			{
				rune(p, data.rune(part.rune), part.n, twice);
			}
			else
			{
				item(p, part);
			}
		}
		p.unsure |= w.unsure;
		if (!p.missing.isEmpty())
		{
			boolean empty = p.missing.contains("charge");
			p.state = have.bank == null && !empty ? State.UNSEEN : State.MISSING;
			boolean itself = w.parts.size() == 1 && w.parts.get(0).rune == null && !p.missing.contains("charge");
			p.word = empty ? "no charges" : have.bank == null ? "bank not seen" : itself ? "missing" : "missing " + p.missing.get(0) + (p.missing.size() > 1 ? " and more" : "");
		}
		else if (!p.takes.isEmpty())
		{
			p.state = State.BANK;
			p.word = p.page != null && p.takes.containsKey(w.page.id) ? "page in bank" : "in bank";
		}
		else if (p.later)
		{
			p.state = State.UNSURE;
			p.word = "page comes first";
		}
		else if (p.page != null)
		{
			p.state = State.WIELD;
			p.word = "add the page";
		}
		else if (p.unsure || p.charges)
		{
			p.state = State.UNSURE;
			p.word = p.charges && !p.unsure ? "check charges" : "not known";
		}
		else
		{
			p.state = p.wield ? State.WIELD : State.READY;
			p.word = p.wield ? "wield staff" : p.left == 1 ? "ready, last charge" : p.left > 1 && p.left <= FEW ? "ready, " + p.left + " left" : "ready";
		}
		return p;
	}

	/**
	 * A page of a book that is not in the book yet: with the player, or to take out of the bank. For a later teleport its quest may still come.
	 * False: nowhere, so the book does not go there.
	 */
	private boolean page(Plan p, boolean now)
	{
		Teleports.Page page = p.way.page;
		int[] ids = {page.id};
		if (!any(p.after.bag, ids))
		{
			if (p.after.bank == null && kit.facts.finished(page.quest))
			{
				p.missing.add(page.name);
				return true;
			}
			if (!any(p.after.bank, ids))
			{
				p.later = !now && (page.quest == null || !kit.facts.finished(page.quest));
				return p.later;
			}
			p.after.out(page.id, 1);
			p.takes.merge(page.id, 1, Integer::sum);
		}
		p.page = page.name;
		if (p.after.touched.add("page " + page.id))
		{
			// It brings charges when it goes into the book.
			p.after.spent.merge(BOOK - p.way.charge, -page.brings, Integer::sum);
		}
		return true;
	}

	/** Why no item makes this way work, or null. */
	private String blocked(Teleports.Way w, boolean now)
	{
		String locked = null;
		for (String v : w.varbits)
		{
			int[] t = terms(v);
			if (t == null || !holds(kit.facts.varbit(t[0]), t[1], t[2]))
			{
				if (t != null && t[0] == SPELLBOOK)
				{
					return "wrong spellbook";
				}
				locked = "locked";
			}
		}
		if (!now)
		{
			return locked;
		}
		for (Map.Entry<String, Integer> s : w.skills.entrySet())
		{
			if (kit.level.applyAsInt(s.getKey()) < s.getValue())
			{
				return s.getKey() + " " + s.getValue();
			}
		}
		for (String q : w.quests)
		{
			if (!kit.facts.finished(q))
			{
				return "quest needed";
			}
		}
		for (String v : w.varps)
		{
			int[] t = terms(v);
			if (t == null || !holds(kit.facts.varp(t[0]), t[1], t[2]))
			{
				locked = "locked";
			}
		}
		return locked;
	}

	/** "4070=0" as number, sign and value; null for what we cannot read, which then does not hold. */
	static int[] terms(String s)
	{
		for (char op : new char[]{'=', '<', '>', '&'})
		{
			int at = s.indexOf(op);
			if (at > 0)
			{
				try
				{
					return new int[]{Integer.parseInt(s.substring(0, at).trim()), op, Integer.parseInt(s.substring(at + 1).trim())};
				}
				catch (NumberFormatException e)
				{
					return null;
				}
			}
		}
		return null;
	}

	/** As Shortest Path reads them (VarRequirement). A waiting time, its '@', is not among the teleports of items and spells. */
	static boolean holds(int now, int op, int value)
	{
		switch (op)
		{
			case '=':
				return now == value;
			case '<':
				return now < value;
			case '>':
				return now > value;
			case '&':
				return (now & value) > 0;
			default:
				return false;
		}
	}

	private void rune(Plan p, Teleports.Rune r, int n, Map<Integer, Integer> twice)
	{
		Have have = p.after;
		if (r == null)
		{
			p.unsure = true;
			return;
		}
		if (any(have.worn, r.staffs) || any(have.worn, r.held))
		{
			return;
		}
		int need = n;
		for (int id : r.ids)
		{
			int k = Math.min(need, twice.getOrDefault(id, 0));
			if (k > 0)
			{
				twice.merge(id, -k, Integer::sum);
				need -= k;
			}
		}
		need = spend(have.bag, r.ids, need, twice, null);
		if (need == 0)
		{
			return;
		}
		if (any(have.bag, r.staffs) || any(have.bag, r.held))
		{
			p.wield = true;
			return;
		}
		String what = runes(need, r);
		if (have.bank == null)
		{
			p.missing.add(what);
			return;
		}
		int there = 0;
		for (int id : r.ids)
		{
			there += Math.max(0, have.bank.getOrDefault(id, 0));
		}
		int staff = there >= need ? -1 : first(have.bank, r.staffs);
		if (staff >= 0)
		{
			// Not enough runes, but a staff that stands for them.
			have.out(staff, 1);
			p.takes.merge(staff, 1, Integer::sum);
			p.wield = true;
			return;
		}
		need = spend(have.bank, r.ids, need, twice, p.takes);
		if (need > 0)
		{
			p.missing.add(runes(need, r));
		}
	}

	private static String runes(int n, Teleports.Rune r)
	{
		return n + " " + r.name.toLowerCase(Locale.ENGLISH) + (n > 1 ? "s" : "");
	}

	/** Takes runes out of a pile, the plain rune first. @return how many are still needed */
	private static int spend(Map<Integer, Integer> pile, int[] ids, int need, Map<Integer, Integer> twice, Map<Integer, Integer> takes)
	{
		for (int i = 0; i < ids.length && need > 0; i++)
		{
			int k = Math.min(need, pile.getOrDefault(ids[i], 0));
			if (k <= 0)
			{
				continue;
			}
			pile.merge(ids[i], -k, Integer::sum);
			need -= k;
			if (i > 0)
			{
				twice.merge(ids[i], k, Integer::sum);
			}
			if (takes != null)
			{
				takes.merge(ids[i], k, Integer::sum);
			}
		}
		return need;
	}

	private void item(Plan p, Teleports.Part part)
	{
		Have have = p.after;
		int[] ids = part.ids;
		String name = name(ids, p.way);
		boolean with = any(have.bag, ids) || any(have.worn, ids);
		if (!p.way.used || part.vague || p.way.charge > 0)
		{
			if (!with)
			{
				int id = have.bank == null ? -1 : first(have.bank, ids);
				if (id < 0)
				{
					p.missing.add(name);
					return;
				}
				have.out(id, 1);
				p.takes.merge(id, 1, Integer::sum);
			}
			if (p.way.charge > 0)
			{
				// The game says how many charges it has.
				int used = have.spent.merge(BOOK - p.way.charge, 1, Integer::sum);
				p.left = kit.facts.varbit(p.way.charge) - used + 1;
				if (p.left <= 0 && !p.later)
				{
					p.missing.add("charge");
				}
				return;
			}
			// The second teleport with an item whose charges nobody can count: it may be empty by then.
			if (p.way.used && !have.touched.add(key(ids)))
			{
				p.charges = true;
			}
			return;
		}
		int need = use(have.worn, have, ids, part.n);
		need = use(have.bag, have, ids, need);
		while (need > 0 && have.bank != null)
		{
			// The smallest item that is enough for this teleport and for the later ones with the same item, else the one with the most charges.
			int want = need + Math.max(0, later.getOrDefault(key(ids), 0));
			int best = -1;
			for (int id : ids)
			{
				if (have.bank.getOrDefault(id, 0) <= 0)
				{
					continue;
				}
				int now = data.uses(id);
				int old = best < 0 ? 0 : data.uses(best);
				if (best < 0 || (old < want ? now > old : now >= want && now < old))
				{
					best = id;
				}
			}
			if (best < 0)
			{
				break;
			}
			int n = data.uses(best) > 1 ? 1 : Math.min(need, have.bank.get(best));
			have.out(best, n);
			p.takes.merge(best, n, Integer::sum);
			need = use(have.bag, have, new int[]{best}, need);
		}
		if (need > 0)
		{
			p.missing.add(need > 1 ? need + " x " + name : name);
		}
	}

	/** Uses charges of the items in a pile, of those with the fewest first. @return how many teleports are still not paid for */
	private int use(Map<Integer, Integer> pile, Have have, int[] ids, int need)
	{
		Integer[] order = Arrays.stream(ids).boxed().toArray(Integer[]::new);
		Arrays.sort(order, (a, b) -> Integer.compare(data.uses(a), data.uses(b)));
		// What is worn and what is carried are two piles with one book of used charges: an id is never in both at once in a way that matters here.
		for (int id : order)
		{
			if (need == 0)
			{
				break;
			}
			int units = Math.max(0, pile.getOrDefault(id, 0)) * data.uses(id) - (pile == have.bag ? have.spent.getOrDefault(id, 0) : have.spent.getOrDefault(-id, 0));
			int k = Math.min(need, Math.max(0, units));
			if (k > 0)
			{
				have.spent.merge(pile == have.bag ? id : -id, k, Integer::sum);
				need -= k;
			}
		}
		return need;
	}

	private String name(int[] ids, Teleports.Way w)
	{
		for (int id : ids)
		{
			String n = data.item(id);
			if (n != null)
			{
				return n;
			}
		}
		int colon = w.name.indexOf(':');
		return colon < 0 ? w.name : w.name.substring(0, colon);
	}

	private static String key(int[] ids)
	{
		int[] sorted = ids.clone();
		Arrays.sort(sorted);
		return Arrays.toString(sorted);
	}

	private static boolean any(Map<Integer, Integer> items, int[] ids)
	{
		return first(items, ids) >= 0;
	}

	/** The first of these items that is there, or -1. */
	private static int first(Map<Integer, Integer> items, int[] ids)
	{
		if (items != null && ids != null)
		{
			for (int id : ids)
			{
				if (items.getOrDefault(id, 0) > 0)
				{
					return id;
				}
			}
		}
		return -1;
	}
}
