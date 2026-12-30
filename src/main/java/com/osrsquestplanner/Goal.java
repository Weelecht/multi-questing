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

	private Goal(Kind kind, Line get, Spot spot, Spot place, boolean there, boolean holds, int more, String note, String then)
	{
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
	 * this pickup's shop, or null.
	 */
	static Goal of(Tracker t, Facts facts, Goal before, boolean shopOpen, boolean bankOpen, Spot bank, String option)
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
		if (get.ids.length == 0)
		{
			return new Goal(Kind.GET, get, null, get.spot, false, false, 0, "The plugin cannot see this item. Press Done when you have it.", then);
		}
		int carried = facts.carried(get.ids);
		if (get.banked(facts))
		{
			int more = get.toCarry() - carried;
			boolean notes = facts.owned(get.ids) > carried && !facts.bankSeen();
			String note = bankOpen ? "Take " + more + " out of the bank: you have " + (more > 1 ? "them" : "it") + " there."
				: notes ? "You carry this as bank notes. Swap " + more + " at a bank." : "You have this in the bank. Take " + more + " out: no need to get it again.";
			boolean there = bankOpen || (bank != null && here != null && bank.distance(here) <= reach(before, get));
			return new Goal(Kind.BANK, get, there ? null : bank, bank, there, true, more, note, then);
		}
		if (get.spot == null)
		{
			return new Goal(Kind.GET, get, null, null, false, false, 0, "Where to get this is not known. Press Done when you have it.", then);
		}
		int more = Math.max(get.toCarry() - carried, get.stock > 0 ? get.stock - facts.owned(get.ids) : 0);
		boolean there = shopOpen || (here != null && here.plane == get.spot.plane && get.spot.distance(here) <= reach(before, get));
		String note = option == null ? null : "Choose " + option + (there ? "." : " there.");
		return new Goal(Kind.GET, get, there ? null : get.spot, get.spot, there, true, Math.max(1, more), note, then);
	}

	private static int reach(Goal before, Line get)
	{
		return before != null && before.there && before.get == get ? STILL_AT : AT;
	}

	/** What the box says in place of the line's own text, or null to leave that. */
	String text()
	{
		return kind != Kind.BANK ? null : "Take " + (more > 1 ? more + " " : "") + get.item + " out of the bank.";
	}

	boolean same(Goal o)
	{
		return o != null && kind == o.kind && get == o.get && there == o.there && holds == o.holds && more == o.more && java.util.Objects.equals(note, o.note) && java.util.Objects.equals(then, o.then)
			&& (spot == null ? o.spot == null : spot.same(o.spot));
	}
}
