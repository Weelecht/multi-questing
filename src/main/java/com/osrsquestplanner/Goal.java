package com.osrsquestplanner;

/**
 * What the player should head for right now, when something to buy or pick up comes before the step it is for. As long as it is not with
 * them, the shop or the item's place is the only goal: no path, transport or map sign for what comes after it. No RuneLite in here.
 */
class Goal
{
	enum Kind
	{
		/** The current line as the route has it: nothing comes before it. */
		STEP,
		/** Something to buy or pick up. */
		GET,
		/** It is in the bank, or carried as notes: take it out there. */
		BANK
	}

	/** This close to the shop or the item, the way there is of no more use. */
	static final int AT = 6;
	/** Once there, a few steps around do not bring the path back. */
	static final int STILL_AT = 10;

	final Kind kind;
	/** The pickup, or null for a step. */
	final Line get;
	/** Where the path and the map lead, or null: the player is there, or we do not know where it is. */
	final Spot spot;
	/** The place of the pickup itself, also once the player is there. For the marks in the world. */
	final Spot place;
	/** The player stands at the shop or the item, or has the shop's window open. */
	final boolean there;
	/** Nothing of what comes after this may show: no path, transport, teleport or map sign for it. */
	final boolean holds;
	/** How many more to buy, pick up or take out. */
	final int more;
	/** One more line for the box, or null. */
	final String note;
	/** What the player goes on with afterwards, in a few words, or null. */
	final String then;
	/**
	 * For something to get of which the player has a part already: the line's words with the amount that is still to get. For something
	 * that lies in the bank: what to call it there. Else null.
	 */
	final String part;

	private Goal(Kind kind, Line get, Spot spot, Spot place, boolean there, boolean holds, int more, String note, String then)
	{
		this(kind, get, spot, place, there, holds, more, note, then, null);
	}

	private Goal(Kind kind, Line get, Spot spot, Spot place, boolean there, boolean holds, int more, String note, String then, String part)
	{
		this.part = part;
		this.kind = kind;
		this.get = get;
		this.spot = spot;
		this.place = place;
		this.there = there;
		this.holds = holds;
		this.more = more;
		this.note = note;
		this.then = then;
	}

	static final Goal STEP = new Goal(Kind.STEP, null, null, null, false, false, 0, null, null);

	/**
	 * before: the goal of a tick ago, so that standing at the edge of "there" does not flicker. shopOpen: a shop's window is open.
	 * bankOpen: the bank's window is open. bank: where the nearest bank is, or null when we do not know. option: the menu option that opens
	 * this pickup's shop or works the thing it is made at, or null. seen: for a pickup that the route gives no place, where the nearest
	 * furnace, wheel or tree of the right kind stands in what the game shows, or null.
	 */
	static Goal of(Tracker t, Facts facts, Goal before, boolean shopOpen, boolean bankOpen, Spot bank, String option, Spot seen)
	{
		Line get = t.toGetFirst();
		if (get == null)
		{
			return STEP;
		}
		Line after = t.after(get);
		String then = after == null ? null : "Then: " + Next.action(after);
		Spot here = facts.here();
		// What we cannot see or cannot place must never hold the player back: it is said, and the route goes on as before.
		if (get.has().length == 0)
		{
			return new Goal(Kind.GET, get, null, get.spot, false, false, 0, "The plugin cannot see this item. Press Done when you have it.", then);
		}
		int carried = facts.carried(get.has());
		int owned = facts.owned(get.has());
		if (get.banked(facts))
		{
			int more = get.toCarry() - carried;
			// Not the very item that the route names, but one that the quest takes in its place: say so, since the name is the route's.
			String item = get.ids.length > 0 && get.alike.length > 0 && facts.owned(get.ids) < get.toCarry() ? get.item + " or what serves as one" : get.item;
			boolean notes = owned > carried && !facts.bankSeen();
			String note = bankOpen ? "Take " + more + " out of the bank: you have " + (more > 1 ? "them" : "it") + " there."
				: notes ? "You carry this as bank notes. Swap " + more + " at a bank." : "You have this in the bank. Take " + more + " out: no need to get it again.";
			String out = more > 1 ? "Take " + more + " out" : "Take it out";
			// With a bank on the route before it is used, it is taken out there: nothing holds the player now.
			if (!bankOpen && !t.neededBeforeBank(t.route.lines.indexOf(get)))
			{
				return new Goal(Kind.BANK, get, null, null, false, false, more, item + " is in your bank. It is not needed before the next bank.", then, item);
			}
			if (!bankOpen && t.bankOnTheWay(get))
			{
				return new Goal(Kind.BANK, get, null, null, false, false, more, item + " is in your bank. " + out + " at the bank in " + t.route.stop(get).place + ".", then, item);
			}
			// Never held without a way to go: with no bank near, it is only said.
			if (!bankOpen && bank == null)
			{
				return new Goal(Kind.BANK, get, null, null, false, false, more,
					notes ? "You carry " + item + " as bank notes. Swap them at the next bank you pass." : item + " is in your bank, and no bank is near. " + out + " at the next bank you pass.", then, item);
			}
			boolean there = bankOpen || (here != null && bank.distance(here) <= reach(before, get));
			return new Goal(Kind.BANK, get, there ? null : bank, bank, there, true, more, note, then, item);
		}
		Spot place = get.spot != null ? get.spot : seen;
		if (place == null)
		{
			// Done on the spot, or nobody knows where: said in one line, and the way goes on to the stop as before.
			return new Goal(Kind.GET, get, null, null, false, false, 0, onTheSpot(get), then);
		}
		// What the player has already is not got again, wherever it is: with 3 of 5 in the bank, 2 are to get.
		int more = Math.max(1, get.toGet(owned, carried));
		boolean there = shopOpen || (here != null && here.plane == place.plane && place.distance(here) <= reach(before, get));
		// Not a second time when the line's own words say what to choose or to use.
		String note = option == null || get.says ? null : "Choose " + option + (there ? "." : " there.");
		return new Goal(Kind.GET, get, there ? null : place, place, there, true, more, note, then, part(get, more, owned, carried));
	}

	/** "Buy 2 Rope at Ned's Handmade Rope. You have 3 already, in your bank." Null when the line's own amount is right. */
	private static String part(Line get, int more, int owned, int carried)
	{
		int have = get.stock > 0 ? owned : carried;
		if (have <= 0 || more >= Math.max(1, get.quantity))
		{
			return null;
		}
		int away = Math.max(0, have - carried);
		String had = " You have " + have + " already" + (away >= have ? ", in your bank" : away > 0 ? ", " + away + " of them in your bank" : "");
		// Words that say how a thing is made, with what the whole amount takes, stay as they are: one sentence more says the rest.
		return get.lead == null || get.tail == null ? get.text + had + ": " + more + " more to " + (get.make ? "make" : "get") + "." : get.say(more) + had + ".";
	}

	/** For a pickup without a place: one more line, or null when the line's own words say how it is made. */
	static String onTheSpot(Line get)
	{
		if (!get.make)
		{
			// A tree or a rock of its kind is near every place the route sends the player for it.
			return get.says ? null : get.gather && !get.from.isEmpty() ? "Get it here: " + get.from + "." : "Where to get this is not known. Press Done when you have it.";
		}
		// How it is made is the line itself. With nothing known about it, only that it is done here.
		return get.uses.isEmpty() && get.from.isEmpty() ? "Make it here. Press Done when you have it." : null;
	}

	/** "A", "A and B", "A, B and C". */
	private static String list(java.util.List<String> names)
	{
		int n = names.size();
		return n == 1 ? names.get(0) : String.join(", ", names.subList(0, n - 1)) + " and " + names.get(n - 1);
	}

	private static int reach(Goal before, Line get)
	{
		return before != null && before.there && before.get == get ? STILL_AT : AT;
	}

	/** What the box says in place of the line's own text, or null to leave that. */
	String text()
	{
		// What lies in the bank is never asked for in the line's own words, which say to buy, make or pick it up: while it is the thing
		// to do now the words are to take it out, and else that it is in the bank and where it is taken out.
		return kind == Kind.BANK ? (holds ? "Take " + (more > 1 ? more + " " : "") + (part == null ? get.item : part) + " out of the bank." : note) : part;
	}

	/**
	 * This line is something to get that lies in the bank, and nobody is sent to a bank for it right now: nothing of it is marked at its
	 * shop or on the ground, and no path or arrow leads there. The box says where it is taken out.
	 */
	boolean waits(Line line)
	{
		return kind == Kind.BANK && get == line && !holds;
	}

	boolean same(Goal o)
	{
		return o != null && kind == o.kind && get == o.get && there == o.there && holds == o.holds && more == o.more && java.util.Objects.equals(note, o.note) && java.util.Objects.equals(then, o.then) && java.util.Objects.equals(part, o.part)
			&& (spot == null ? o.spot == null : spot.same(o.spot));
	}
}
