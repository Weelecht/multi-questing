package com.osrsquestplanner;

import java.util.HashMap;
import java.util.Map;

/** A picture of the route at one moment, for the side panel: that runs on another thread than the game. */
class View
{
	final Route route;
	final int at;
	private final Tracker.Tick[] ticks;
	/** Null at the end of the route. */
	final Shown shown;
	final boolean canUndo;
	final boolean bankSeen;
	private final Map<String, String> questStates;
	/** Whether the plan is in step with the game, or what was corrected last; or a word about a quest in which the game does not tell. */
	String sync;
	/** For the lines of achievement diaries: what the game says, done or open; null for other lines and before the game was looked at. */
	private final Boolean[] diary;
	/** Things to get that lie in the bank, and trips and journeys that are passed over because the player has what they are for. */
	private final java.util.BitSet inBank = new java.util.BitSet();
	private final java.util.BitSet idle = new java.util.BitSet();

	View(Tracker t, Shown shown, Map<String, String> questStates, boolean bankSeen)
	{
		route = t.route;
		at = t.position();
		ticks = new Tracker.Tick[route.lines.size()];
		for (int i = 0; i < ticks.length; i++)
		{
			ticks[i] = t.tick(i);
		}
		diary = new Boolean[ticks.length];
		for (int i = 0; i < ticks.length; i++)
		{
			diary[i] = t.diary(i);
			inBank.set(i, t.inBank(i));
			idle.set(i, t.idle(i));
		}
		this.shown = shown;
		this.questStates = new HashMap<>(questStates);
		this.canUndo = t.canUndo();
		this.bankSeen = bankSeen;
	}

	Tracker.Tick tick(int line)
	{
		return ticks[line];
	}

	/** A few words for a line of an achievement diary about what the game says, or nothing. */
	String diary(int line)
	{
		return diary[line] == null ? "" : diary[line] ? " (done in the game)" : " (open in the game)";
	}

	static final String IN_BANK = ": in your bank. Take it out, no need to get it.";
	static final String IDLE = " (you have what this is for)";

	/**
	 * A line as the list in the side panel has it. Something to get that lies in the bank is not named in the route's words, which say
	 * to buy, make or pick it up; and a trip for things that the player has says so.
	 */
	String words(int line)
	{
		Line l = route.lines.get(line);
		if (ticks[line] == Tracker.Tick.OPEN && inBank.get(line))
		{
			return (l.toCarry() > 1 ? l.toCarry() + " " : "") + l.item + IN_BANK;
		}
		return (l.step == null ? "" : l.step.n + ". ") + l.text + (ticks[line] == Tracker.Tick.OPEN && idle.get(line) ? IDLE : "");
	}

	/** The stop you are at, or one past the last. */
	int stop()
	{
		return at < ticks.length ? route.lines.get(at).stop : route.stops();
	}

	/** Lines of this stop that are no longer open. */
	int closed(int stop)
	{
		int n = 0;
		for (int i = route.firstLine(stop); i < route.endLine(stop); i++)
		{
			n += ticks[i] == Tracker.Tick.OPEN ? 0 : 1;
		}
		return n;
	}

	int closed()
	{
		int n = 0;
		for (Tracker.Tick t : ticks)
		{
			n += t == Tracker.Tick.OPEN ? 0 : 1;
		}
		return n;
	}

	/** "3 of 14 steps, started" */
	String quest(String name)
	{
		int all = 0;
		int closed = 0;
		for (int i = 0; i < ticks.length; i++)
		{
			Line l = route.lines.get(i);
			if (l.kind == Line.Kind.STEP && l.title.equals(name))
			{
				all++;
				closed += ticks[i] == Tracker.Tick.OPEN ? 0 : 1;
			}
		}
		String state = questStates.get(name);
		return closed + " of " + all + " steps" + (state == null ? "" : ", " + state);
	}
}
