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
		/** Found, bought, made or given in the quest itself: nothing to bring. */
		final boolean here;
		final Bag.Have have;
		/** How many the player has, wherever they are. */
		final int owned;

		Need(String name, int quantity, boolean maybe, int[] ids, Bag bag)
		{
			this(name, quantity, maybe, false, ids, bag);
		}

		Need(String name, int quantity, boolean maybe, boolean here, int[] ids, Bag bag)
		{
			this.name = name;
			this.quantity = quantity;
			this.maybe = maybe;
			this.here = here;
			have = bag.have(ids, quantity);
			owned = bag.owned(ids);
		}

		/** How to show it: something the quest hands you is not missing before you get it. */
		Bag.Have look()
		{
			return here && have == Bag.Have.MISSING && owned == 0 ? Bag.Have.UNKNOWN : have;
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
					return owned > 0 ? owned + " of " + quantity : here ? IN_QUEST : bankSeen ? "missing" : "not with you";
				default:
					return here ? IN_QUEST : "check";
			}
		}
	}

	/** Who guides inside the quest now. */
	static class Lead
	{
		static final Lead OURS = new Lead(false, null, false, null, false, null);

		/** Quest Helper guides this quest, so we mark nothing in it and show the plan alone. */
		final boolean helper;
		/** Quest Helper's name for the quest that it guides, or null. */
		final String quest;
		/** Quest Helper told us that it shows this quest. Without that we do not know its step either. */
		final boolean told;
		/** Quest Helper cannot be told what to show, and this part of the plan has just begun: the name of the quest to open there by hand. Else null. */
		final String open;
		/** The player chose something else in Quest Helper: the route waits. */
		final boolean paused;
		final String chosen;
		/** The quest's number says that this part is probably over. */
		final boolean probablyOver;
		/** Why our own steps are shown where Quest Helper should guide, in words for the player. Else null. */
		final String fallback;

		/** For a Quest Helper that says what it shows, or with open that never says a word. */
		Lead(boolean helper, String open, boolean paused, String chosen, boolean probablyOver, String fallback)
		{
			this(helper, open, helper && open == null, open, paused, chosen, probablyOver, fallback);
		}

		Lead(boolean helper, String quest, boolean told, String open, boolean paused, String chosen, boolean probablyOver, String fallback)
		{
			this.helper = helper;
			this.quest = quest;
			this.told = told;
			this.open = open;
			this.paused = paused;
			this.chosen = chosen;
			this.probablyOver = probablyOver;
			this.fallback = fallback;
		}

		private boolean same(Lead o)
		{
			return helper == o.helper && told == o.told && paused == o.paused && probablyOver == o.probablyOver && Objects.equals(quest, o.quest) && Objects.equals(open, o.open) && Objects.equals(chosen, o.chosen) && Objects.equals(fallback, o.fallback);
		}
	}

	final Lead lead;
	final Line line;
	final String title;
	final String stop;
	/** The number of the stop, a point, and the number of this line at the stop: "12.3". While Quest Helper guides: of the line where this part begins. */
	final String number;
	/** The number of the last stop. */
	final int stops;
	final String place;
	final String text;
	/**
	 * While Quest Helper guides: the last step to do before the route goes somewhere else. Then everything in here is about the whole part
	 * of the quest and stays the same from its first step to its last, wherever our own count of the steps stands inside it.
	 */
	final String until;
	/** Our rating of the whole quest, 0 to 5, or -1 when there is none for this line. */
	final int danger;
	/** The monsters of the step in the box; while Quest Helper guides, of this whole part of the quest. Those to kill come first. */
	final List<Guide.Foe> foes;
	/** The same. */
	final List<Guide.Foe> allFoes;
	/** Whether this step is a fight; while Quest Helper guides, whether there is one in this part. */
	final boolean fight;
	/** Why the place is not certain, or null. */
	final String about;
	/** Which way to go, or null. */
	final String way;
	/**
	 * What to have. While Quest Helper guides: only what to bring for this whole part of the quest, without what is found, bought, made or
	 * given in the quest itself. That is Quest Helper's to show.
	 */
	final List<Need> needs;
	final List<String> answers;
	/** What to look at before this part of the quest: levels and other demands. */
	final String check;
	/** What comes after this, or null at the end. */
	final Next next;
	/** Whether something to buy or pick up comes first, and where. Set by the plugin, which knows the shop and bank windows. */
	Goal goal = Goal.STEP;
	/** The coins to have for the lines up to the next bank, as a sentence, or null. Set by the plugin. */
	String coins;
	/** That sentence only says that all is well. */
	boolean coinsQuiet;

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
	 * While Quest Helper guides this is about the whole part of the quest up to the next change, not about one step.
	 * theirs: the step of ours that Quest Helper shows, or null. It changes nothing in here: the plan does not depend on a step inside the quest.
	 */
	static Shown of(Tracker t, Bag bag, Spot here, Lead lead, Guide.Step theirs)
	{
		return of(t, bag, here, lead, theirs, false);
	}

	/** looking: the player turned to another step than the one Quest Helper is at. Then this is about that one step, in our own words. */
	static Shown of(Tracker t, Bag bag, Spot here, Lead lead, Guide.Step theirs, boolean looking)
	{
		Line l = t.current();
		if (l == null)
		{
			return null;
		}
		// Also while the route waits for a player who does another quest: no step of ours comes up inside a quest that Quest Helper has.
		// Not for a line with our own text only, such as a task of a diary: see PlannerRoutePlugin.lead.
		boolean part = (lead.helper || (lead.paused && !l.helpers.isEmpty())) && !looking && (l.kind != Line.Kind.STEP || l.step != null);
		int start = part ? t.route.startOfRun(t.position()) : t.position();
		Line head = t.route.lines.get(start);
		RouteFile.Stop stop = t.route.stop(head);
		Spot spot = l.spot;
		List<Need> needs = new ArrayList<>();
		if (l.kind == Line.Kind.PICKUP)
		{
			needs.add(new Need(l.item, Math.max(l.quantity, l.stock), false, l.ids, bag));
		}
		int end = part ? t.route.endOfRun(t.position()) : t.position() + 1;
		Map<String, Guide.Item> items = new LinkedHashMap<>();
		Map<String, Guide.Foe> foes = new LinkedHashMap<>();
		boolean fight = false;
		// Every step of the part, ticked or not: what is shown must not change with our own count of the steps.
		for (int i = start; i < end; i++)
		{
			Guide.Step step = t.route.lines.get(i).step;
			if (step == null)
			{
				continue;
			}
			fight |= step.fight;
			step.foes.forEach(x -> foes.merge(x.name + x.level, x, (a, b) -> a.must ? a : b));
			if (part)
			{
				step.items.stream().filter(x -> !x.here).forEach(x -> items.merge(x.name, x, (a, b) -> a.quantity >= b.quantity ? a : b));
			}
			else
			{
				step.items.forEach(x -> items.put(x.name, x));
			}
		}
		items.values().forEach(i -> needs.add(new Need(i.name, i.quantity, i.maybe, i.here, i.ids, bag)));
		List<Guide.Foe> met = sorted(foes.values());
		String check = null;
		if (head.visit >= 0)
		{
			List<String> checks = new ArrayList<>();
			for (RouteFile.Goal g : stop.visits.get(head.visit).check)
			{
				checks.add(g.skill + " " + g.level);
			}
			check = checks.isEmpty() ? null : String.join(", ", checks);
		}
		return new Shown(lead, l, l.title, stop.n + "." + (start - t.route.firstLine(head.stop) + 1), t.route.file.stops.get(t.route.stops() - 1).n, stop.place + (stop.area.isEmpty() || stop.area.equals(stop.place) ? "" : ", " + stop.area), l.text, part && l.kind == Line.Kind.STEP ? t.route.lines.get(end - 1).text : null,
			l.quest == null || l.quest.danger == null ? -1 : l.quest.danger, met, met, fight,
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

	/** The text for the box: the line's own, or what to do about an item that is in the bank already. */
	String words()
	{
		return goal.text() != null && goal.get == line ? goal.text() : text;
	}

	static final String ITEMS = "Items needed:";
	/** The heading while Quest Helper guides: only what does not come from the quest itself. */
	static final String BRING = "Bring:";
	static final String IN_QUEST = "in the quest";

	String itemsHeading()
	{
		return until != null ? BRING : ITEMS;
	}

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
		if (o == null || line != o.line || !goal.same(o.goal) || !Objects.equals(coins, o.coins) || !Objects.equals(until, o.until) || !lead.same(o.lead) || (next == null ? o.next != null : !next.same(o.next)) || needs.size() != o.needs.size())
		{
			return false;
		}
		for (int i = 0; i < needs.size(); i++)
		{
			if (needs.get(i).have != o.needs.get(i).have || needs.get(i).owned != o.needs.get(i).owned || !needs.get(i).name.equals(o.needs.get(i).name))
			{
				return false;
			}
		}
		return true;
	}
}
