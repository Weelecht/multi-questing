package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What the coming lines of the route need that the player does not have with them, as the game shows it at this moment. It looks from one line
 * up to the next bank visit (BankStretch, the same stretch that the teleports and the coins use), and always at least a few stops ahead.
 * Nothing is assumed: only what is in the inventory or worn counts as there, and the bank counts as it was last seen. The same list is the
 * content of a bank step, says when that step is done, warns ahead of time and gives BankList what to mark in the open bank.
 * No RuneLite in here, so it can be tested without the game.
 */
final class Needs
{
	/** What the game shows of the player's things. Bag and Facts both know this. */
	interface Have
	{
		/** In the inventory or worn. */
		int carried(int[] ids);

		/** Carried, worn, as notes, and in the bank as it was last seen. */
		int owned(int[] ids);

		boolean bankSeen();

		/** Null: only the tablet itself counts for a teleport. */
		default Spells spells()
		{
			return null;
		}
	}

	static Have have(Bag b)
	{
		return new Have()
		{
			@Override
			public int carried(int[] ids)
			{
				return b.carried(ids);
			}

			@Override
			public int owned(int[] ids)
			{
				return b.owned(ids);
			}

			@Override
			public boolean bankSeen()
			{
				return b.bankSeen();
			}

			@Override
			public Spells spells()
			{
				return b.spells;
			}
		};
	}

	static Have have(Facts f)
	{
		return new Have()
		{
			@Override
			public int carried(int[] ids)
			{
				return f.carried(ids);
			}

			@Override
			public int owned(int[] ids)
			{
				return f.owned(ids);
			}

			@Override
			public boolean bankSeen()
			{
				return f.bankSeen();
			}

			@Override
			public Spells spells()
			{
				return f.spells();
			}
		};
	}

	/** Always looked this many stops ahead, also when the next bank visit comes sooner. */
	static final int FEW = 5;
	/** Things named in one sentence; the rest is "and 2 more". */
	static final int NAMED = 3;
	/** So many of the things that a quest may hand out are named in the side panel. */
	static final int MOST_UNSURE = 6;
	/** Tiles from a bank that count as standing at it. */
	static final int AT_BANK = 15;
	/** Coins are counted by Coins, which knows the prices and the fares. */
	static final int COINS = 995;

	enum State
	{
		/** In the inventory or worn. */
		WITH,
		/** Not all with the player, and the bank or the notes they carry have the rest. */
		BANK,
		/** The bank has some of what is missing, but not all. */
		SHORT,
		/** Not with the player and not in the bank. */
		MISSING,
		/** Not with the player, and the bank was never opened. */
		UNSEEN,
		/** The plugin cannot see this item. */
		UNKNOWN
	}

	enum Tone
	{
		QUIET, TAKE, LATE, MISSING
	}

	/** One sentence for the box and the side panel. */
	static final class Say
	{
		final String text;
		final Tone tone;

		Say(String text, Tone tone)
		{
			this.text = text;
			this.tone = tone;
		}
	}

	/** One thing that is needed. */
	static final class Row
	{
		/** As the plan calls it when the plan names it, else as the step does. */
		String name;
		/** The kinds of item that serve it. Fewer when a later line asks more exactly: see narrow. */
		int[] ids;
		int quantity;
		/** The first open line that needs it, or -1 when only the plan's list names it. */
		final int line;
		/** The number of the stop of that line, as the route shows it, or 0. */
		final int stop;
		/** What it is for, in a few words: "for Ratcatchers, stop 9". */
		String why;
		/** The planner's bank list names it. */
		boolean plan;
		/** For a row of a step that the plan's list names too: the kinds of item of the plan's thing. */
		int[] claimed;
		/** Nobody can check it: a note, a name that is no item, or something the plugin cannot see. It never holds a bank step open. */
		boolean soft;
		/** For a teleport on the way. TeleportItems says whether a teleport is ready and marks its runes: we only list it at its bank step. */
		boolean teleport;
		/** The spell in place of a tablet, with its runes with the player: ready, and no item to look for. */
		boolean cast;
		boolean worn;
		/** Carried or worn now. */
		int with;
		/** Elsewhere: in the bank as it was last seen, or carried as notes. */
		int away;
		State state = State.UNKNOWN;
		/** For something that is not in the bank either: where the route gets it, in a sentence, or null. */
		String gets;
		/**
		 * The player owns none, the plan's list does not name it and the route gets it nowhere: then its quest may hand it out or have it
		 * made on the way, which the plugin cannot know. It is said quietly, in the side panel only, and is not called missing.
		 */
		boolean unsure;

		Row(String name, int[] ids, int quantity, int line, int stop, String why)
		{
			this.name = name;
			this.ids = ids;
			this.quantity = Math.max(1, quantity);
			this.line = line;
			this.stop = stop;
			this.why = why == null ? "" : why;
		}

		/** How many are still to take out of the bank. */
		int toTake()
		{
			return state == State.BANK || state == State.SHORT ? Math.min(quantity - with, away) : 0;
		}

		/** "2 Rope". */
		String label()
		{
			return (quantity > 1 ? quantity + " " : "") + name;
		}

		/** "2 Rope (stop 9)". */
		String named()
		{
			return label() + (stop > 0 ? " (stop " + stop + ")" : "");
		}

		boolean is(String other, int[] otherIds)
		{
			return name.equalsIgnoreCase(other) || overlap(ids, otherIds);
		}

		/**
		 * The same need named again, more exactly: "any greegree" at one step and "Zombie greegree" at a later one. Only what serves both
		 * counts from then on, under the more exact name, or the wrong one of two would be taken out of the bank.
		 */
		void narrow(String other, int[] otherIds)
		{
			int[] both = Arrays.stream(ids).filter(x -> overlap(new int[]{x}, otherIds)).toArray();
			if (both.length > 0 && both.length < ids.length)
			{
				ids = both;
				name = other;
			}
		}
	}

	static final Needs NOTHING = new Needs(false, null, -1, 0, Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), true);

	/** The line looked from is a bank visit: the rows are its list. */
	final boolean atBank;
	final BankVisit visit;
	/** The first line after the stretch when a bank comes there, or -1 when no bank is in sight. */
	final int next;
	/** The number of the stop of that bank, or 0. */
	final int nextStop;
	/** What is needed before the next bank, the first use first. */
	final List<Row> rows;
	/** What is needed after it, within the few stops that are always looked at. Not in rows. */
	final List<Row> later;
	/** At a bank visit: what the plan puts away there, as far as it is still carried and nothing before the next bank needs it. */
	final List<BankVisit.Item> put;
	final boolean bankSeen;
	/** Whether something of put is still all there: then nothing was put away yet. */
	private boolean full;
	/** Every line up to the next bank is ticked: nothing is left that this visit could be for. */
	private boolean idle;

	private Needs(boolean atBank, BankVisit visit, int next, int nextStop, List<Row> rows, List<Row> later, List<BankVisit.Item> put, boolean bankSeen)
	{
		this.atBank = atBank;
		this.visit = visit;
		this.next = next;
		this.nextStop = nextStop;
		this.rows = Collections.unmodifiableList(rows);
		this.later = Collections.unmodifiableList(later);
		this.put = Collections.unmodifiableList(put);
		this.bankSeen = bankSeen;
	}

	/**
	 * from: the line to look from, usually Tracker.position(). banks: where the banks are, for a route without planned bank visits, or null.
	 * Only open lines count: what is ticked needs nothing any more.
	 */
	static Needs of(Tracker t, Have have, int from, Banks banks)
	{
		Route r = t == null ? null : t.route;
		if (r == null || have == null || from < 0 || from >= r.lines.size())
		{
			return NOTHING;
		}
		Line now = r.lines.get(from);
		boolean atBank = now.kind == Line.Kind.BANK;
		BankStretch stretch = BankStretch.of(r, from, banks);
		int end = Math.min(r.lines.size(), stretch.end + 1);
		int next = stretch.bankStop >= 0 && end < r.lines.size() ? end : -1;
		int far = Math.max(end, r.endLine(Math.min(r.stops() - 1, now.stop + FEW)));
		int first = atBank ? from + 1 : from;
		Look look = new Look(t, have);
		List<Row> rows = look.steps(first, end, Collections.emptyList());
		// A deposit box gives nothing out: what is needed after it was to take at the bank before it, as on any other line.
		boolean gives = atBank && !now.bank.box;
		BankVisit list = gives ? now.bank : before(r, from);
		if (list != null)
		{
			look.plan(rows, list, first, end, !gives, from);
		}
		rows.sort((a, b) -> order(a) != order(b) ? order(a) - order(b) : Integer.compare(a.stop == 0 ? Integer.MAX_VALUE : a.stop, b.stop == 0 ? Integer.MAX_VALUE : b.stop));
		List<Row> later = far > end ? look.steps(end, far, rows) : new ArrayList<>();
		List<BankVisit.Item> put = new ArrayList<>();
		boolean full = false;
		if (atBank)
		{
			for (BankVisit.Item p : now.bank.put)
			{
				int carried = p.ids.length == 0 ? 0 : have.carried(p.ids);
				if (carried > p.keep && rows.stream().noneMatch(x -> x.is(p.item, p.ids)))
				{
					put.add(p);
					full |= carried >= p.keep + p.quantity;
				}
			}
		}
		Needs n = new Needs(atBank, atBank ? now.bank : null, next, next < 0 ? 0 : r.file.stops.get(stretch.bankStop).n, rows, later, put, have.bankSeen());
		n.full = full;
		n.idle = true;
		for (int i = first; i < end && n.idle; i++)
		{
			n.idle = t.tick(i) != Tracker.Tick.OPEN || r.lines.get(i).kind == Line.Kind.BANK;
		}
		return n;
	}

	/** Still to take comes first in a list, then what is missing, then what is with the player. */
	private static int order(Row r)
	{
		switch (r.state)
		{
			case BANK:
			case SHORT:
			case UNSEEN:
				return 0;
			case MISSING:
				return 1;
			case UNKNOWN:
				return 2;
			default:
				return 3;
		}
	}

	/** The bank visit before this line, whether it was ticked or not: its list covers this line. Not a deposit box. Null when there is none. */
	private static BankVisit before(Route r, int from)
	{
		for (int i = Math.min(from, r.lines.size()) - 1; i >= 0; i--)
		{
			if (r.lines.get(i).kind == Line.Kind.BANK && !r.lines.get(i).bank.box)
			{
				return r.lines.get(i).bank;
			}
		}
		return null;
	}

	/** One look at the route, with the game as it is now. */
	private static final class Look
	{
		private final Tracker t;
		private final Route r;
		private final Have have;
		/** What the player has made already: its materials are asked for nowhere. */
		private final Made done;

		Look(Tracker t, Have have)
		{
			this.t = t;
			this.r = t.route;
			this.have = have;
			this.done = Made.of(t.route, have);
		}

		/**
		 * What the open lines from a up to b (not included) ask for: the items of a quest step, and the materials and the tool of something
		 * to make. Not what a quest hands out itself, not what is only needed in some cases, and not what the route buys, makes or picks up
		 * on the way before it is used. Something to get that waits in the bank counts as needed: it is taken out and not fetched again.
		 * known: rows that exist already and are not made a second time.
		 */
		List<Row> steps(int a, int b, List<Row> known)
		{
			List<Row> rows = new ArrayList<>();
			List<Line> got = new ArrayList<>();
			for (int i = Math.max(0, a); i < b && i < r.lines.size(); i++)
			{
				if (t.tick(i) != Tracker.Tick.OPEN)
				{
					continue;
				}
				Line l = r.lines.get(i);
				int stop = r.file.stops.get(l.stop).n;
				if (l.kind == Line.Kind.PICKUP)
				{
					boolean made = l.stock > 0 && l.parts.stream().anyMatch(p -> p.ids.length > 0 && have.owned(p.ids) >= p.stock);
					boolean enough = l.has().length > 0 && l.stock > 0 && have.owned(l.has()) >= l.stock;
					if (made || done.needless(l) || (enough && have.carried(l.has()) >= l.toCarry()))
					{
						// Nothing to get here. Whether the steps have it with them is asked at each step.
						continue;
					}
					if (enough && !coins(l.item, l.has()))
					{
						// It is in the bank already: take it out now, and the route does not send the player for it again.
						if (find(known, l.item, l.has()) == null)
						{
							add(rows, l.item, l.has(), l.toCarry(), i, stop, "you have it already");
						}
						continue;
					}
					// Not when what is named is only one way of several to make it: then nobody knows what it will be made from.
					if ((!t.inQuest(i) || l.home) && !l.guess)
					{
						for (Line.Use u : l.uses)
						{
							// A tool that the plugin does not know by name, such as a choice of two, is nothing that it could look for.
							if (!u.tool || u.ids.length > 0)
							{
								need(rows, got, known, u.name, u.ids, u.quantity, i, stop, (l.make ? "to make " : "to get ") + l.item);
							}
						}
					}
					got.add(l);
					continue;
				}
				if (l.step == null)
				{
					continue;
				}
				for (Guide.Item x : done.items(l))
				{
					if (!x.here && !x.maybe)
					{
						need(rows, got, known, x.name, x.ids, x.quantity, i, stop, "for " + l.title);
					}
				}
			}
			rows.forEach(this::look);
			return rows;
		}

		private void need(List<Row> rows, List<Line> got, List<Row> known, String name, int[] ids, int quantity, int line, int stop, String why)
		{
			if (coins(name, ids) || find(known, name, ids) != null)
			{
				return;
			}
			for (Line g : got)
			{
				if (g.item != null && (g.item.equalsIgnoreCase(name) || overlap(g.ids, ids)))
				{
					// The route only adds to what it counts on the player owning (stock above what is fetched): what of that lies in the
					// bank is asked for like anything else, or it would stay there while the step waits for it.
					if (g.stock > g.quantity && ids.length > 0 && have.owned(ids) > have.carried(ids))
					{
						break;
					}
					return;
				}
			}
			add(rows, name, ids, quantity, line, stop, why);
		}

		/**
		 * Two needs that share some kinds of item and no more ("raw cod or the ring" at one step, "the ring" at a later one), where the
		 * player owns none of the shared kinds and one that serves only one of the two: narrowed to the shared kinds, that one would be
		 * called missing and stay in the bank. They stay two rows.
		 */
		private boolean apart(Row old, int[] ids)
		{
			int[] both = Arrays.stream(old.ids).filter(x -> overlap(new int[]{x}, ids)).toArray();
			return both.length > 0 && (both.length < old.ids.length || both.length < ids.length) && have.owned(both) == 0 && (have.owned(old.ids) > 0 || have.owned(ids) > 0);
		}

		private void add(List<Row> rows, String name, int[] ids, int quantity, int line, int stop, String why)
		{
			Row old = find(rows, name, ids);
			if (old != null && !apart(old, ids))
			{
				// The same thing at a later line: a tool is not asked for twice.
				old.quantity = Math.max(old.quantity, quantity);
				old.narrow(name, ids);
				return;
			}
			Row row = new Row(name, ids, quantity, line, stop, why + (stop > 0 ? ", stop " + stop : ""));
			row.soft = ids.length == 0;
			rows.add(row);
		}

		/**
		 * The planner's list of a bank visit, added to the rows: tools, materials, food and teleport items that no step names. From the
		 * line first up to end. passed: the visit lies behind the player. Then a thing counts only while the last stop that is known to use
		 * it is still to come, because nobody can tell afterwards whether something is gone because it was used up.
		 */
		void plan(List<Row> rows, BankVisit visit, int first, int end, boolean passed, int from)
		{
			int here = r.file.stops.get(r.lines.get(from).stop).n;
			Map<BankVisit.Item, Spells.Cast> spells = passed ? Collections.emptyMap() : spells(rows, visit, first, end);
			for (BankVisit.Item it : visit.take)
			{
				if (coins(it.item, it.ids) || !needed(it, first, end))
				{
					continue;
				}
				Spells.Cast spell = spells.get(it);
				if (spell != null)
				{
					cast(rows, it, spell);
					continue;
				}
				// What went into something that is made already is not taken out again.
				int gone = done.spent(it.quest, it.ids);
				if (gone > 0 && gone >= it.quantity)
				{
					continue;
				}
				Row old = null;
				Row taken = null;
				for (Row x : rows)
				{
					if (!x.is(it.item, it.ids))
					{
						continue;
					}
					if (x.claimed != null && !x.name.equalsIgnoreCase(it.item))
					{
						taken = x;
						continue;
					}
					old = x;
					break;
				}
				if (old == null && taken != null && taken.ids.length > taken.claimed.length)
				{
					// A second thing of the plan for one row of a step: the step meant several things at once ("Ghostly robes"), each a row of its own.
					taken.ids = taken.claimed;
					look(taken);
				}
				if (old != null)
				{
					// The step's kinds stay: what the plan names is one choice, and another that the step takes serves as well.
					old.plan = true;
					old.claimed = it.ids;
					old.name = it.item;
					old.quantity = Math.max(old.quantity, it.quantity - gone);
					old.worn |= it.worn;
					look(old);
					continue;
				}
				int last = it.whole ? Integer.MAX_VALUE : Math.max(it.stop, it.until);
				if (passed && (it.teleport || last < here || (last == here && begun(from, it))))
				{
					continue;
				}
				// Once its first use is behind the player, some of it may be used up: then one is asked for, as for a tool.
				Row row = new Row(it.item, it.ids, passed && it.stop < here ? 1 : it.quantity - gone, -1, it.stop, it.why());
				row.plan = true;
				row.worn = it.worn;
				row.teleport = it.teleport;
				row.soft = it.loose || it.noted || it.ids.length == 0;
				look(row);
				rows.add(row);
			}
		}

		/** The tablets of this list that the player does not carry and does not need, because the runes for the spell are there. */
		private Map<BankVisit.Item, Spells.Cast> spells(List<Row> rows, BankVisit visit, int first, int end)
		{
			Spells s = have.spells();
			List<BankVisit.Item> tablets = new ArrayList<>();
			List<Spells.Want> wants = new ArrayList<>();
			for (BankVisit.Item it : visit.take)
			{
				String name = s == null || !it.teleport ? null : Spells.teleport(it.item);
				if (name == null || !needed(it, first, end) || (it.ids.length > 0 && have.carried(it.ids) >= it.quantity))
				{
					continue;
				}
				int times = 0;
				for (int i = first; i < end && i < r.lines.size(); i++)
				{
					Line l = r.lines.get(i);
					if (l.kind == Line.Kind.TRAVEL && t.tick(i) == Tracker.Tick.OPEN)
					{
						RouteFile.Stop stop = r.file.stops.get(l.stop);
						times += same(name, stop.travel) || (stop.board != null && same(name, stop.board.teleport)) ? 1 : 0;
					}
				}
				tablets.add(it);
				wants.add(new Spells.Want(it.item, Math.max(times, it.quantity)));
			}
			if (tablets.isEmpty())
			{
				return Collections.emptyMap();
			}
			Map<BankVisit.Item, Spells.Cast> out = new IdentityHashMap<>();
			List<Spells.Cast> casts = s.casts(wants, rows);
			for (int i = 0; i < tablets.size(); i++)
			{
				if (casts.get(i) != null)
				{
					out.put(tablets.get(i), casts.get(i));
				}
			}
			return out;
		}

		private boolean same(String teleport, String travel)
		{
			return travel != null && Teleports.key(travel.split(":")[0]).equals(Teleports.key(teleport));
		}

		/** The spell in the place of its tablet: one row that is ready, or the runes that are still in the bank. */
		private void cast(List<Row> rows, BankVisit.Item it, Spells.Cast spell)
		{
			if (spell.takes.isEmpty())
			{
				Row row = new Row(spell.name, new int[0], 1, -1, it.stop, it.why());
				row.plan = true;
				row.teleport = true;
				row.cast = true;
				row.state = State.WITH;
				rows.add(row);
				return;
			}
			spell.takes.forEach((id, n) ->
			{
				int[] ids = {id};
				String name = have.spells().item(id);
				for (Row old : rows)
				{
					if (old.teleport && !old.cast && overlap(old.ids, ids))
					{
						// Another teleport asks for the same runes: both amounts are needed. What a step asks for stays a row of its own.
						old.quantity = Bag.plus(old.quantity, n);
						look(old);
						return;
					}
				}
				Row row = new Row(name, ids, Bag.plus(have.carried(ids), n), -1, it.stop, it.why());
				row.plan = true;
				row.teleport = true;
				look(row);
				rows.add(row);
			});
		}

		/** Whether something at the stop of this line that can use the thing up is done already: a step, or for a material something that was made. */
		private boolean begun(int from, BankVisit.Item it)
		{
			boolean material = it.make != null && !it.make.isEmpty();
			for (int i = r.firstLine(r.lines.get(from).stop); i < from; i++)
			{
				Line.Kind k = r.lines.get(i).kind;
				if (t.tick(i) != Tracker.Tick.OPEN && (k == Line.Kind.STEP || (material && k == Line.Kind.PICKUP)))
				{
					return true;
				}
			}
			return false;
		}

		/**
		 * Whether a thing of the plan's list is still to be used between the lines first and end. It is, unless the lines it is for are all
		 * ticked: the thing it is made into, the steps of its quest at its stops, or the journey of its teleport.
		 */
		private boolean needed(BankVisit.Item it, int first, int end)
		{
			if (it.stop <= 0)
			{
				return true;
			}
			int last = it.whole ? Integer.MAX_VALUE : Math.max(it.stop, it.until);
			boolean found = false;
			// A material: the thing it is made into can stand before these lines. Once that is made, or owned wherever it is, nothing is
			// taken out for it.
			boolean material = !it.teleport && it.make != null && !it.make.isEmpty();
			int start = Math.max(0, first);
			for (int s = 0; material && s < r.stops(); s++)
			{
				if (r.file.stops.get(s).n >= it.stop)
				{
					start = Math.min(start, r.firstLine(s));
					break;
				}
			}
			for (int i = start; i < end && i < r.lines.size(); i++)
			{
				Line l = r.lines.get(i);
				int stop = r.file.stops.get(l.stop).n;
				if (stop < it.stop || stop > last)
				{
					continue;
				}
				boolean mine = it.teleport ? l.kind == Line.Kind.TRAVEL
					: it.make != null && !it.make.isEmpty() ? l.kind == Line.Kind.PICKUP && it.make.equalsIgnoreCase(l.item)
					: it.quest != null && !it.quest.isEmpty() ? l.kind == Line.Kind.STEP && it.quest.equalsIgnoreCase(l.title)
					: l.kind != Line.Kind.BANK;
				if (mine)
				{
					found = true;
					// A material is not asked for when the thing it is made into is owned already, wherever it is.
					boolean made = l.kind == Line.Kind.PICKUP && l.stock > 0 && ((l.has().length > 0 && have.owned(l.has()) >= l.stock) || l.parts.stream().anyMatch(p -> p.ids.length > 0 && have.owned(p.ids) >= p.stock));
					if (t.tick(i) == Tracker.Tick.OPEN && !made)
					{
						return true;
					}
				}
			}
			// Nothing in the route answers to it: then the plan knows more than the plugin, and it stays.
			return !found;
		}

		/** How it is with this thing in the game now. */
		private void look(Row row)
		{
			if (row.ids.length == 0)
			{
				row.state = State.UNKNOWN;
				return;
			}
			row.unsure = false;
			row.gets = null;
			row.with = have.carried(row.ids);
			row.away = Math.max(0, have.owned(row.ids) - row.with);
			if (row.with >= row.quantity)
			{
				row.state = State.WITH;
			}
			else if (row.with + row.away >= row.quantity)
			{
				row.state = State.BANK;
			}
			else if (!have.bankSeen())
			{
				row.state = State.UNSEEN;
			}
			else
			{
				row.state = row.away > 0 ? State.SHORT : State.MISSING;
				row.gets = gets(row);
			}
		}

		/** Where the route gets something that the bank does not have: said so that the player knows what went wrong. */
		private String gets(Row row)
		{
			Line after = null;
			int afterAt = -1;
			Line before = null;
			for (int i = 0; i < r.lines.size(); i++)
			{
				Line l = r.lines.get(i);
				if (l.kind != Line.Kind.PICKUP || l.item == null || !row.is(l.item, l.ids))
				{
					continue;
				}
				if (t.tick(i) == Tracker.Tick.OPEN)
				{
					if (after == null)
					{
						after = l;
						afterAt = i;
					}
				}
				else
				{
					before = l;
				}
			}
			if (after != null)
			{
				int stop = r.file.stops.get(after.stop).n;
				return "The route gets it at stop " + stop + (row.line >= 0 && afterAt > row.line ? ", after it is needed." : ".");
			}
			if (before != null)
			{
				return "The route got it at stop " + r.file.stops.get(before.stop).n + ".";
			}
			if (!row.plan && row.state == State.MISSING)
			{
				row.unsure = true;
				return null;
			}
			return row.plan ? "The plan counted on your bank for it." : "The route has no place to get it.";
		}
	}

	private static Row find(List<Row> rows, String name, int[] ids)
	{
		for (Row r : rows)
		{
			if (r.is(name, ids))
			{
				return r;
			}
		}
		return null;
	}

	private static boolean coins(String name, int[] ids)
	{
		if ("Coins".equalsIgnoreCase(name))
		{
			return true;
		}
		for (int id : ids)
		{
			if (id == COINS)
			{
				return true;
			}
		}
		return false;
	}

	static boolean overlap(int[] a, int[] b)
	{
		for (int x : a)
		{
			for (int y : b)
			{
				if (x == y)
				{
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * The rows that the bank can still help with: something is to take out, or the bank was never opened. teleports: with the teleport items
	 * of a bank step, which hold that step while the bank has them. Not what nobody can check.
	 */
	List<Row> toTake(boolean teleports)
	{
		List<Row> out = new ArrayList<>();
		for (Row r : rows)
		{
			if (!r.soft && (teleports || !r.teleport) && (r.state == State.BANK || r.state == State.SHORT || r.state == State.UNSEEN))
			{
				out.add(r);
			}
		}
		return out;
	}

	/** The rows that are not with the player and not in the bank either, or not enough of them. */
	List<Row> missing()
	{
		List<Row> out = new ArrayList<>();
		for (Row r : rows)
		{
			if (!r.soft && !r.teleport && !r.unsure && (r.state == State.MISSING || r.state == State.SHORT))
			{
				out.add(r);
			}
		}
		return out;
	}

	/** The rows that the player owns none of and that neither the plan nor the route accounts for: see Row.unsure. */
	List<Row> unsure()
	{
		List<Row> out = new ArrayList<>();
		for (Row r : rows)
		{
			if (r.unsure && !r.soft && !r.teleport)
			{
				out.add(r);
			}
		}
		return out;
	}

	/**
	 * Whether a bank step is done: everything that the bank has is with the player, and of what the plan puts away there something went
	 * into the bank. What the bank does not have never holds the step: it is named instead, also on the lines after it. A visit whose
	 * lines up to the next bank are all ticked is behind the player, as in a route that is loaded again half-way. A list of which the
	 * plugin can see nothing, such as only "Food", is never done by itself: then the player decides.
	 */
	boolean done()
	{
		if (!atBank)
		{
			return false;
		}
		if (idle)
		{
			return true;
		}
		if (visit.box)
		{
			// Nothing comes out of a deposit box: it is done when what the plan puts away there went in, or is not carried at all.
			return !full;
		}
		return !full && taken();
	}

	/** Whether everything that this bank visit has to give is with the player, whatever they still carry that the plan puts away. Not for a deposit box. */
	boolean taken()
	{
		if (!atBank || visit.box || !toTake(true).isEmpty())
		{
			return false;
		}
		return rows.isEmpty() || rows.stream().anyMatch(r -> !r.soft) || visit.put.stream().anyMatch(p -> p.ids.length > 0);
	}

	/** For the marks in the open bank: what is needed before the next bank. BankList takes off what is carried. */
	List<Take> takes()
	{
		List<Take> out = new ArrayList<>();
		for (Row r : rows)
		{
			if (!r.soft && !r.teleport && r.ids.length > 0)
			{
				out.add(new Take(r.name, r.ids, r.quantity, r.why, false));
			}
		}
		return out;
	}

	/** The sentence of a bank step as it stands now: "Bank at Falador east: take 3 more items, put away 2." */
	String words()
	{
		if (!atBank)
		{
			return null;
		}
		if (visit.box)
		{
			return BankStep.sentence(visit, 0, 0, put.size());
		}
		int take = 0;
		int all = 0;
		for (Row r : rows)
		{
			if (r.unsure)
			{
				continue;
			}
			// What nobody can check, such as "Food", is in the list but not in the count.
			all += r.soft ? 0 : 1;
			take += r.soft || r.state == State.WITH || r.state == State.MISSING ? 0 : 1;
		}
		return all == 0 ? BankStep.sentence(visit, rows.size(), rows.size(), put.size()) : BankStep.sentence(visit, take, all, put.size());
	}

	/**
	 * What to say besides the list. nearBank: the player stands at a bank or has it open. full: for the side panel, which has room for
	 * each thing that is missing and for what comes after the next bank.
	 */
	List<Say> says(boolean nearBank, boolean full)
	{
		return says(nearBank, full, r -> false);
	}

	/** The same, without the rows that skip names: what the box says in another place already, so that nothing is said twice there. */
	List<Say> says(boolean nearBank, boolean full, Predicate<Row> skip)
	{
		List<Say> out = new ArrayList<>();
		List<Row> take = new ArrayList<>();
		List<Row> unseen = new ArrayList<>();
		for (Row r : toTake(false))
		{
			if (!skip.test(r))
			{
				(r.state == State.UNSEEN ? unseen : take).add(r);
			}
		}
		if (atBank)
		{
			if (!put.isEmpty())
			{
				List<String> names = new ArrayList<>();
				put.forEach(p -> names.add((p.quantity > 1 ? p.quantity + " " : "") + p.item));
				out.add(new Say("Put away: " + some(names, full) + ".", Tone.TAKE));
			}
			if (!visit.box && !bankSeen && !toTake(true).isEmpty())
			{
				out.add(new Say("Open the bank: what it holds is not known yet.", Tone.TAKE));
			}
			String rounds = BankStep.rounds(visit);
			if (rounds != null)
			{
				out.add(new Say(rounds, Tone.QUIET));
			}
		}
		if (!atBank || visit.box)
		{
			if (!take.isEmpty())
			{
				out.add(nearBank ? new Say("Take before you go: " + named(take, full) + ".", Tone.TAKE)
					: new Say("Not with you: " + named(take, full) + ". In the bank: go to a bank first.", Tone.LATE));
			}
			if (!unseen.isEmpty())
			{
				out.add(new Say((nearBank ? "Take before you go: " : "Not with you: ") + named(unseen, full) + ". Your bank was never opened: open it once.", nearBank ? Tone.TAKE : Tone.LATE));
			}
		}
		List<Row> missing = missing();
		missing.removeIf(skip);
		if (full)
		{
			for (Row r : missing)
			{
				out.add(new Say(lack(r) + (r.gets == null ? "" : " " + r.gets), Tone.MISSING));
			}
		}
		else if (!missing.isEmpty() && (atBank || nearBank || missing.stream().anyMatch(r -> r.plan)))
		{
			out.add(new Say("Not in the bank either: " + named(missing, false) + ". See the side panel.", Tone.MISSING));
		}
		List<Row> maybe = unsure();
		if (full && !maybe.isEmpty())
		{
			List<Row> few = maybe.subList(0, Math.min(MOST_UNSURE, maybe.size()));
			out.add(new Say("You do not have yet: " + named(few, true) + (maybe.size() > few.size() ? " and " + (maybe.size() - few.size()) + " more" : "")
				+ ". If the quest does not hand it out, get it first.", Tone.QUIET));
		}
		if (full && next >= 0)
		{
			List<Row> coming = new ArrayList<>();
			later.stream().filter(r -> !r.soft && r.state != State.WITH).forEach(coming::add);
			if (!coming.isEmpty())
			{
				out.add(new Say("For after the bank of stop " + nextStop + ": " + named(coming, true) + ".", Tone.QUIET));
			}
		}
		return out;
	}

	private static String lack(Row r)
	{
		return r.state == State.SHORT ? "You have " + (r.with + r.away) + " of " + r.named() + ", with the bank." : "Not in the bank either: " + r.named() + ".";
	}

	private static String named(List<Row> rows, boolean all)
	{
		List<String> names = new ArrayList<>();
		rows.forEach(r -> names.add(r.named()));
		return some(names, all);
	}

	/** "A, B, C and 2 more", or all of them. */
	static String some(List<String> names, boolean all)
	{
		int n = all ? names.size() : Math.min(NAMED, names.size());
		return String.join(", ", names.subList(0, n)) + (names.size() > n ? " and " + (names.size() - n) + " more" : "");
	}

	/** Whether the player stands at a bank. */
	static boolean near(Banks banks, Spot here)
	{
		return banks != null && here != null && banks.near(here, AT_BANK);
	}

	/** One thing that one line of the route names. For Stock, which looks further than the next bank. */
	static final class Ask
	{
		final String name;
		final int[] ids;
		final int quantity;
		/** The quest hands it out or has it made at this step. */
		final boolean here;
		/** Only needed in some cases, or one way of several to make something. */
		final boolean maybe;
		/** A tool of something made: not used up. */
		final boolean tool;
		/** A material of something made: used up. */
		final boolean spent;
		final String why;

		Ask(String name, int[] ids, int quantity, boolean here, boolean maybe, boolean tool, boolean spent, String why)
		{
			this.name = name;
			this.ids = ids == null ? new int[0] : ids;
			this.quantity = Math.max(1, quantity);
			this.here = here;
			this.maybe = maybe;
			this.tool = tool;
			this.spent = spent;
			this.why = why;
		}
	}

	/**
	 * What one line names, whether it is ticked or not and whatever the player has: the items of a quest step, also what the quest hands
	 * out there and what is needed only in some cases, and the materials and the tools of something made. Needs.of asks for these same
	 * things up to the next bank, less what is here or maybe; Stock looks at them to the end of the route.
	 */
	static List<Ask> asks(Route r, int line)
	{
		List<Ask> out = new ArrayList<>();
		if (r == null || line < 0 || line >= r.lines.size())
		{
			return out;
		}
		Line l = r.lines.get(line);
		if (l.kind == Line.Kind.PICKUP)
		{
			for (Line.Use u : l.uses)
			{
				if (!u.tool || u.ids.length > 0)
				{
					out.add(new Ask(u.name, u.ids, u.quantity, false, l.guess, u.tool, !u.tool, "to make " + l.item));
				}
			}
		}
		else if (l.step != null && l.step.items != null)
		{
			for (Guide.Item x : l.step.items)
			{
				out.add(new Ask(x.name, x.ids, x.quantity, x.here, x.maybe, false, false, l.title));
			}
		}
		return out;
	}
}
