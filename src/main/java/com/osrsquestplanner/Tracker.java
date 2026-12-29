package com.osrsquestplanner;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Your place in the route and what is ticked. No RuneLite in here, so it can be tested without the game. */
class Tracker
{
	enum Tick
	{
		OPEN, DONE, SKIPPED
	}

	/** You have arrived when you are this close to the middle of a stop, or to one of its steps. */
	static final int ARRIVED = 20;
	private static final int UNDO = 100;
	private static final String VERSION = "1";

	final Route route;
	private final Tick[] ticks;
	private int at;
	/** Set when the player goes back: the game would pass a finished line again at once, so wait there for the player. */
	private boolean held;
	private boolean inside;
	/** How far the game's signs reached a tick ago. A sign counts only when it is still there the next tick. */
	private int reach = -1;
	/** How many of the items to pick up were carried when this line came up, or -1. */
	private int before = -1;
	/** Whether the bank was part of that count. */
	private boolean beforeBank;
	/** Pickups further on that the player needs no more: what they are for is there already. */
	private final BitSet spare = new BitSet();
	/** Lines that were passed without the game's own word for it. Quest Helper may bring these back. */
	private final BitSet guessed = new BitSet();
	/** Lines that Quest Helper brought back: what we see ourselves is not enough for these any more. */
	private final BitSet doubted = new BitSet();
	private final Deque<Past> history = new ArrayDeque<>();

	private static class Past
	{
		private final int at;
		private final Tick[] ticks;

		private Past(int at, Tick[] ticks)
		{
			this.at = at;
			this.ticks = ticks.clone();
		}
	}

	Tracker(Route route)
	{
		this.route = route;
		ticks = new Tick[route.lines.size()];
		Arrays.fill(ticks, Tick.OPEN);
	}

	/** The line to do now, or null at the end. */
	Line current()
	{
		return at < ticks.length ? route.lines.get(at) : null;
	}

	/** The open line after this one, or null. */
	Line next()
	{
		int i = at >= ticks.length ? at : todo(at + 1);
		return i < ticks.length ? route.lines.get(i) : null;
	}

	/** The next open lines after the one at this index, at most n. */
	List<Line> ahead(int from, int n)
	{
		List<Line> out = new ArrayList<>();
		for (int i = from < ticks.length ? todo(from + 1) : from; i < ticks.length && out.size() < n; i = todo(i + 1))
		{
			out.add(route.lines.get(i));
		}
		return out;
	}

	/** Quest Helper's names for what comes now; for a journey, for the quest at its end. */
	List<String> helpers()
	{
		Line l = current();
		if (l != null && l.kind == Line.Kind.TRAVEL && at + 1 < ticks.length && route.lines.get(at + 1).stop == l.stop)
		{
			l = route.lines.get(at + 1);
		}
		return l == null ? Collections.emptyList() : l.helpers;
	}

	int position()
	{
		return at;
	}

	Tick tick(int line)
	{
		return ticks[line];
	}

	boolean canUndo()
	{
		return !history.isEmpty();
	}

	int count(Tick t)
	{
		return (int) Arrays.stream(ticks).filter(x -> x == t).count();
	}

	void done()
	{
		leave(Tick.DONE);
	}

	/** Tick everything up to the end of this run of steps in one quest, and go on with what comes after it. */
	void finishRun()
	{
		leaveRun(Tick.DONE);
	}

	/** As finishRun, but the steps stay marked as skipped. */
	void skipRun()
	{
		leaveRun(Tick.SKIPPED);
	}

	private void leaveRun(Tick t)
	{
		if (at >= ticks.length)
		{
			return;
		}
		remember();
		int end = route.endOfRun(at);
		for (int i = at; i < end; i++)
		{
			ticks[i] = ticks[i] == Tick.OPEN ? t : ticks[i];
		}
		go(open(end), false);
	}

	/** As finishRun, but because Quest Helper has gone on. Not while the player looks back at something. @return whether it moved */
	boolean passRun()
	{
		if (held || at >= ticks.length || route.lines.get(at).kind != Line.Kind.STEP)
		{
			return false;
		}
		finishRun();
		return true;
	}

	/** Whether the quest's number says that this run is probably over. */
	boolean runProbablyOver(Facts facts)
	{
		if (at >= ticks.length || route.lines.get(at).kind != Line.Kind.STEP)
		{
			return false;
		}
		Line last = route.lines.get(route.endOfRun(at) - 1);
		return last.step != null && last.quest != null && last.step.hint > 0 && number(last, facts) >= last.step.hint;
	}

	static int number(Line l, Facts facts)
	{
		return l.quest.varbit != null ? facts.varbit(l.quest.varbit) : l.quest.varp != null ? facts.varp(l.quest.varp) : 0;
	}

	void skip()
	{
		leave(Tick.SKIPPED);
	}

	private void leave(Tick t)
	{
		if (at >= ticks.length)
		{
			return;
		}
		remember();
		ticks[at] = t;
		go(open(at + 1), false);
	}

	/** One line back, to look at it again. Its tick stays. */
	void back()
	{
		if (at > 0)
		{
			remember();
			go(at - 1, true);
		}
	}

	/** Turn to the next or previous line in the box, without ticking anything. */
	void page(boolean forward)
	{
		jump(forward ? at + 1 : at - 1);
	}

	/** Whether the player turned to one step inside a part of a quest, and not just to that part. */
	boolean inside()
	{
		return inside;
	}

	void jump(int line)
	{
		if (line >= 0 && line < ticks.length && line != at)
		{
			remember();
			int start = route.startOfRun(line);
			boolean step = line > start || (at < ticks.length && route.startOfRun(at) == start);
			go(line, true);
			inside = step;
		}
	}

	/** Tick a line in the list, or take its tick away. */
	void toggle(int line)
	{
		if (line < 0 || line >= ticks.length)
		{
			return;
		}
		remember();
		boolean open = ticks[line] == Tick.OPEN;
		ticks[line] = open ? Tick.DONE : Tick.OPEN;
		if (line == at)
		{
			go(open ? open(at + 1) : at, !open);
		}
	}

	/** Take back the last thing that happened, whether you or the game did it. */
	void undo()
	{
		Past p = history.pollLast();
		if (p != null)
		{
			System.arraycopy(p.ticks, 0, ticks, 0, ticks.length);
			go(p.at, true);
		}
	}

	private void remember()
	{
		history.addLast(new Past(at, ticks));
		if (history.size() > UNDO)
		{
			history.removeFirst();
		}
	}

	private int open(int from)
	{
		int i = from;
		while (i < ticks.length && ticks[i] != Tick.OPEN)
		{
			i++;
		}
		return i;
	}

	/** As open, but without what the player has already. */
	int todo(int from)
	{
		int i = open(from);
		while (i < ticks.length && spare.get(i))
		{
			i = open(i + 1);
		}
		return i;
	}

	/** Once a game tick: which pickups are needless with what the player has now. They come back when that changes. */
	void look(Facts facts)
	{
		spare.clear();
		for (int i = 0; i < ticks.length; i++)
		{
			if (route.lines.get(i).owned(facts))
			{
				spare.set(i);
			}
		}
	}

	/** Everything still to get at the stop of the current line. */
	List<Line> toGet()
	{
		List<Line> out = new ArrayList<>();
		for (int i = at < ticks.length ? route.firstLine(route.lines.get(at).stop) : at; i < ticks.length && route.lines.get(i).stop == route.lines.get(at).stop; i++)
		{
			if (route.lines.get(i).kind == Line.Kind.PICKUP && ticks[i] == Tick.OPEN && !spare.get(i))
			{
				out.add(route.lines.get(i));
			}
		}
		return out;
	}

	private void go(int line, boolean hold)
	{
		at = line;
		held = hold;
		inside = false;
		reach = -1;
		before = -1;
	}

	/**
	 * Once a game tick: pass every line, from the current one on, that the game shows to be done. A line that it cannot show stops this:
	 * only the player knows. Every sign has to be there two ticks in a row.
	 * @return whether the place in the route changed
	 */
	boolean advance(Facts facts)
	{
		return advance(facts, -1, false);
	}

	/**
	 * theirs: the line that Quest Helper is at for certain, or -1. Every line before it is done.
	 * seen: whether we saw the player do what the current line asks for
	 */
	boolean advance(Facts facts, int theirs, boolean seen)
	{
		if (at >= ticks.length)
		{
			return false;
		}
		Line now = route.lines.get(at);
		boolean picked = false;
		if (now.step != null && now.step.take.length > 0)
		{
			int carried = facts.carried(now.step.take);
			picked = before >= 0 && carried > before;
			before = before < 0 ? carried : Math.min(before, carried);
		}
		if (now.kind == Line.Kind.PICKUP && now.stock > 0 && now.ids.length > 0)
		{
			// Got here, also when we do not know what else there is, such as a bank that was not opened yet.
			int owned = facts.owned(now.ids);
			if (beforeBank != facts.bankSeen())
			{
				before = -1;
				beforeBank = facts.bankSeen();
			}
			picked = before >= 0 && owned >= before + now.quantity;
			before = before < 0 ? owned : Math.min(before, owned);
		}
		boolean did = picked || (seen && !doubted.get(at));
		if (held)
		{
			// Free again as soon as the line is really open, so that finishing it a second time counts.
			held = ticks[at] != Tick.OPEN || proven(now, facts) || did || theirs > at;
			return false;
		}
		int end = at;
		while (end < ticks.length && (ticks[end] != Tick.OPEN || (end == at && did) || end < theirs || proven(route.lines.get(end), facts)))
		{
			end++;
		}
		int sure = Math.min(end, reach);
		if (sure <= at)
		{
			reach = end;
			return false;
		}
		remember();
		for (int i = at; i < sure; i++)
		{
			if (ticks[i] == Tick.OPEN)
			{
				ticks[i] = Tick.DONE;
				guessed.set(i, !proven(route.lines.get(i), facts));
			}
		}
		go(sure, false);
		reach = end;
		return true;
	}

	/**
	 * Quest Helper is at a line that was ticked too soon, or that has to be done again, such as after leaving a cave: go back to it. Not when
	 * the player ticked it, looks at something else, or the game itself says that it is done.
	 * @return whether it moved
	 */
	boolean putBack(int line, Facts facts)
	{
		if (held || line < 0 || line >= at || !guessed.get(line) || ticks[line] != Tick.DONE || open(line) < at || proven(route.lines.get(line), facts))
		{
			return false;
		}
		remember();
		ticks[line] = Tick.OPEN;
		guessed.clear(line);
		doubted.set(line);
		go(line, false);
		return true;
	}

	/** Whether the game shows that this line is behind you. */
	boolean proven(Line l, Facts facts)
	{
		switch (l.kind)
		{
			case TRAVEL:
				return near(l, facts.here()) || stepsProven(l.stop, facts);
			case PICKUP:
				return l.stock > 0 ? l.owned(facts) : l.ids.length > 0 && facts.carried(l.ids) >= l.quantity;
			case TRAIN:
				return l.level > 0 && facts.level(l.skill) >= l.level;
			default:
				return stepProven(l, facts);
		}
	}

	private static boolean stepProven(Line l, Facts facts)
	{
		if (l.step == null || l.quest == null)
		{
			return false;
		}
		if (l.step.done > 0 && number(l, facts) >= l.step.done)
		{
			return true;
		}
		return l.quest.id != null && facts.finished(l.quest.id);
	}

	private boolean near(Line l, Spot here)
	{
		if (here == null)
		{
			return false;
		}
		for (int i = route.firstLine(l.stop); i < route.endLine(l.stop); i++)
		{
			Spot s = route.lines.get(i).spot;
			if (s != null && s.distance(here) <= ARRIVED)
			{
				return true;
			}
		}
		return false;
	}

	/** Travelling to a stop where everything is done already has no use. */
	private boolean stepsProven(int stop, Facts facts)
	{
		boolean any = false;
		for (int i = route.firstLine(stop); i < route.endLine(stop); i++)
		{
			Line l = route.lines.get(i);
			if (l.kind == Line.Kind.TRAVEL)
			{
				continue;
			}
			if (l.kind == Line.Kind.TRAIN || (ticks[i] == Tick.OPEN && !(l.kind == Line.Kind.PICKUP ? l.owned(facts) : stepProven(l, facts))))
			{
				return false;
			}
			any = true;
		}
		return any;
	}

	/**
	 * Keep the ticks of an older route: a step or a training with the same name stays ticked. You start at the first line that is not.
	 * A journey or a pickup is named after its place only, and a new route can go to the same place for something else. So those are only
	 * kept in the same route, and at a stop where all steps are behind you.
	 */
	void takeOver(Tracker old)
	{
		boolean same = route.lines.size() == old.route.lines.size() && IntStream.range(0, ticks.length).allMatch(i -> route.lines.get(i).key.equals(old.route.lines.get(i).key));
		Map<String, Tick> known = new HashMap<>();
		for (int i = 0; i < old.ticks.length; i++)
		{
			if (old.ticks[i] != Tick.OPEN)
			{
				known.put(old.route.lines.get(i).key, old.ticks[i]);
			}
		}
		for (int i = 0; i < ticks.length; i++)
		{
			if (same || lasting(route.lines.get(i)))
			{
				ticks[i] = known.getOrDefault(route.lines.get(i).key, ticks[i]);
			}
		}
		for (int s = 0; s < route.stops(); s++)
		{
			int from = route.firstLine(s);
			int to = route.endLine(s);
			if (IntStream.range(from, to).anyMatch(i -> lasting(route.lines.get(i))) && IntStream.range(from, to).allMatch(i -> !lasting(route.lines.get(i)) || ticks[i] != Tick.OPEN))
			{
				for (int i = from; i < to; i++)
				{
					ticks[i] = known.getOrDefault(route.lines.get(i).key, ticks[i]);
				}
			}
		}
		go(open(0), false);
	}

	/** Once done it is done, wherever it stands in a route. */
	private static boolean lasting(Line l)
	{
		return l.kind == Line.Kind.STEP || l.kind == Line.Kind.TRAIN;
	}

	/** Your place and ticks as one short line of text. */
	String save()
	{
		return String.join(";", VERSION, String.valueOf(ticks.length), String.valueOf(at), bits(Tick.DONE), bits(Tick.SKIPPED));
	}

	private String bits(Tick t)
	{
		BitSet b = new BitSet();
		for (int i = 0; i < ticks.length; i++)
		{
			b.set(i, ticks[i] == t);
		}
		return Base64.getEncoder().encodeToString(b.toByteArray());
	}

	/** @return false when the text is damaged or belongs to another route; nothing has changed then */
	boolean restore(String saved)
	{
		String[] p = saved == null ? new String[0] : saved.split(";", -1);
		if (p.length != 5 || !VERSION.equals(p[0]) || !String.valueOf(ticks.length).equals(p[1]))
		{
			return false;
		}
		int place;
		BitSet done;
		BitSet skipped;
		try
		{
			place = Integer.parseInt(p[2]);
			done = BitSet.valueOf(Base64.getDecoder().decode(p[3]));
			skipped = BitSet.valueOf(Base64.getDecoder().decode(p[4]));
		}
		catch (IllegalArgumentException e)
		{
			return false;
		}
		if (place < 0 || place > ticks.length || done.length() > ticks.length || skipped.length() > ticks.length)
		{
			return false;
		}
		for (int i = 0; i < ticks.length; i++)
		{
			ticks[i] = done.get(i) ? Tick.DONE : skipped.get(i) ? Tick.SKIPPED : Tick.OPEN;
		}
		history.clear();
		go(place, place < ticks.length && ticks[place] != Tick.OPEN);
		return true;
	}
}
