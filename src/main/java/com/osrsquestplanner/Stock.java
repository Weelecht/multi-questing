package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

/**
 * One answer for every thing the player has, in the pack, worn or in the bank as it was last seen: when the route next uses it, how many
 * steps away that is, whether it is used up there, and so whether it is needed now, before the next bank, later, or not again.
 * What is needed before the next bank is Needs' answer and nobody else's (with the coins and the teleport items of BankList): this class
 * only looks further, to the end of the route, through the same things that Needs asks each line for (Needs.asks). From that follows
 * what can go into the bank now, and with Room whether the pack has the places that the coming steps fill.
 * Nothing is assumed: a thing the route never names is the player's own and is never called useless. No RuneLite in here.
 */
final class Stock
{
	/** Up to so many steps away a use is "next". */
	static final int NEAR_STEPS = 5;
	/** How many stops behind the next bank the one next use of a tool may lie for the tool to stay with the player. The planner's number. */
	static final int KEEP_STOPS = 15;
	/** So many of the things that lie in the bank for later are listed. */
	static final int MOST_BANKED = 40;

	enum Kind
	{
		/** Used at this stop. */
		NOW,
		/** Used before the next bank. */
		SOON,
		/** A tool, a weapon or a teleport item that the route uses again and again, or a quest's own key item: it stays with the player. */
		KEEP,
		/** Next used after a bank: it can go into the bank until then. */
		LATER,
		/** The route named it, and nothing that is still open does. */
		DONE,
		/** The route never names it: the player's own. */
		OWN
	}

	enum Where
	{
		WORN, WITH, NOTES, BANK, MISSING, UNSEEN,
		/** Not with the player, and a quest hands it out before it is used. */
		GIVEN
	}

	/** What the player has, by the number of the item. A note counts under the item's own number, apart from the items themselves. */
	static final class Held
	{
		final Map<Integer, Integer> pack;
		final Map<Integer, Integer> notes;
		final Map<Integer, Integer> worn;
		/** Null: the bank was never seen. */
		final Map<Integer, Integer> bank;
		/** Free places of the pack, or -1 when not known. */
		final int free;
		/** Whether an item stacks: then it takes one place however many there are. */
		IntPredicate stacks = id -> false;
		/** The game's name of an item, or null. */
		IntFunction<String> names = id -> null;

		Held(Map<Integer, Integer> pack, Map<Integer, Integer> notes, Map<Integer, Integer> worn, Map<Integer, Integer> bank, int free)
		{
			this.pack = pack;
			this.notes = notes;
			this.worn = worn;
			this.bank = bank;
			this.free = free;
		}

		boolean stack(int[] ids)
		{
			return ids.length > 0 && stacks.test(ids[0]);
		}

		/** The same things as Needs counts them: carried is the pack and what is worn; owned adds the notes and the bank. */
		Needs.Have have()
		{
			return new Needs.Have()
			{
				@Override
				public int carried(int[] ids)
				{
					return Bag.plus(count(pack, ids), count(worn, ids));
				}

				@Override
				public int owned(int[] ids)
				{
					return Bag.plus(Bag.plus(carried(ids), count(notes, ids)), bank == null ? 0 : count(bank, ids));
				}

				@Override
				public boolean bankSeen()
				{
					return bank != null;
				}
			};
		}
	}

	static int count(Map<Integer, Integer> items, int[] ids)
	{
		long n = 0;
		for (int id : ids)
		{
			n += items.getOrDefault(id, 0);
		}
		return (int) Math.min(n, Integer.MAX_VALUE);
	}

	/** One place of the route that names a thing. */
	static final class Use
	{
		/** The lines it covers: from line up to end, not included. One line for a step; a stretch for what a bank list or a quest keeps. */
		final int line;
		final int end;
		final String name;
		final int[] ids;
		final int quantity;
		/** What it is for: the quest, "to make ...", the teleport. */
		final String what;
		/** Used up or handed in there. */
		boolean spent;
		/** A tool there: it stays. */
		boolean tool;
		/** A teleport or the staff of a fairy ring. */
		boolean travel;
		/** The quest hands the thing out and does not say that it is gone: it may ask for it at any step up to its last. */
		boolean vague;
		/** The route gets more of it here: it counts on what the player has, but nothing is done with it. */
		boolean fetch;
		/** From the list of a bank visit: for a whole stop or more, where a step says it more exactly. */
		boolean plan;
		/** The quest hands it out there, or it is needed only in some cases: a reason to keep it, never one to fetch it. */
		boolean loose;

		Use(int line, int end, String name, int[] ids, int quantity, String what)
		{
			this.line = line;
			this.end = Math.max(line + 1, end);
			this.name = name;
			this.ids = ids;
			this.quantity = Math.max(1, quantity);
			this.what = what == null ? "" : what;
		}
	}

	/** Everything a route names, by the number of the item. Made once for a route: nothing in it depends on the game. */
	static final class Index
	{
		final Route route;
		final RoomTable table;
		private final Teleports tele;
		private final Map<Integer, List<Use>> byId = new HashMap<>();
		private final Set<Integer> named = new HashSet<>();
		/** From the number of an item to the lines at which a quest hands it out or has it picked up. */
		private final Map<Integer, List<Integer>> gives = new HashMap<>();
		private final Map<Integer, String> names = new HashMap<>();
		/** What the plan takes along as food somewhere on the route: it fills the places that are left, and gives way to everything else. */
		private final Set<Integer> food = new HashSet<>();

		private Index(Route route, RoomTable table, Teleports tele)
		{
			this.route = route;
			this.table = table == null ? RoomTable.NONE : table;
			this.tele = tele;
		}

		private static final class Given
		{
			final String quest;
			final String name;
			final int[] ids;
			int last;
			boolean gone;

			Given(String quest, String name, int[] ids, int last)
			{
				this.quest = quest;
				this.name = name;
				this.ids = ids;
				this.last = last;
			}
		}

		/** Whether the plan carries this as food. */
		boolean food(int[] ids)
		{
			for (int id : ids)
			{
				if (food.contains(id))
				{
					return true;
				}
			}
			return false;
		}

		static Index of(Route r, RoomTable table, Teleports tele)
		{
			Index x = new Index(r, table, tele);
			int size = r.lines.size();
			Map<Integer, Integer> stopOf = new HashMap<>();
			for (int s = 0; s < r.file.stops.size(); s++)
			{
				stopOf.put(r.file.stops.get(s).n, s);
			}
			Map<String, List<Integer>> steps = new HashMap<>();
			for (int i = 0; i < size; i++)
			{
				Line l = r.lines.get(i);
				if (l.kind == Line.Kind.STEP)
				{
					steps.computeIfAbsent(l.title, k -> new ArrayList<>()).add(i);
				}
			}
			List<Given> given = new ArrayList<>();
			for (int i = 0; i < size; i++)
			{
				Line l = r.lines.get(i);
				List<RoomTable.Event> events = l.kind == Line.Kind.STEP && l.step != null ? x.table.events(l.title, l.step.n) : Collections.emptyList();
				for (Needs.Ask a : Needs.asks(r, i))
				{
					if (a.ids.length == 0 || coins(a.ids))
					{
						continue;
					}
					Use u = new Use(i, i + 1, a.name, a.ids, a.quantity, a.why);
					u.tool = a.tool;
					u.spent = a.spent;
					u.loose = a.here || a.maybe;
					for (RoomTable.Event e : events)
					{
						u.spent |= e.places < 0 && !e.least && Needs.overlap(e.ids, a.ids);
					}
					x.add(u);
					if (l.kind != Line.Kind.STEP)
					{
						continue;
					}
					Given g = find(given, l.title, a.ids);
					if (g == null && a.here)
					{
						g = new Given(l.title, a.name, a.ids, i);
						given.add(g);
						x.gives(a.ids, i);
					}
					if (g != null)
					{
						g.last = i;
						g.gone |= u.spent;
					}
				}
				for (RoomTable.Event e : events)
				{
					for (int id : e.ids)
					{
						x.named.add(id);
						x.names.putIfAbsent(id, e.item);
					}
					// What a step has picked up or hands out that its own list does not name.
					if (e.places > 0 && e.ids.length > 0 && !coins(e.ids) && find(given, l.title, e.ids) == null)
					{
						given.add(new Given(l.title, e.item, e.ids, i));
						x.gives(e.ids, i);
					}
				}
				// What a step makes is the quest's own thing as well: a later step can use it without naming it.
				if (l.kind == Line.Kind.STEP && l.step != null && l.step.makes != null)
				{
					for (Guide.Product p : l.step.makes)
					{
						if (p.ids != null && p.ids.length > 0 && !coins(p.ids) && find(given, l.title, p.ids) == null)
						{
							given.add(new Given(l.title, p.name, p.ids, i));
							x.gives(p.ids, i);
						}
					}
				}
				if (l.kind == Line.Kind.PICKUP && l.ids.length > 0 && !coins(l.ids))
				{
					Use u = new Use(i, i + 1, l.item, l.ids, l.toCarry(), "the route gets more here");
					u.fetch = true;
					x.add(u);
				}
				if (l.kind == Line.Kind.BANK && l.bank != null)
				{
					for (BankVisit.Item it : l.bank.put)
					{
						x.name(it.item, it.ids);
					}
					for (BankVisit.Item it : l.bank.box ? Collections.<BankVisit.Item>emptyList() : l.bank.take)
					{
						if (it.ids.length == 0 || coins(it.ids))
						{
							continue;
						}
						if (it.food)
						{
							for (int id : it.ids)
							{
								x.food.add(id);
							}
						}
						Integer first = it.stop > 0 ? stopOf.get(it.stop) : null;
						Integer last = first == null ? null : stopOf.get(Math.max(it.stop, it.until));
						int a = first == null ? i + 1 : Math.max(i + 1, r.firstLine(first));
						// whole: there may be more uses than the plan names, up to the next bank visit and no further.
						int b = it.whole || first == null ? nextBank(r, i) : r.endLine(last == null ? first : last);
						String what = it.quest != null && !it.quest.isEmpty() ? it.quest : it.make != null && !it.make.isEmpty() ? "to make " + it.make : it.teleport ? "teleports" : "the plan's list";
						Use u = new Use(Math.min(a, size - 1), b, it.item, it.ids, it.quantity, what);
						u.plan = true;
						u.tool = it.whole || it.until > it.stop;
						u.travel = it.teleport;
						u.spent = it.make != null && !it.make.isEmpty();
						x.add(u);
					}
				}
			}
			// A thing that a quest hands out stays with the player while that quest has steps left, unless it is known to be gone.
			for (Given g : given)
			{
				List<Integer> lines = steps.get(g.quest);
				if (g.gone || lines == null)
				{
					continue;
				}
				for (int line : lines)
				{
					if (line > g.last)
					{
						Use u = new Use(line, lines.get(lines.size() - 1) + 1, g.name, g.ids, 1, g.quest);
						u.vague = true;
						x.add(u);
						break;
					}
				}
			}
			// What the route gets for a quest that never names it: that quest may still ask for it.
			for (int i = 0; i < size; i++)
			{
				Line l = r.lines.get(i);
				if (l.kind != Line.Kind.PICKUP || l.ids.length == 0 || coins(l.ids))
				{
					continue;
				}
				for (String q : l.quests)
				{
					List<Integer> lines = steps.get(q);
					if (lines == null || x.names(l.ids, q))
					{
						continue;
					}
					for (int line : lines)
					{
						if (line > i)
						{
							Use u = new Use(line, lines.get(lines.size() - 1) + 1, l.item, l.ids, l.toCarry(), q);
							u.vague = true;
							x.add(u);
							break;
						}
					}
				}
			}
			for (int s = 0; s < r.file.stops.size(); s++)
			{
				RouteFile.Stop stop = r.file.stops.get(s);
				int first = r.firstLine(s);
				if (first >= size || r.endLine(s) <= first)
				{
					continue;
				}
				if (stop.staff != null)
				{
					Use u = new Use(first, r.endLine(s), "Dramen or lunar staff", Staff.IDS, 1, Staff.DOOR.equals(stop.staff.why) ? "the door to Zanaris" : "a fairy ring");
					u.tool = true;
					u.travel = true;
					x.add(u);
				}
				if (tele == null || stop.travel == null || stop.travel.isEmpty() || r.lines.get(first).kind != Line.Kind.TRAVEL)
				{
					continue;
				}
				for (Teleports.Way w : tele.ways(stop.travel))
				{
					for (Teleports.Part p : w.parts)
					{
						Teleports.Rune rune = p.rune == null ? null : tele.rune(p.rune);
						int[] ids = rune == null ? p.ids : join(rune.ids, rune.staffs, rune.held);
						if (ids == null || ids.length == 0 || coins(ids))
						{
							continue;
						}
						String name = rune != null && rune.name != null ? rune.name : tele.item(ids[0]);
						Use u = new Use(first, first + 1, name == null ? "Teleport item" : name, ids, p.n, stop.travel);
						u.travel = true;
						u.spent = rune != null;
						x.add(u);
					}
				}
			}
			x.byId.values().forEach(list -> list.sort((a, b) -> Integer.compare(a.line, b.line)));
			return x;
		}

		private static int[] join(int[]... parts)
		{
			int n = 0;
			for (int[] p : parts)
			{
				n += p == null ? 0 : p.length;
			}
			int[] out = new int[n];
			int at = 0;
			for (int[] p : parts)
			{
				if (p != null)
				{
					System.arraycopy(p, 0, out, at, p.length);
					at += p.length;
				}
			}
			return out;
		}

		private static int nextBank(Route r, int from)
		{
			for (int i = from + 1; i < r.lines.size(); i++)
			{
				if (r.lines.get(i).kind == Line.Kind.BANK && !r.lines.get(i).bank.box)
				{
					return i;
				}
			}
			return r.lines.size();
		}

		/** Whether a quest that used this before this line still has open steps from here on. */
		boolean quest(Tracker t, int[] ids, int from)
		{
			Set<String> used = new HashSet<>();
			for (int id : ids)
			{
				for (Use u : byId.getOrDefault(id, Collections.emptyList()))
				{
					if (u.line < from && !u.fetch && !u.spent && t.route.lines.get(u.line).kind == Line.Kind.STEP)
					{
						used.add(t.route.lines.get(u.line).title);
					}
				}
			}
			for (int i = Math.max(0, from); !used.isEmpty() && i < t.route.lines.size(); i++)
			{
				Line l = t.route.lines.get(i);
				if (l.kind == Line.Kind.STEP && t.tick(i) == Tracker.Tick.OPEN && used.contains(l.title))
				{
					return true;
				}
			}
			return false;
		}

		private static Given find(List<Given> given, String quest, int[] ids)
		{
			for (Given g : given)
			{
				if (g.quest.equals(quest) && Needs.overlap(g.ids, ids))
				{
					return g;
				}
			}
			return null;
		}

		private void gives(int[] ids, int line)
		{
			for (int id : ids)
			{
				gives.computeIfAbsent(id, k -> new ArrayList<>()).add(line);
			}
		}

		/** The number of the stop at which a quest hands one of these out, at a line from a up to b that is still open; 0 when none does. */
		int handed(Tracker t, int[] ids, int a, int b)
		{
			for (int id : ids)
			{
				for (int line : gives.getOrDefault(id, Collections.emptyList()))
				{
					if (line >= a && line <= b && t.tick(line) == Tracker.Tick.OPEN)
					{
						return route.file.stops.get(route.lines.get(line).stop).n;
					}
				}
			}
			return 0;
		}

		private void name(String name, int[] ids)
		{
			for (int id : ids)
			{
				named.add(id);
				names.putIfAbsent(id, name);
			}
		}

		private void add(Use u)
		{
			name(u.name, u.ids);
			for (int id : u.ids)
			{
				byId.computeIfAbsent(id, k -> new ArrayList<>()).add(u);
			}
		}

		/** Whether a step of this quest names one of these items. */
		private boolean names(int[] ids, String quest)
		{
			for (int id : ids)
			{
				for (Use u : byId.getOrDefault(id, Collections.emptyList()))
				{
					if (!u.fetch && u.what.equals(quest))
					{
						return true;
					}
				}
			}
			return false;
		}

		/** The first line of this use, from the line from on, that is still open; -1 when it lies behind the player. */
		int at(Tracker t, Use u, int from)
		{
			for (int i = Math.max(u.line, from); i < u.end && i < route.lines.size(); i++)
			{
				if (t.tick(i) == Tracker.Tick.OPEN)
				{
					return i;
				}
			}
			return -1;
		}

		/** The uses of this item that are still to come, the nearest first; of two at one line the step before the list of a bank visit. */
		List<Use> ahead(Tracker t, int id, int from)
		{
			List<Use> all = byId.get(id);
			if (all == null)
			{
				return Collections.emptyList();
			}
			List<Use> out = new ArrayList<>();
			Map<Use, Integer> at = new HashMap<>();
			for (Use u : all)
			{
				int line = u.end > from ? at(t, u, from) : -1;
				if (line >= 0)
				{
					out.add(u);
					at.put(u, line);
				}
			}
			out.sort((a, b) -> !at.get(a).equals(at.get(b)) ? Integer.compare(at.get(a), at.get(b)) : Boolean.compare(a.plan || a.vague, b.plan || b.vague));
			return out;
		}

		/** Whether the route names this item anywhere, behind the player or ahead. */
		boolean named(int id)
		{
			return named.contains(id);
		}

		String name(int id)
		{
			String name = names.get(id);
			return name != null ? name : table.toolName(id);
		}

		/** The kind of tool this is, "travel" for a teleport item or a rune of one, or null. */
		String tool(int id)
		{
			String kind = table.tool(id);
			return kind != null ? kind : tele != null && tele.item(id) != null ? "travel" : id == Staff.DRAMEN || id == Staff.LUNAR ? "staff" : null;
		}
	}

	/** One thing, or several that do the same job. */
	static final class Row
	{
		final String name;
		final List<Integer> members = new ArrayList<>();
		Kind kind = Kind.OWN;
		Where where = Where.MISSING;
		int worn;
		int pack;
		int notes;
		int bank;
		/** How many are needed before the next bank; 0 when none. */
		int need;
		/** Of what is in the pack: how many can go into the bank now. */
		int put;
		boolean putNotes;
		boolean putWorn;
		/** Not known to the route: marked only when the player asks for that, and paler. */
		boolean pale;
		/** A tool that goes only because the places are needed. */
		boolean forRoom;
		/** In the bank and needed before the next bank, beyond what the list of things to take out names: how many more to take out. */
		int take;
		/** How many the steps before the next bank ask for in so many words: without what a quest hands out or needs only in some cases. */
		int firm;
		/** The next use, or null. */
		Use next;
		/** The line of that use, or -1. */
		int at = -1;
		/** How many open steps away it is. */
		int steps;
		/** The number of its stop. */
		int stop;
		/** How many different quests, things to make or teleports still use it. */
		int quests;
		/** The kind of tool it is, or null. */
		String tool;
		/** Places of the pack that putting it away frees. */
		int frees;
		/** For something missing: where the route gets it. */
		String note;
		String what = "";
		private boolean stack;

		Row(String name)
		{
			this.name = name;
		}

		boolean has(int[] ids)
		{
			for (int id : ids)
			{
				if (members.contains(id))
				{
					return true;
				}
			}
			return false;
		}

		int[] ids()
		{
			return members.stream().mapToInt(Integer::intValue).toArray();
		}

		/** With the player in any way. */
		boolean with()
		{
			return worn + pack + notes > 0;
		}

		/** Something of it is to put away at a bank. */
		boolean puts()
		{
			return put > 0 || putNotes || putWorn;
		}

		/** "40 Feather". */
		String label()
		{
			int n = with() ? worn + pack + notes : bank > 0 ? bank : need;
			return (n > 1 ? number(n) + " " : "") + name;
		}

		private String place()
		{
			return " (stop " + stop + (what.isEmpty() ? "" : ", " + what) + ")";
		}

		private static String steps(int n)
		{
			return n == 1 ? "1 step" : n + " steps";
		}

		/** When it is needed, in the words of the list. */
		String when()
		{
			switch (kind)
			{
				case NOW:
					return "Now" + (what.isEmpty() ? "" : " (" + what + ")");
				case SOON:
					return (steps <= NEAR_STEPS ? "Next: in " : "In ") + steps(steps) + place();
				case KEEP:
					if (next == null)
					{
						return "travel".equals(tool) ? "Keep: for teleports" : "Keep: a tool, no use named ahead";
					}
					return "Keep: " + (quests > 1 ? "used by " + quests + " more, " : "") + "next in " + steps(steps) + (quests > 1 ? "" : place());
				case LATER:
					return "Can be banked: next needed in " + steps(steps) + place();
				case DONE:
					return "Done with: not needed again";
				default:
					return "Not in the route";
			}
		}

		/** The same under a heading that says the first words already: "next needed in 9 steps (stop 5, Gamma)". */
		String brief()
		{
			String all = when();
			int colon = kind == Kind.KEEP || kind == Kind.LATER || kind == Kind.DONE ? all.indexOf(": ") : -1;
			return colon < 0 ? all : all.substring(colon + 2);
		}

		/** Where it is, with the amounts when they differ from what is needed. */
		String state()
		{
			int have = worn + pack;
			String s = where == Where.WORN ? "wearing" : where == Where.WITH ? "with you" : where == Where.NOTES ? "as notes" : where == Where.BANK ? "in bank" : where == Where.UNSEEN ? "bank not seen" : where == Where.GIVEN ? "from the quest" : "missing";
			if (need > 0 && have > need && (kind == Kind.NOW || kind == Kind.SOON))
			{
				return need + " of " + number(have) + " needed";
			}
			if (need > 0 && have < need && have > 0)
			{
				return have + " of " + need + " " + s;
			}
			return s;
		}

		/** "2 Bucket of milk (stop 33)". */
		String takeLabel()
		{
			return (take > 1 ? number(take) + " " : "") + name + (stop > 0 ? " (stop " + stop + ")" : "");
		}

		/** For the list of what goes into the bank: "30 Feather (keep 10)". */
		String putLabel()
		{
			int all = put + (putNotes ? notes : 0);
			String s = (all > 1 ? number(all) + " " : "") + name;
			if (put > 0 && put < pack)
			{
				s += " (keep " + (pack - put) + ")";
			}
			return s + (putNotes && put == 0 ? " (notes)" : "") + (putWorn && all == 0 ? " (worn)" : "") + (forRoom ? " (for room)" : "");
		}
	}

	static String number(int n)
	{
		return n >= 100000 ? n / 1000 + "k" : String.valueOf(n);
	}

	final List<Row> rows;
	final Room room;
	/** The player stands at a bank or has one open. */
	final boolean atBank;
	/** The number of the stop of the next bank, or 0. */
	final int bankStop;
	private String key;

	private Stock(List<Row> rows, Room room, boolean atBank, int bankStop)
	{
		this.rows = Collections.unmodifiableList(rows);
		this.room = room;
		this.atBank = atBank;
		this.bankStop = bankStop;
	}

	private static boolean coins(int[] ids)
	{
		for (int id : ids)
		{
			if (id == Needs.COINS)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * needs: Needs.of for the same line. takes: BankList's rows (coins, teleport items). atBank: the player stands at a bank or has one
	 * open. own: mark also what the route does not know. near: the name of the nearest bank, or null.
	 */
	static Stock of(Tracker t, Held h, Needs needs, List<BankList.Row> takes, Index x, Banks banks, boolean atBank, boolean own, String near)
	{
		Route r = t.route;
		int size = r.lines.size();
		int from = Math.max(0, Math.min(t.position(), size));
		BankStretch stretch = BankStretch.of(r, from, banks);
		// A tool whose next use is at most so many stops after the next bank stays with the player, as the planner keeps it (TOOL_NEAR there).
		int keepTo = stretch.bankStop >= 0 ? stretch.bankStop + KEEP_STOPS : Integer.MAX_VALUE;
		int end = from >= size ? size - 1 : Math.min(size - 1, stretch.end);
		int bankStop = from < size && stretch.bankStop >= 0 ? r.file.stops.get(stretch.bankStop).n : 0;
		int[] open = new int[size + 1];
		for (int i = 0; i < size; i++)
		{
			open[i + 1] = open[i] + (t.tick(i) == Tracker.Tick.OPEN ? 1 : 0);
		}
		int nowStop = from < size ? r.lines.get(from).stop : -1;

		Set<Integer> ids = new LinkedHashSet<>(h.worn.keySet());
		ids.addAll(h.pack.keySet());
		ids.addAll(h.notes.keySet());
		if (h.bank != null)
		{
			ids.addAll(h.bank.keySet());
		}
		Map<Object, Row> groups = new LinkedHashMap<>();
		Map<Row, List<Use>> coming = new HashMap<>();
		for (int id : ids)
		{
			if (id == Needs.COINS)
			{
				continue;
			}
			boolean with = h.worn.containsKey(id) || h.pack.containsKey(id) || h.notes.containsKey(id);
			List<Use> ahead = x.ahead(t, id, from);
			Use next = first(ahead);
			if (next == null && !with)
			{
				// In the bank, and nothing open asks for it: there is nothing to say.
				continue;
			}
			Object key = next != null ? next : (Object) Integer.valueOf(id);
			Row row = groups.get(key);
			if (row == null)
			{
				String own1 = h.names.apply(id);
				row = new Row(next == null ? own1 != null ? own1 : x.name(id) != null ? x.name(id) : "Item " + id : next.name);
				row.next = next;
				row.stack = h.stacks.test(id);
				groups.put(key, row);
				coming.put(row, ahead);
			}
			row.members.add(id);
			row.worn += h.worn.getOrDefault(id, 0);
			row.pack += h.pack.getOrDefault(id, 0);
			row.notes += h.notes.getOrDefault(id, 0);
			row.bank += h.bank == null ? 0 : h.bank.getOrDefault(id, 0);
		}
		List<Row> rows = new ArrayList<>();
		for (Row row : groups.values())
		{
			List<Use> ahead = coming.get(row);
			int id = row.members.get(0);
			// One kind of item under a wider name: the game's own name says more than "Pickaxe".
			String exact = row.members.size() == 1 ? h.names.apply(id) : null;
			Row named = exact == null || exact.equalsIgnoreCase(row.name) ? row : copy(row, exact);
			rows.add(named);
			classify(named, ahead, t, h, x, needs, takes, from, end, nowStop, open, own, keepTo);
		}
		// In the bank, needed before the next bank, and more of it than the list of things to take out asks for: a step that uses up
		// what a thing made before it has used up as well, or a need that the list knows under another name.
		for (Row row : rows)
		{
			int lacks = row.firm - row.worn - row.pack;
			// Not the runes and charges of teleports: the list of the bank has those, counted by the teleports themselves.
			if ((row.kind == Kind.NOW || row.kind == Kind.SOON) && row.bank > 0 && lacks > 0 && (row.next == null || !row.next.travel)
				&& takes.stream().noneMatch(b -> row.has(b.ids)) && row.members.stream().noneMatch(id -> "travel".equals(x.tool(id))))
			{
				int asked = 0;
				for (Needs.Row n : needs.rows)
				{
					asked += n.ids.length > 0 && row.has(n.ids) ? n.toTake() : 0;
				}
				row.take = Math.max(0, Math.min(row.bank, lacks) - asked);
			}
		}
		// What is needed before the next bank and that the player has nowhere.
		for (Needs.Row n : needs.rows)
		{
			if (n.soft || n.teleport || n.ids.length == 0 || rows.stream().anyMatch(row -> row.has(n.ids)))
			{
				continue;
			}
			Row row = new Row(n.name);
			for (int id : n.ids)
			{
				row.members.add(id);
			}
			row.need = n.quantity;
			row.where = n.state == Needs.State.UNSEEN ? Where.UNSEEN : Where.MISSING;
			row.at = n.line >= 0 ? n.line : -1;
			row.stop = n.stop;
			row.steps = n.line >= 0 ? open[Math.min(size, n.line + 1)] - open[Math.min(size, from + 1)] : 0;
			row.kind = n.line >= 0 && n.line < size && r.lines.get(n.line).stop != nowStop ? Kind.SOON : n.line < 0 && n.stop > 0 && nowStop >= 0 && n.stop != r.file.stops.get(nowStop).n ? Kind.SOON : Kind.NOW;
			row.what = n.line >= 0 && n.line < size ? r.lines.get(n.line).title : "";
			row.note = n.gets != null ? n.gets : n.unsure ? "The quest may hand it out." : null;
			int handed = n.line >= 0 ? x.handed(t, n.ids, from, n.line) : 0;
			if (handed > 0)
			{
				row.where = Where.GIVEN;
				row.note = "The quest hands it out at stop " + handed + ".";
			}
			rows.add(row);
		}
		// What the plan puts away at this bank visit goes, whatever is thought of it here; Needs has left out what is needed before the next bank.
		for (BankVisit.Item p : needs.put)
		{
			for (Row row : rows)
			{
				if (p.ids.length == 0 || !row.has(p.ids) || row.pack <= p.keep)
				{
					continue;
				}
				if (row.kind == Kind.NOW || row.kind == Kind.SOON)
				{
					if (row.firm > 0)
					{
						continue;
					}
					// Thought to be needed only because its quest is still open, or because a step may want it. The plan knows what each step
					// uses and takes it out again in time: it goes, and the list says when the plan has it back.
					Integer stop = null;
					for (int k = 0; k < r.file.stops.size() && stop == null; k++)
					{
						stop = p.stop > 0 && r.file.stops.get(k).n == p.stop ? Integer.valueOf(k) : null;
					}
					row.kind = stop == null ? Kind.DONE : Kind.LATER;
					if (stop != null)
					{
						row.at = Math.max(from, r.firstLine(stop));
						row.stop = p.stop;
						row.steps = open[Math.min(size, row.at + 1)] - open[Math.min(size, from + 1)];
					}
					row.need = 0;
					row.putNotes = row.notes > 0;
				}
				row.put = Math.max(row.put, row.pack - p.keep);
				row.pale = false;
			}
		}
		// What the plan keeps in the inventory over this visit stays, whatever is thought of it here: the next visit's list does not ask for it
		// again. It can still go for room, last, like any tool.
		BankVisit visit = visit(r, from);
		if (visit != null && visit.keep != null)
		{
			for (BankVisit.Item k : visit.keep)
			{
				for (Row row : rows)
				{
					if (k.ids.length > 0 && row.has(k.ids) && row.kind == Kind.LATER && needs.put.stream().noneMatch(p -> row.has(p.ids)))
					{
						row.kind = Kind.KEEP;
						row.put = 0;
						row.putNotes = false;
					}
				}
			}
		}
		int out = 0;
		for (Row row : rows)
		{
			row.frees = row.pale ? 0 : frees(row);
			out += row.frees;
		}
		// What is still to take out of the bank fills places too.
		Map<Integer, Integer> taking = new HashMap<>();
		int in = 0;
		if (atBank)
		{
			for (Needs.Row n : needs.rows)
			{
				int k = n.soft || n.ids.length == 0 ? 0 : n.toTake();
				if (k > 0)
				{
					in += h.stack(n.ids) ? (count(h.pack, n.ids) > 0 ? 0 : 1) : k;
					taking.merge(n.ids[0], k, Bag::plus);
				}
				else if (n.soft && n.ids.length > 0 && n.toTake() > 0 && count(h.notes, n.ids) == 0)
				{
					// Taken out as notes: one place for all of them, unless notes of it are with the player already.
					in += 1;
				}
			}
			for (Row row : rows)
			{
				if (row.take > 0)
				{
					in += row.stack ? (row.pack > 0 ? 0 : 1) : row.take;
					taking.merge(row.members.get(0), row.take, Bag::plus);
				}
			}
			for (BankList.Row b : takes)
			{
				if (b.left > 0 && b.inBank != 0 && b.ids.length > 0 && needs.rows.stream().noneMatch(n -> Needs.overlap(n.ids, b.ids)))
				{
					int k = b.inBank > 0 ? Math.min(b.left, b.inBank) : b.left;
					in += h.stack(b.ids) || coins(b.ids) ? (count(h.pack, b.ids) > 0 ? 0 : 1) : k;
				}
			}
		}
		// Food fills what is left and gives way to everything else: its places are no reason to say that the way does not fit.
		int flex = 0;
		for (Row row : rows)
		{
			if (x.food(row.ids()))
			{
				flex += row.stack ? 0 : Math.max(0, row.pack - row.put) + (atBank ? row.take : 0);
			}
		}
		if (atBank)
		{
			for (Needs.Row n : needs.rows)
			{
				flex += n.soft || n.ids.length == 0 || h.stack(n.ids) || !x.food(n.ids) ? 0 : n.toTake();
			}
		}
		List<Row> tools = new ArrayList<>();
		List<Row> soon = new ArrayList<>();
		for (Row row : rows)
		{
			if (row.kind == Kind.KEEP && row.pack > 0 && row.put == 0 && (row.next == null || row.at > end))
			{
				tools.add(row);
			}
			if (row.kind == Kind.SOON && row.at >= 0 && (row.with() || row.bank > 0))
			{
				soon.add(row);
			}
		}
		// The tool that is needed last goes first; one that the route names no use for goes before all of them.
		tools.sort((a, b) -> Integer.compare(b.next == null ? Integer.MAX_VALUE : b.at, a.next == null ? Integer.MAX_VALUE : a.at));
		// How much food is wanted: what stays in the pack and what is to take out, and what the plan names that nobody can count ("Food").
		int food = flex;
		if (needs.visit != null && !needs.visit.box)
		{
			for (BankVisit.Item it : needs.visit.take)
			{
				food += it.food && it.ids.length == 0 ? Math.max(1, it.quantity) : 0;
			}
		}
		Room room = Room.of(t, x, h, from, end, out, in, taking, tools, soon, atBank, bankStop, near, food, flex);
		rows.sort((a, b) -> a.kind != b.kind ? a.kind.compareTo(b.kind) : a.next != null && b.next != null && a.steps != b.steps ? Integer.compare(a.steps, b.steps)
			: (a.next == null) != (b.next == null) ? (a.next == null ? 1 : -1) : a.name.compareToIgnoreCase(b.name));
		return new Stock(rows, room, atBank, bankStop);
	}

	/** The bank visit that the player is at: the line itself, or the last one before it at this stop. Not a deposit box. Null when there is none. */
	private static BankVisit visit(Route r, int from)
	{
		if (from < 0 || from >= r.lines.size())
		{
			return null;
		}
		int stop = r.lines.get(from).stop;
		for (int i = from; i >= 0 && r.lines.get(i).stop == stop; i--)
		{
			Line l = r.lines.get(i);
			if (l.kind == Line.Kind.BANK && l.bank != null && !l.bank.box)
			{
				return l.bank;
			}
		}
		return null;
	}

	private static Row copy(Row row, String name)
	{
		Row out = new Row(name);
		out.members.addAll(row.members);
		out.next = row.next;
		out.stack = row.stack;
		out.worn = row.worn;
		out.pack = row.pack;
		out.notes = row.notes;
		out.bank = row.bank;
		return out;
	}

	/** The first use that does something with the thing; when there is none, the first place where the route gets more of it. */
	private static Use first(List<Use> ahead)
	{
		for (Use u : ahead)
		{
			if (!u.fetch)
			{
				return u;
			}
		}
		return ahead.isEmpty() ? null : ahead.get(0);
	}

	/** How many are needed for these uses: everything that is used up taken together, and the most that one of the other uses asks for. */
	private static int amount(List<Use> uses, int[] all)
	{
		Map<String, Integer> most = new HashMap<>();
		Set<String> spent = new HashSet<>();
		for (Use u : uses)
		{
			if (u.vague)
			{
				all[0] = 1;
				continue;
			}
			most.merge(u.what, u.quantity, Math::max);
			if (u.spent)
			{
				spent.add(u.what);
			}
		}
		// What is used up adds up; of the uses that leave it whole the largest counts, on top of that: it must still be there after the others.
		long sum = 0;
		int max = 0;
		for (Map.Entry<String, Integer> e : most.entrySet())
		{
			if (spent.contains(e.getKey()))
			{
				sum += e.getValue();
			}
			else
			{
				max = Math.max(max, e.getValue());
			}
		}
		return (int) Math.min(Integer.MAX_VALUE, sum + max);
	}

	private static void classify(Row row, List<Use> ahead, Tracker t, Held h, Index x, Needs needs, List<BankList.Row> takes, int from, int end, int nowStop, int[] open, boolean own, int keepTo)
	{
		Route r = t.route;
		int size = r.lines.size();
		int[] ids = row.ids();
		int need = 0;
		boolean asked = false;
		for (Needs.Row n : needs.rows)
		{
			if (n.ids.length > 0 && row.has(n.ids))
			{
				need = Math.max(need, n.quantity);
				asked = true;
			}
		}
		int[] all = {0};
		if (!asked)
		{
			for (BankList.Row b : takes)
			{
				// Runes and charges of the teleports on the way: TeleportItems has counted them, and all that is carried stays.
				all[0] |= b.amount > 0 && row.has(b.ids) ? 1 : 0;
			}
		}
		List<Use> near = new ArrayList<>();
		Set<String> whats = new LinkedHashSet<>();
		for (Use u : ahead)
		{
			if (u.line <= end)
			{
				near.add(u);
			}
			if (!u.fetch)
			{
				whats.add(u.what);
			}
		}
		List<Use> firm = new ArrayList<>();
		for (Use u : near)
		{
			if (!u.loose && !u.fetch && !u.vague && !u.plan)
			{
				firm.add(u);
			}
		}
		row.firm = Math.max(need, amount(firm, new int[1]));
		need = Math.max(need, amount(near, all));
		int[] ever = {0};
		int total = Math.max(need, amount(ahead, ever));
		if (all[0] != 0)
		{
			need = row.worn + row.pack;
		}
		row.need = need;
		row.quests = whats.size();
		for (int id : ids)
		{
			row.tool = row.tool != null ? row.tool : x.tool(id);
		}
		Use next = row.next;
		if (next == null)
		{
			boolean named = false;
			for (int id : ids)
			{
				named |= x.named(id);
			}
			row.kind = row.tool != null ? Kind.KEEP : named ? Kind.DONE : Kind.OWN;
		}
		else
		{
			row.at = Math.max(from, x.at(t, next, from));
			row.steps = open[Math.min(size, row.at + 1)] - open[Math.min(size, from + 1)];
			row.stop = row.at < size ? r.file.stops.get(r.lines.get(row.at).stop).n : 0;
			row.what = next.what + (next.spent ? ", used up" : "");
			boolean here = row.at <= end && (row.at <= from || r.lines.get(row.at).stop == nowStop);
			boolean lasting = row.tool != null || next.tool || next.travel;
			// A tool stays when several things ahead use it, or when its one next use is not far behind the next bank.
			boolean notFar = row.at < size && r.lines.get(row.at).stop <= keepTo;
			row.kind = here ? Kind.NOW : row.at <= end || need > 0 ? Kind.SOON : lasting && (row.quests >= 2 || next.travel || notFar) ? Kind.KEEP : r.key(row.at, ids) ? Kind.KEEP : Kind.LATER;
		}
		row.where = row.pack > 0 ? Where.WITH : row.worn > 0 ? Where.WORN : row.notes > 0 ? Where.NOTES : row.bank > 0 ? Where.BANK : h.bank == null ? Where.UNSEEN : Where.MISSING;
		switch (row.kind)
		{
			case DONE:
				row.put = row.pack;
				row.putNotes = row.notes > 0;
				// Worn it takes no place in the pack, and lists often name only the step where it is put on: it stays on while that quest goes on.
				row.putWorn = row.worn > 0 && !x.quest(t, ids, from);
				break;
			case LATER:
				row.put = row.pack;
				row.putNotes = row.notes > 0;
				break;
			case NOW:
			case SOON:
				// More than is needed: what takes a place of its own goes; of a stack only what the route never needs, since the rest frees no place.
				// Several kinds under one name may be the pieces of one set ("Ghostly robes") and not a choice: then nothing of it goes.
				int keep = row.stack ? (ever[0] != 0 ? Integer.MAX_VALUE : total) : row.members.size() > 1 ? Integer.MAX_VALUE : need;
				row.put = Math.max(0, row.pack - Math.max(0, keep - row.worn));
				break;
			case OWN:
				if (own)
				{
					row.put = row.pack;
					row.putNotes = row.notes > 0;
					row.pale = true;
				}
				break;
			default:
				break;
		}
	}

	/** Places of the pack that putting this away frees: one for a whole stack, one each for what does not stack. */
	static int frees(Row row)
	{
		int n = row.putNotes ? 1 : 0;
		if (row.put <= 0)
		{
			return n;
		}
		return n + (row.stack ? (row.put >= row.pack ? 1 : 0) : row.put);
	}

	/** The rows of one kind that the player has with them; for now and soon also what is still in the bank or missing. */
	List<Row> of(Kind kind)
	{
		List<Row> out = new ArrayList<>();
		for (Row row : rows)
		{
			if (row.kind == kind && (row.with() || kind == Kind.NOW || kind == Kind.SOON))
			{
				out.add(row);
			}
		}
		return out;
	}

	/** What lies in the bank and is needed after the next bank, the nearest use first. */
	List<Row> banked()
	{
		List<Row> out = new ArrayList<>();
		for (Row row : rows)
		{
			if (!row.with() && (row.kind == Kind.LATER || row.kind == Kind.KEEP) && row.next != null)
			{
				out.add(row);
			}
		}
		out.sort((a, b) -> Integer.compare(a.steps, b.steps));
		return out.size() > MOST_BANKED ? out.subList(0, MOST_BANKED) : out;
	}

	/** What is best put away at a bank now; what the route does not know comes last and only when asked for. */
	List<Row> puts()
	{
		List<Row> out = new ArrayList<>();
		for (Row row : rows)
		{
			if (row.puts() && !row.pale)
			{
				out.add(row);
			}
		}
		// What frees most places first.
		out.sort((a, b) -> Integer.compare(b.frees, a.frees));
		return out;
	}

	/** What to take out of the bank beyond the list of the bank step, the nearest use first. */
	List<Row> takes()
	{
		List<Row> out = new ArrayList<>();
		for (Row row : rows)
		{
			if (row.take > 0)
			{
				out.add(row);
			}
		}
		return out;
	}

	/** "Take out as well: Bucket of milk (stop 33), 2 Plank (stop 34)", or null. */
	String takeLine(int named)
	{
		List<Row> takes = takes();
		if (takes.isEmpty())
		{
			return null;
		}
		List<String> names = new ArrayList<>();
		for (Row row : takes.subList(0, Math.min(named, takes.size())))
		{
			names.add(row.takeLabel());
		}
		return "Take out as well: " + String.join(", ", names) + (takes.size() > names.size() ? " and " + (takes.size() - names.size()) + " more" : "");
	}

	/** "Put away 6: Logs, 30 Feather (keep 10), Rope and 3 more", or null. */
	String putLine(int named)
	{
		List<Row> puts = puts();
		if (puts.isEmpty())
		{
			return null;
		}
		List<String> names = new ArrayList<>();
		for (Row row : puts.subList(0, Math.min(named, puts.size())))
		{
			names.add(row.putLabel());
		}
		return "Put away " + puts.size() + ": " + String.join(", ", names) + (puts.size() > names.size() ? " and " + (puts.size() - names.size()) + " more" : "");
	}

	/** Everything that shows, in one word: the side panel makes its list again only when this changes. */
	String key()
	{
		if (key == null)
		{
			StringBuilder b = new StringBuilder().append(atBank).append('|').append(room.words()).append('|');
			for (Row row : rows)
			{
				b.append(row.label()).append('/').append(row.kind).append('/').append(row.when()).append('/').append(row.state()).append('/').append(row.put).append(row.putNotes).append(row.putWorn).append(row.pale).append(row.take).append(';');
			}
			key = b.toString();
		}
		return key;
	}
}
