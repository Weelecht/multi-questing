package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Everything to say about the current line, for the box on screen and the side panel. No RuneLite in here. */
class Shown
{
	static class Need
	{
		final String name;
		final int quantity;
		final boolean maybe;
		final Bag.Have have;
		/** How many the player has, wherever they are. */
		final int owned;

		Need(String name, int quantity, boolean maybe, int[] ids, Bag bag)
		{
			this.name = name;
			this.quantity = quantity;
			this.maybe = maybe;
			have = bag.have(ids, quantity);
			owned = bag.owned(ids);
		}

		String label()
		{
			return (quantity > 1 ? quantity + " " : "") + name + (maybe ? " (not always)" : "");
		}

		/** bankSeen: whether we know the bank; until then "missing" is only half the story. */
		String state(boolean bankSeen)
		{
			switch (have)
			{
				case CARRIED:
					return "have";
				case NOTED:
					return "noted";
				case BANK:
					return "in bank";
				case MISSING:
					return owned > 0 ? owned + " of " + quantity : bankSeen ? "missing" : "not with you";
				default:
					return "check";
			}
		}
	}

	/** Who shows the way now. */
	static class Lead
	{
		static final Lead OURS = new Lead(false, false, false, null, false);

		/** Quest Helper shows this quest, so we mark nothing. */
		final boolean helper;
		/** Quest Helper was asked and does not answer. */
		final boolean silent;
		/** The player chose something else in Quest Helper: the route waits. */
		final boolean paused;
		final String chosen;
		/** The quest's number says that this part is probably over. */
		final boolean probablyOver;

		Lead(boolean helper, boolean silent, boolean paused, String chosen, boolean probablyOver)
		{
			this.helper = helper;
			this.silent = silent;
			this.paused = paused;
			this.chosen = chosen;
			this.probablyOver = probablyOver;
		}

		private boolean same(Lead o)
		{
			return helper == o.helper && silent == o.silent && paused == o.paused && probablyOver == o.probablyOver && Objects.equals(chosen, o.chosen);
		}
	}

	final Lead lead;
	final Line line;
	final String title;
	final String stop;
	/** The number of the stop, a point, and the number of this line at the stop: "12.3". */
	final String number;
	/** The number of the last stop. */
	final int stops;
	final String place;
	final String text;
	/** While Quest Helper leads: the last step to do before the route goes somewhere else. */
	final String until;
	/** Our rating of the whole quest, 0 to 5, or -1 when there is none for this line. */
	final int danger;
	/** The monsters of the step in the box, and, while Quest Helper leads, of the step it shows if that is in this part too. Those to kill come first. */
	final List<Guide.Foe> foes;
	/** The monsters of everything that is shown: the same, or those of this whole part of the quest while Quest Helper leads. */
	final List<Guide.Foe> allFoes;
	/** Whether this step is a fight. */
	final boolean fight;
	/** Why the place is not certain, or null. */
	final String about;
	/** Which way to go, or null. */
	final String way;
	final List<Need> needs;
	final List<String> answers;
	/** What to look at before this part of the quest: levels and other demands. */
	final String check;
	/** What comes after this, or null at the end. */
	final Next next;

	private Shown(Lead lead, Line line, String title, String number, int stops, String place, String text, String until, int danger, List<Guide.Foe> foes, List<Guide.Foe> allFoes, boolean fight, String about, String way, List<Need> needs, List<String> answers, String check, Next next)
	{
		this.lead = lead;
		this.until = until;
		this.line = line;
		this.title = title;
		this.number = number;
		this.stops = stops;
		this.place = place;
		this.stop = "Stop " + number.substring(0, number.indexOf('.')) + " of " + stops + ": " + place;
		this.text = text;
		this.danger = danger;
		this.foes = foes;
		this.allFoes = allFoes;
		this.fight = fight;
		this.about = about;
		this.way = way;
		this.needs = needs;
		this.answers = answers;
		this.check = check;
		this.next = next;
	}

	/** @return null at the end of the route */
	static Shown of(Tracker t, Bag bag, Spot here)
	{
		return of(t, bag, here, Lead.OURS, null);
	}

	/**
	 * theirs: the step of ours that Quest Helper shows, or null when we do not know or it is not in this part of the route.
	 * While Quest Helper leads this is about the whole part of the quest up to the next change, not about one step. */
	static Shown of(Tracker t, Bag bag, Spot here, Lead lead, Guide.Step theirs)
	{
		return of(t, bag, here, lead, theirs, false);
	}

	/** looking: the player turned to another step than the one Quest Helper is at. Then this is about that one step, in our own words. */
	static Shown of(Tracker t, Bag bag, Spot here, Lead lead, Guide.Step theirs, boolean looking)
	{
		boolean part = lead.helper && !looking;
		Line l = t.current();
		if (l == null)
		{
			return null;
		}
		RouteFile.Stop stop = t.route.stop(l);
		Spot spot = l.spot;
		List<Need> needs = new ArrayList<>();
		if (l.kind == Line.Kind.PICKUP)
		{
			needs.add(new Need(l.item, Math.max(l.quantity, l.stock), false, l.ids, bag));
		}
		int end = part ? t.route.endOfRun(t.position()) : t.position() + 1;
		Map<String, Guide.Item> items = new LinkedHashMap<>();
		Map<String, Guide.Foe> foes = new LinkedHashMap<>();
		for (int i = t.position(); i < end; i++)
		{
			Guide.Step step = t.route.lines.get(i).step;
			if (step != null && (!part || t.tick(i) == Tracker.Tick.OPEN))
			{
				step.foes.forEach(x -> foes.merge(x.name + x.level, x, (a, b) -> a.must ? a : b));
			}
			if (step != null && t.tick(i) == Tracker.Tick.OPEN)
			{
				step.items.forEach(x -> items.merge(x.name, x, (a, b) -> a.quantity >= b.quantity ? a : b));
			}
			else if (step != null && !part)
			{
				step.items.forEach(x -> items.put(x.name, x));
			}
		}
		items.values().forEach(i -> needs.add(new Need(i.name, i.quantity, i.maybe, i.ids, bag)));
		// Always those of the step in the box. The step of Quest Helper may add to them, but never takes a warning away.
		List<Guide.Foe> met = new ArrayList<>(l.step == null ? Collections.emptyList() : l.step.foes);
		boolean fight = l.fight();
		if (part && theirs != null && theirs != l.step)
		{
			theirs.foes.stream().filter(x -> met.stream().noneMatch(o -> o.name.equals(x.name) && o.level == x.level)).forEach(met::add);
			fight |= theirs.fight;
		}
		String check = null;
		if (l.visit >= 0)
		{
			List<String> checks = new ArrayList<>();
			for (RouteFile.Goal g : stop.visits.get(l.visit).check)
			{
				checks.add(g.skill + " " + g.level);
			}
			check = checks.isEmpty() ? null : String.join(", ", checks);
		}
		return new Shown(lead, l, l.title, stop.n + "." + (t.position() - t.route.firstLine(l.stop) + 1), t.route.file.stops.get(t.route.stops() - 1).n, stop.place + (stop.area.isEmpty() || stop.area.equals(stop.place) ? "" : ", " + stop.area), l.text, part && l.kind == Line.Kind.STEP ? t.route.lines.get(end - 1).text : null,
			l.quest == null || l.quest.danger == null ? -1 : l.quest.danger, sorted(met), sorted(foes.values()), fight,
			spot == null || spot.exact ? null : "The place is approximate" + (spot.near == null || spot.near.isEmpty() ? "." : ": about here, " + spot.near + "."),
			spot == null ? null : spot.from(here), Collections.unmodifiableList(needs), l.step == null ? Collections.emptyList() : l.step.chat, check,
			Next.of(t, bag, part, theirs, needs));
	}

	static List<Guide.Foe> sorted(Collection<Guide.Foe> foes)
	{
		List<Guide.Foe> out = new ArrayList<>(foes);
		out.sort((a, b) -> a.must != b.must ? (a.must ? -1 : 1) : b.level - a.level);
		return Collections.unmodifiableList(out);
	}

	static final String ITEMS = "Items needed:";

	/** Something to get that is in the bank already. Only when the route says how many are needed: else the planner may have counted the bank. */
	boolean inBank()
	{
		return line.kind == Line.Kind.PICKUP && line.stock > 0 && needs.get(0).have == Bag.Have.BANK;
	}

	/** Whether the marks in the game are ours. */
	boolean ours()
	{
		return !lead.helper && !lead.paused;
	}

	static String cut(String s, int most)
	{
		if (s == null || s.length() <= most)
		{
			return s;
		}
		int space = s.lastIndexOf(' ', most - 3);
		return s.substring(0, space > most / 2 ? space : most - 3) + "...";
	}

	/** Whether two of these look the same, apart from the way to go. */
	boolean same(Shown o)
	{
		if (o == null || line != o.line || !Objects.equals(until, o.until) || !lead.same(o.lead) || (next == null ? o.next != null : !next.same(o.next)) || needs.size() != o.needs.size())
		{
			return false;
		}
		for (int i = 0; i < needs.size(); i++)
		{
			if (needs.get(i).have != o.needs.get(i).have || needs.get(i).owned != o.needs.get(i).owned)
			{
				return false;
			}
		}
		return true;
	}
}
