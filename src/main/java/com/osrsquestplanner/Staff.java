package com.osrsquestplanner;

import java.util.function.Supplier;

/**
 * The staff that a fairy ring and the door to Zanaris ask for. The wiki on Fairy ring and Zanaris: a dramen staff or a lunar staff has to be in your hand.
 * After the elite Lumbridge & Draynor diary the rings need none; the door of the shed in Lumbridge Swamp still does, but a ring leads into Zanaris then.
 * The route marks the stops where the staff has to be with you (RouteFile.Stop.staff); the rule itself is here, in one place.
 */
final class Staff
{
	static final int DRAMEN = 772;
	static final int LUNAR = 9084;
	/** The lunar staff while Lunar Diplomacy makes it at the altars (Lunar staff - pt1 to pt3). The wiki on it: unfinished at any stage it still works as a dramen staff for fairy rings and the shed. */
	static final int[] PARTS = {9091, 9092, 9093};
	/** Everything that counts as the staff: both staffs and the part-made one. */
	static final int[] IDS = {DRAMEN, LUNAR, PARTS[0], PARTS[1], PARTS[2]};
	/** The elite Lumbridge & Draynor diary: all tasks done (the number Shortest Path goes by), or its reward claimed (diary-values.json). Either will do. */
	static final int DIARY_DONE = 4498;
	static final int DIARY_CLAIMED = 4538;
	/** Zanaris on the game's own map. */
	private static final int[] ZANARIS = {2304, 4352, 2495, 4479};
	static final String RING = "ring";
	static final String DOOR = "zanaris";

	enum State
	{
		/** No staff is needed: the diary. */
		FREE,
		/** In your hand. */
		WORN,
		/** In the bag: wield it before the ring or the door. */
		CARRIED,
		/** Not with you, but you own one: it is in the bank or you carry it as a note. */
		BANK,
		/** The bank was seen and there is none. */
		MISSING,
		/** Not with you, and the bank was never opened. */
		UNKNOWN
	}

	static final class Hint
	{
		final String text;
		/** There is no staff at all: more than a reminder. */
		final boolean missing;

		Hint(String text, boolean missing)
		{
			this.text = text;
			this.missing = missing;
		}
	}

	private Staff()
	{
	}

	/** Whether fairy rings work without a staff for this player. */
	static boolean free(Facts f)
	{
		return f.varbit(DIARY_DONE) == 1 || f.varbit(DIARY_CLAIMED) == 1;
	}

	/** For a fairy ring. */
	static State state(Facts f)
	{
		return free(f) ? State.FREE : door(f);
	}

	/** For the door of the shed in Lumbridge Swamp, which no diary opens. */
	static State door(Facts f)
	{
		if (f.worn(IDS) > 0)
		{
			return State.WORN;
		}
		if (f.carried(IDS) > 0)
		{
			return State.CARRIED;
		}
		if (f.owned(IDS) > 0)
		{
			return State.BANK;
		}
		return f.bankSeen() ? State.MISSING : State.UNKNOWN;
	}

	static boolean inZanaris(Spot s)
	{
		return s != null && s.x >= ZANARIS[0] && s.x <= ZANARIS[2] && s.y >= ZANARIS[1] && s.y <= ZANARIS[3];
	}

	/**
	 * What to say at this line, or null. Nothing while the staff is in your hand or the diary is done. In the bag is enough until the ride or the door itself;
	 * not with you is said from the stop where the route takes it out of the bank, so that you do not leave without it.
	 * game: asked only when the route marks this stop.
	 */
	static Hint remind(Route route, Line line, Supplier<? extends Facts> game)
	{
		RouteFile.Stop stop = line == null ? null : route.stop(line);
		RouteFile.StaffUse use = stop == null ? null : stop.staff;
		if (use == null)
		{
			return null;
		}
		Facts f = game.get();
		State s = f == null ? State.FREE : state(f);
		if (s == State.FREE || s == State.WORN)
		{
			return null;
		}
		boolean door = DOOR.equals(use.why);
		boolean here = use.at == stop.n;
		// At the stop itself the ride is the travel line, and the door lies behind you once you are in Zanaris.
		boolean over = here && (door ? inZanaris(f.here()) : line.kind != Line.Kind.TRAVEL);
		if (over || (s == State.CARRIED && !here))
		{
			return null;
		}
		String what = door ? "the door to Zanaris" : "the fairy ring" + (use.code == null || use.code.isEmpty() ? "" : " " + use.code);
		if (s == State.CARRIED)
		{
			return new Hint("Wield your dramen or lunar staff: " + what + " works only with it in your hand.", false);
		}
		String when = here ? "" : " at stop " + use.at;
		if (s == State.MISSING)
		{
			return new Hint("You have no dramen or lunar staff, and " + what + when + " needs one in your hand. Cut a dramen branch under Entrana and carve it with a knife.", true);
		}
		return new Hint((s == State.BANK ? "Take your dramen or lunar staff from the bank" : "Your dramen or lunar staff is not with you: take it along") + " and wield it for " + what + when + ".", false);
	}
}
