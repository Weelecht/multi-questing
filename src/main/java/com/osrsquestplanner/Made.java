package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntFunction;

/**
 * What the player has made already. A step of a quest that makes something (Guide.Step.makes) is behind the player when the thing is
 * there: carried, worn, or in the bank as it was last seen. Then nothing asks for its materials any more: not that step, not the steps
 * before it, not the plan's bank lists, and nothing is bought for it. A half product counts through what it became: with the platebody
 * the tabard was made too. Two steps that make the same thing each need their own, counted in order.
 *
 * Only the making step itself is proven so, never another one: the thing may come from elsewhere. A step that makes several things is
 * behind the player only when all of them are there. No RuneLite in here.
 */
final class Made
{
	/** For a look without a route: nothing is made. */
	static final Made NONE = new Made(null, Collections.emptyMap(), null);
	private static final Map<Route, Map<String, Guide.Quest>> QUESTS = new WeakHashMap<>();
	/**
	 * For each route, the making steps whose products were there at some look, as "quest#step". What was made once stays made when the
	 * thing is used up or handed in later: see was(Line). Not kept when the client closes.
	 */
	private static final Map<Route, Set<String>> ONCE = new WeakHashMap<>();

	/** One material that is used up, and the number of the step that used it. */
	private static final class Spent
	{
		final int step;
		final Guide.Item item;

		Spent(int step, Guide.Item item)
		{
			this.step = step;
			this.item = item;
		}
	}

	/** One quest as the game shows it now. */
	private static final class Seen
	{
		/** The numbers of the steps whose products are all there. */
		final Set<Integer> proven = new HashSet<>();
		final List<Spent> spent = new ArrayList<>();
		/** The ids of everything that a step of the quest makes. */
		final Set<Integer> products = new HashSet<>();

		/** How many of a thing went into what is made, at this step or a later one. */
		int spent(int[] ids, int from)
		{
			int n = 0;
			for (Spent s : spent)
			{
				if (s.step >= from && Needs.overlap(s.item.ids, ids))
				{
					n = Bag.plus(n, s.item.quantity);
				}
			}
			return n;
		}

		boolean product(int[] ids)
		{
			for (int id : ids)
			{
				if (products.contains(id))
				{
					return true;
				}
			}
			return false;
		}
	}

	private static final Seen NOTHING = new Seen();

	private final Route route;
	private final Map<String, Guide.Quest> byName;
	/** How many of these the player has, wherever they are: carried, worn, as notes, and in the bank as it was last seen. */
	private final ToIntFunction<int[]> have;
	private final Map<Guide.Quest, Seen> seen = new IdentityHashMap<>();
	private final Set<String> once;

	private Made(Route route, Map<String, Guide.Quest> byName, ToIntFunction<int[]> have)
	{
		this(route, byName, have, Collections.emptySet());
	}

	private Made(Route route, Map<String, Guide.Quest> byName, ToIntFunction<int[]> have, Set<String> once)
	{
		this.route = route;
		this.byName = byName;
		this.have = have;
		this.once = once;
	}

	/** One look at what the player has. It is asked for each list that is shown, so it only works out the quests it is asked about. */
	static Made of(Route r, Needs.Have have)
	{
		return have == null ? NONE : owning(r, have::owned);
	}

	/** As of(Route, Have), for anything that can say how many of a thing the player owns. */
	static Made owning(Route r, ToIntFunction<int[]> have)
	{
		if (r == null || have == null)
		{
			return NONE;
		}
		Map<String, Guide.Quest> quests;
		Set<String> once;
		synchronized (QUESTS)
		{
			quests = QUESTS.computeIfAbsent(r, Made::questsOf);
			once = ONCE.computeIfAbsent(r, k -> ConcurrentHashMap.newKeySet());
		}
		return new Made(r, quests, have, once);
	}

	private static Map<String, Guide.Quest> questsOf(Route r)
	{
		Map<String, Guide.Quest> out = new HashMap<>();
		for (Line l : r.lines)
		{
			if (l.kind == Line.Kind.STEP && l.quest != null)
			{
				out.putIfAbsent(l.title, l.quest);
			}
		}
		return out;
	}

	private Seen seen(Guide.Quest q)
	{
		if (q == null || have == null || q.all() == null)
		{
			return NOTHING;
		}
		Seen s = seen.get(q);
		if (s == null)
		{
			s = look(q);
			seen.put(q, s);
			for (int n : s.proven)
			{
				once.add(q.name + "#" + n);
			}
		}
		return s;
	}

	private Seen look(Guide.Quest q)
	{
		List<Guide.Step> makers = new ArrayList<>();
		for (Guide.Step s : q.all())
		{
			if (s.makes != null && !s.makes.isEmpty())
			{
				makers.add(s);
			}
		}
		if (makers.isEmpty())
		{
			return NOTHING;
		}
		Seen out = new Seen();
		Map<Guide.Product, Boolean> known = new IdentityHashMap<>();
		Set<Guide.Product> path = Collections.newSetFromMap(new IdentityHashMap<>());
		for (Guide.Step s : makers)
		{
			boolean all = true;
			for (Guide.Product m : s.makes)
			{
				for (int id : m.ids)
				{
					out.products.add(id);
				}
				all &= there(m, makers, known, path);
			}
			if (all)
			{
				out.proven.add(s.n);
				for (Guide.Product m : s.makes)
				{
					for (Guide.Item f : m.from)
					{
						// The step after may name the material once more for this same use: see Guide.Item.until.
						out.spent.add(new Spent(Math.max(s.n, f.until), f));
					}
				}
			}
		}
		return out;
	}

	/**
	 * Whether what this step makes was made for certain: enough of it is there, or went into something else that is there. A step
	 * before it that makes the same thing takes its share first.
	 */
	private boolean there(Guide.Product m, List<Guide.Step> makers, Map<Guide.Product, Boolean> known, Set<Guide.Product> path)
	{
		Boolean old = known.get(m);
		if (old != null)
		{
			return old;
		}
		if (m.ids.length == 0 || !path.add(m))
		{
			return false;
		}
		long units = have.applyAsInt(m.ids);
		long need = 0;
		boolean passed = false;
		for (Guide.Step s : makers)
		{
			for (Guide.Product o : s.makes)
			{
				if (o == m)
				{
					passed = true;
					need += m.quantity;
					continue;
				}
				if (Needs.overlap(o.ids, m.ids))
				{
					need += passed ? 0 : o.quantity;
					continue;
				}
				for (Guide.Item f : o.from)
				{
					if (Needs.overlap(f.ids, m.ids) && there(o, makers, known, path))
					{
						units += f.quantity;
					}
				}
			}
		}
		path.remove(m);
		boolean is = units >= need;
		known.put(m, is);
		return is;
	}

	/** Whether this line is a step that makes something, and all that it makes is there. */
	boolean proven(Line l)
	{
		return l != null && l.kind == Line.Kind.STEP && l.step != null && l.quest != null && seen(l.quest).proven.contains(l.step.n);
	}

	/**
	 * Whether what this step makes is there, or was there at an earlier look at this route: made once, it may be used up or handed in
	 * since. For a list that also names steps behind the player, so that their materials do not come back.
	 */
	boolean was(Line l)
	{
		return l != null && l.kind == Line.Kind.STEP && l.step != null && l.quest != null && (proven(l) || once.contains(l.quest.name + "#" + l.step.n));
	}

	/**
	 * Whether this is something to get that went into what is made already: then there is nothing to buy or fetch. Only for a pickup
	 * that names its quests, and counted in the order of the route: of two pickups of red dye, one made helm takes off the first.
	 */
	boolean needless(Line l)
	{
		if (route == null || l == null || l.kind != Line.Kind.PICKUP || l.ids.length == 0 || l.quests.isEmpty())
		{
			return false;
		}
		int gone = 0;
		for (String q : l.quests)
		{
			gone = Bag.plus(gone, spent(q, l.ids));
		}
		if (gone <= 0)
		{
			return false;
		}
		int asked = 0;
		for (Line o : route.lines)
		{
			if (o.kind == Line.Kind.PICKUP && Needs.overlap(o.ids, l.ids) && !Collections.disjoint(o.quests, l.quests))
			{
				asked = Bag.plus(asked, Math.max(1, o.quantity));
			}
			if (o == l)
			{
				break;
			}
		}
		return gone >= asked;
	}

	/**
	 * Whether the player has one of these as something that a quest of the route makes: then it stands for the materials that the route
	 * names, and it is not to put away while the quest still wants it.
	 */
	boolean product(String quest, int[] ids)
	{
		return quest != null && ids.length > 0 && have != null && seen(byName.get(quest)).product(ids) && have.applyAsInt(ids) > 0;
	}

	/**
	 * How many of a thing the player has, counting those that a step of this quest has turned into something else that is there: three
	 * goblin mails are three, dyed or not. Carried, worn, as notes, and in the bank as it was last seen.
	 */
	int withForms(String quest, int[] ids)
	{
		if (have == null || ids.length == 0)
		{
			return 0;
		}
		return (int) Math.min(Integer.MAX_VALUE, forms(quest == null ? null : byName.get(quest), ids, 0));
	}

	private long forms(Guide.Quest q, int[] ids, int depth)
	{
		long n = have.applyAsInt(ids);
		if (q == null || q.all() == null || depth > 4)
		{
			return n;
		}
		for (Guide.Step s : q.all())
		{
			if (s.makes == null)
			{
				continue;
			}
			for (Guide.Product m : s.makes)
			{
				if (m.ids.length == 0 || Needs.overlap(m.ids, ids))
				{
					continue;
				}
				for (Guide.Item f : m.from)
				{
					if (Needs.overlap(f.ids, ids))
					{
						n += forms(q, m.ids, depth + 1) / Math.max(1, m.quantity) * f.quantity;
					}
				}
			}
		}
		return n;
	}

	/** How many of a thing a quest has used up in what is made already: for the plan's own lists, which count for the whole quest. */
	int spent(String quest, int[] ids)
	{
		return quest == null || ids.length == 0 ? 0 : seen(byName.get(quest)).spent(ids, Integer.MIN_VALUE);
	}

	/** What a line's step still asks for. */
	List<Guide.Item> items(Line l)
	{
		return items(l, false);
	}

	/**
	 * What a line's step still asks for: its items without the materials of what is made already, at this step or a later one. A thing
	 * that the quest makes or wants worn, and that the player has, is from then on to bring like anything else, also out of the bank; so
	 * is a half product for the step that goes on with it. over: this step is ticked, so whatever it made is behind the player.
	 */
	List<Guide.Item> items(Line l, boolean over)
	{
		if (l == null || l.step == null)
		{
			return Collections.emptyList();
		}
		Guide.Step s = l.step;
		List<Guide.Product> makes = s.makes == null ? Collections.emptyList() : s.makes;
		Seen k = seen(l.quest);
		if (have == null)
		{
			return s.items;
		}
		List<Guide.Item> out = new ArrayList<>(s.items.size());
		for (Guide.Item x : s.items)
		{
			int gone = k.spent(x.ids, s.n);
			if (over)
			{
				for (Guide.Product m : makes)
				{
					for (Guide.Item f : m.from)
					{
						gone = Needs.overlap(f.ids, x.ids) ? Math.max(gone, f.quantity) : gone;
					}
				}
			}
			if (gone > 0 && gone >= x.quantity)
			{
				continue;
			}
			Guide.Item y = gone > 0 ? copy(x, x.quantity - gone, x.here, x.wear) : x;
			if (y.here && y.ids.length > 0 && (y.set != null || y.wear || k.product(y.ids)) && have.applyAsInt(y.ids) > 0)
			{
				y = copy(y, y.quantity, false, y.wear);
			}
			out.add(y);
		}
		if (!over && !k.proven.contains(s.n))
		{
			for (Guide.Product m : makes)
			{
				for (Guide.Item f : m.from)
				{
					if (f.ids.length > 0 && k.product(f.ids) && have.applyAsInt(f.ids) > 0 && out.stream().noneMatch(o -> Needs.overlap(o.ids, f.ids)))
					{
						out.add(copy(f, f.quantity, false, false));
					}
				}
			}
		}
		return out;
	}

	/** The same thing named at two steps of one part: the larger amount, and worn when one of them wants it worn. */
	static Guide.Item merge(Guide.Item a, Guide.Item b)
	{
		Guide.Item base = a.quantity >= b.quantity ? a : b;
		Guide.Item other = base == a ? b : a;
		boolean wear = a.wear || b.wear;
		String set = base.set != null ? base.set : other.set;
		if (base.wear == wear && Objects.equals(base.set, set))
		{
			return base;
		}
		Guide.Item out = copy(base, base.quantity, base.here, wear);
		out.set = set;
		return out;
	}

	private static Guide.Item copy(Guide.Item x, int quantity, boolean here, boolean wear)
	{
		Guide.Item y = new Guide.Item();
		y.name = x.name;
		y.quantity = quantity;
		y.ids = x.ids;
		y.maybe = x.maybe;
		y.here = here;
		y.wear = wear;
		y.set = x.set;
		y.until = x.until;
		return y;
	}
}
