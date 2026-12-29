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

	View(Tracker t, Shown shown, Map<String, String> questStates, boolean bankSeen)
	{
		route = t.route;
		at = t.position();
		ticks = new Tracker.Tick[route.lines.size()];
		for (int i = 0; i < ticks.length; i++)
		{
			ticks[i] = t.tick(i);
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
