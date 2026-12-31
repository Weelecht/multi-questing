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
	static final String HOME = "Your own house";
	static class Need
	{
		/** Where a piece of a set is that is not worn; the furthest away comes first. */
		private enum Where
		{
			MISSING, BANK, PUT_ON, WITH, QUEST
		}

		final String name;
		final int quantity;
		final boolean maybe;
		/** Found, bought, made or given in the quest itself: nothing to bring. */
		final boolean here;
		final Bag.Have have;
		/** How many the player has, wherever they are. */
		final int owned;
		/** What it is for, in a few words, for the list of a bank visit: "for Ratcatchers, stop 9". Else null. */
		String note;
		/** The step wants it worn, not only carried. */
		final boolean toWear;
		/** A tool that must be worn is with the player, but not on them. */
		boolean wear;
		/** Something to wear: it says "wearing" once it is on. A tool in the hand, or a thing that no step wants worn, says "have" as before. */
		boolean forWear;
		/** How many of it are worn or held now; for a set, how many of its pieces. */
		final int worn;
		/** For things worn together, which are one line: each of them. Else empty. */
		final List<Need> pieces;
		/** What a piece is called inside the line of its set: "platelegs". */
		private String piece;
		/** Another outfit of the same list is worn in full: this one waits its turn, and nothing says to put it on. */
		private boolean waits;
		private final boolean known;

		Need(String name, int quantity, boolean maybe, int[] ids, Bag bag)
		{
			this(name, quantity, maybe, false, ids, bag);
		}

		/** One thing of a bank visit's list. */
		Need(Needs.Row row, Bag bag)
		{
			this(row.name, row.quantity, false, false, false, row.ids, bag, row.cast);
			note = row.why.isEmpty() ? null : row.why;
		}

		Need(String name, int quantity, boolean maybe, boolean here, int[] ids, Bag bag)
		{
			this(name, quantity, maybe, here, false, ids, bag);
		}

		/** One thing that a step asks for. */
		Need(Guide.Item i, Bag bag)
		{
			this(i.name, i.quantity, i.maybe, i.here, i.wear, i.ids, bag);
			forWear = i.wear || i.set != null;
		}

		private Need(String name, int quantity, boolean maybe, boolean here, boolean toWear, int[] ids, Bag bag)
		{
			this(name, quantity, maybe, here, toWear, ids, bag, false);
		}

		/** ready: it is there whatever the item numbers say, as the runes of a spell are. */
		private Need(String name, int quantity, boolean maybe, boolean here, boolean toWear, int[] ids, Bag bag, boolean ready)
		{
			this.name = name;
			this.quantity = quantity;
			this.maybe = maybe;
			this.here = here;
			this.toWear = toWear;
			forWear = toWear;
			have = ready ? Bag.Have.CARRIED : bag.have(ids, quantity);
			owned = ready ? quantity : bag.owned(ids);
			worn = bag.worn(ids);
			known = ready || ids.length > 0;
			pieces = Collections.emptyList();
		}

		/** Things that are worn together, as one line: "Ardougne knight disguise". */
		private Need(String name, List<Need> pieces)
		{
			this.name = name;
			this.pieces = Collections.unmodifiableList(pieces);
			quantity = 1;
			maybe = false;
			known = true;
			boolean quest = true;
			boolean put = false;
			int all = 0;
			int on = 0;
			Bag.Have worst = Bag.Have.CARRIED;
			for (Need p : pieces)
			{
				quest &= p.here;
				put |= p.toWear;
				all = Bag.plus(all, p.owned);
				on += p.isWorn() ? 1 : 0;
				// What the quest still hands out is not missing.
				Bag.Have h = p.inQuest() ? Bag.Have.CARRIED : p.have;
				worst = h != Bag.Have.UNKNOWN && h.compareTo(worst) > 0 ? h : worst;
			}
			here = quest;
			toWear = put;
			forWear = true;
			owned = all;
			worn = on;
			have = worst;
			// "Ardougne knight helm" in the "Ardougne knight disguise" is the helm; "Steel platelegs" there the platelegs.
			// "Robe of Elidinis (top)" in the "Robe of Elidinis" is the top.
			String whole = name + " ";
			String head = name.contains(" ") ? name.substring(0, name.lastIndexOf(' ')) + " " : null;
			for (Need p : pieces)
			{
				String last = p.name.substring(p.name.lastIndexOf(' ') + 1);
				boolean alone = pieces.stream().filter(o -> o.name.endsWith(last)).count() == 1;
				String s = p.name.startsWith(whole) && p.name.length() > whole.length() ? p.name.substring(whole.length())
					: head != null && p.name.startsWith(head) && p.name.length() > head.length() ? p.name.substring(head.length()) : alone ? last.toLowerCase() : p.name;
				p.piece = s.length() > 2 && s.startsWith("(") && s.endsWith(")") ? s.substring(1, s.length() - 1) : s;
			}
		}

		/**
		 * The things of one list as lines: each by itself, and those that are worn together (Guide.Item.set) as one line. bring: the list
		 * names only what to have with you, as while Quest Helper guides: then what the quest still hands out is left off, and a set of
		 * which every piece is still to come as well.
		 */
		static List<Need> list(Collection<Guide.Item> items, Bag bag, boolean bring)
		{
			Map<String, List<Need>> sets = new LinkedHashMap<>();
			for (Guide.Item i : items)
			{
				if (i.set != null && i.ids.length > 0 && !i.maybe)
				{
					sets.computeIfAbsent(i.set, k -> new ArrayList<>()).add(new Need(i, bag));
				}
			}
			// One piece is no set, and an outfit that the quest has yet to hand out in full is nothing to bring.
			sets.values().removeIf(p -> p.size() < 2 || p.stream().allMatch(Need::inQuest));
			List<Need> out = new ArrayList<>();
			List<Need> lines = new ArrayList<>();
			for (Guide.Item i : items)
			{
				boolean piece = i.set != null && i.ids.length > 0 && !i.maybe;
				List<Need> pieces = piece ? sets.remove(i.set) : null;
				if (pieces != null)
				{
					Need set = new Need(i.set, pieces);
					lines.add(set);
					out.add(set);
				}
				else if (!(piece && lines.stream().anyMatch(s -> s.name.equals(i.set))) && !(bring && i.here))
				{
					out.add(new Need(i, bag));
				}
			}
			// Two outfits in one list are worn one after the other: while one is on, the other only has to be with you.
			boolean dressed = lines.stream().anyMatch(Need::isWorn);
			for (Need s : lines)
			{
				s.waits = dressed && !s.isWorn();
				s.pieces.forEach(p -> p.waits = s.waits);
			}
			return out;
		}

		/** Whether this line is about that thing: by its own name, or as a piece of its set. */
		boolean names(Guide.Item i)
		{
			return name.equals(i.name) || pieces.stream().anyMatch(p -> p.name.equals(i.name));
		}

		/** All of it is worn or held. */
		boolean isWorn()
		{
			return pieces.isEmpty() ? known && worn >= Math.max(1, quantity) : worn == pieces.size();
		}

		/** The quest hands it out or has it made, and the player has none yet. */
		private boolean inQuest()
		{
			return here && owned == 0;
		}

		/** With the player, but not on, where the step wants it worn. */
		private boolean toPutOn()
		{
			return pieces.isEmpty() && (wear || (toWear && !waits && have == Bag.Have.CARRIED && !isWorn()));
		}

		private Where where()
		{
			return inQuest() ? Where.QUEST : have == Bag.Have.CARRIED ? (toPutOn() ? Where.PUT_ON : Where.WITH) : have == Bag.Have.NOTED || have == Bag.Have.BANK ? Where.BANK : Where.MISSING;
		}

		/** For a set: the pieces that are not on, by where they are. */
		private Map<Where, List<String>> off()
		{
			Map<Where, List<String>> out = new java.util.EnumMap<>(Where.class);
			for (Need p : pieces)
			{
				if (!p.isWorn())
				{
					out.computeIfAbsent(p.where(), k -> new ArrayList<>()).add(p.piece);
				}
			}
			return out;
		}

		/**
		 * How to show it: something the quest hands you is not missing before you get it. Something to put on shows like something that
		 * is not quite there yet (as notes are): with you, but one thing is still to do.
		 */
		Bag.Have look()
		{
			if (!pieces.isEmpty())
			{
				Map<Where, List<String>> off = off();
				return off.isEmpty() ? Bag.Have.CARRIED : off.containsKey(Where.MISSING) ? Bag.Have.MISSING : off.containsKey(Where.BANK) ? Bag.Have.BANK
					: off.containsKey(Where.PUT_ON) ? Bag.Have.NOTED : off.containsKey(Where.WITH) || worn > 0 ? Bag.Have.CARRIED : Bag.Have.UNKNOWN;
			}
			if (toPutOn())
			{
				return Bag.Have.NOTED;
			}
			return here && have == Bag.Have.MISSING && owned == 0 ? Bag.Have.UNKNOWN : have;
		}

		String label()
		{
			return (quantity > 1 ? quantity + " " : "") + name + (maybe ? " (not always)" : "");
		}

		/** bankSeen: whether we know the bank; until then "missing" is only half the story. For a set: "wearing 2 of 3, put on the platelegs". */
		String state(boolean bankSeen)
		{
			String more = more(bankSeen);
			return more == null ? brief(bankSeen) : brief(bankSeen) + ", " + more;
		}

		/** The state in a word or two; for a set that is partly on "wearing 2 of 3", and more(bankSeen) has the rest. */
		String brief(boolean bankSeen)
		{
			if (!pieces.isEmpty())
			{
				if (isWorn())
				{
					return WEARING;
				}
				Map<Where, List<String>> off = off();
				if (worn > 0 || off.size() > 1)
				{
					return "wearing " + worn + " of " + pieces.size();
				}
				// Nothing on and all in one place: as for a single thing.
				switch (off.keySet().iterator().next())
				{
					case BANK:
						return "in bank";
					case PUT_ON:
						return PUT_ON;
					case WITH:
						return "with you";
					case QUEST:
						return IN_QUEST;
					default:
						return bankSeen ? "missing" : "not with you";
				}
			}
			if (forWear && isWorn())
			{
				return WEARING;
			}
			if (toPutOn())
			{
				return PUT_ON;
			}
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

		/** For a set that is partly on, or whose pieces are in different places: what is still lacking, the furthest away first. Else null. */
		String more(boolean bankSeen)
		{
			if (pieces.isEmpty() || isWorn())
			{
				return null;
			}
			Map<Where, List<String>> off = off();
			if (worn == 0 && off.size() < 2)
			{
				return null;
			}
			List<String> said = new ArrayList<>();
			for (Map.Entry<Where, List<String>> e : off.entrySet())
			{
				List<String> n = e.getValue();
				String names = n.size() > 3 ? n.size() + " pieces" : n.size() == 1 ? n.get(0) : String.join(", ", n.subList(0, n.size() - 1)) + " and " + n.get(n.size() - 1);
				switch (e.getKey())
				{
					case MISSING:
						said.add(names + (bankSeen ? " missing" : " not with you"));
						break;
					case BANK:
						said.add(names + " in bank");
						break;
					case PUT_ON:
						said.add("put on " + (n.size() > 3 ? "" : "the ") + names);
						break;
					case WITH:
						said.add(names + " with you");
						break;
					default:
						said.add((n.size() > 2 ? "the rest" : names) + " " + IN_QUEST);
				}
			}
			return String.join("; ", said);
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
		/** The player pressed "Pause the route": Quest Helper is left alone, and nothing of ours shows. */
		final boolean paused;
		/** The quest that the player looks at in Quest Helper, picked there by their own hand, while the plan is somewhere else. Else null. */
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

	/** What the Stuck button has found out, for the box: places to choose from, or a move that can be taken back. See Stuck. */
	static class Where
	{
		static final Where NONE = new Where(null, Collections.emptyList(), false, Collections.emptyList());

		/** Over the places, or beside the button that takes a move back; null for nothing. */
		final String words;
		/** The places, such as "Monkey Madness I, step 7". */
		final List<String> places;
		/** What to do there, for the words beside the mouse. */
		final List<String> tips;
		/** The plan was moved, and one press takes that back. */
		final boolean undo;

		Where(String words, List<String> places, boolean undo, List<String> tips)
		{
			this.words = words;
			this.places = places;
			this.undo = undo;
			this.tips = tips;
		}

		boolean same(Where o)
		{
			return undo == o.undo && Objects.equals(words, o.words) && places.equals(o.places);
		}
	}

	/**
	 * The Switch button of the box and the side panel, as the plugin sees it at this moment. It only says Switch while Quest Helper is not
	 * on the quest of the plan. At all other times it is the Stuck button, which looks where the player is.
	 */
	static class Switch
	{
		static final Switch NONE = new Switch(null, false, false, null);

		/** Quest Helper's name for the quest that a press goes to. Null when there is nothing to switch to: then the button is grey. */
		final String quest;
		/** Quest Helper is not known to be on that quest, and there is no fight: time to press. */
		final boolean due;
		/** Draw the eye to the button with a slow pulse: it is due, and the player has not switched the pulse off. */
		final boolean flash;
		/** A word for some seconds after a press, or null. */
		final String said;
		/** The button is Stuck now, not Switch. */
		final boolean stuck;

		Switch(String quest, boolean due, boolean flash, String said)
		{
			this(quest, due, flash, said, quest == null || !due);
		}

		Switch(String quest, boolean due, boolean flash, String said, boolean stuck)
		{
			this.quest = quest;
			this.due = due;
			this.flash = flash;
			this.said = said;
			this.stuck = stuck;
		}

		/** What the button says. */
		String label()
		{
			return stuck ? StepOverlay.STUCK : StepOverlay.SWITCH;
		}

		boolean same(Switch o)
		{
			return due == o.due && flash == o.flash && stuck == o.stuck && Objects.equals(quest, o.quest) && Objects.equals(said, o.said);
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
	/** What the box is about, for its top line: the title, or on a journey what it leads to. */
	String heading;
	/** While Quest Helper guides: the one step to do now, inside this part of the quest. Null when nobody knows. Set by the plugin. */
	String now;
	static final String NOW = "Now: ";
	/** Our rating of the whole quest, 0 to 5, or -1 when there is none for this line. */
	final int danger;
	/** The monsters of the step in the box; while Quest Helper guides, of this whole part of the quest. Those to kill come first. */
	final List<Guide.Foe> foes;
	/** The same. */
	final List<Guide.Foe> allFoes;
	/** Whether this step is a fight; while Quest Helper guides, whether there is one in this part. */
	final boolean fight;
	/** While Quest Helper guides: whether the one step to do now is dangerous, where foes and fight are about the whole part. Set by the plugin. */
	boolean nowDanger;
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

	/** One line of the route on how the thing of this line is got, for the small text, or null. Not while it waits in the bank. */
	String hint()
	{
		Line l = goal.get != null ? goal.get : line;
		return l == null || l.hint == null || goal.kind == Goal.Kind.BANK ? null : l.hint;
	}

	/** For something a monster drops: who to kill, how many are there, and whether one lies on the floor. Null for everything else. Set by the plugin. */
	Hunt hunt;
	/** The coins to have for the lines up to the next bank, as a sentence, or null. Set by the plugin. */
	String coins;
	/** That sentence only says that all is well. */
	boolean coinsQuiet;
	/** A word about the dramen or lunar staff for a fairy ring or Zanaris, or null. The plugin sets it from what the game shows: see Staff.remind. */
	Staff.Hint staff;
	/**
	 * What the coming lines need that is not with the player, up to the next bank: see Needs. For a bank visit this is its own list; for
	 * any other line the plugin sets it, which knows where the banks are.
	 */
	Needs ahead = Needs.NOTHING;
	/** What the step, or this part of the quest, only gathers, and how many of it are there: see Gather. */
	List<Gather.Count> gathered = Collections.emptyList();
	/** Whether the player stands at a bank or has it open: then is the moment to take things out. Set by the plugin. */
	boolean atBank;
	/** The Switch button. Set by the plugin, which knows what Quest Helper said. */
	Switch toSwitch = Switch.NONE;
	/** The player has a pet with them that this quest refuses: what to do about it. Else null. Set by the plugin. */
	String pet;
	/** What the Stuck button found out. Set by the plugin. */
	Where where = Where.NONE;
	/**
	 * For a Quest Helper that cannot be told: the quest to close there by hand, because the plan does something else now and it would go
	 * on pointing at the quest. Said once at the change, for a short while. Else null. Set by the plugin.
	 */
	String close;
	/** The lines whose items the list in the box names, from the first to one past the last: Needs says none of those a second time there. */
	int listFrom = -1;
	int listTo = -1;
	/** For every thing the player has: when the route needs it, and what can go into the bank. Set by the plugin; null when that is switched off. */
	Stock stock;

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
		// A task of a diary that Quest Helper shows and leads to. It may be another task of this stop than the one the plan stands at:
		// then the box names the one that Quest Helper shows, so that the two never point at different things.
		Line led = lead.helper ? t.led() : null;
		// Also while the route is paused: no step of ours comes up inside a quest that Quest Helper has.
		// Not for a line with our own text only, such as a task of a diary: see PlannerRoutePlugin.lead.
		boolean part = (lead.helper || (lead.paused && !l.helpers.isEmpty())) && !looking && (l.kind != Line.Kind.STEP || l.step != null);
		int start = part ? t.route.startOfRun(t.position()) : t.position();
		Line head = t.route.lines.get(start);
		RouteFile.Stop stop = t.route.stop(head);
		Spot spot = l.spot;
		List<Need> needs = new ArrayList<>();
		if (l.kind == Line.Kind.PICKUP)
		{
			needs.add(new Need(l.item, Math.max(l.quantity, l.stock), false, l.has(), bag));
			// What it is made from and with, each with whether it is there. Not when that is only one way of several, and not under
			// a thing that the player owns in the amount needed: it is taken out of the bank, and nothing for it is called missing.
			boolean there = l.has().length > 0 && l.toGet(bag.owned(l.has()), bag.carried(l.has())) == 0;
			if (!l.guess && !there)
			{
				for (Line.Use u : l.uses)
				{
					Need n = new Need(u.tool ? u.name + (u.worn ? " (wear)" : " (tool)") : u.name, u.quantity, false, u.ids, bag);
					n.wear = u.worn && n.have == Bag.Have.CARRIED && bag.worn(u.ids) < 1;
					n.forWear = u.worn;
					needs.add(n);
				}
			}
		}
		// A bank visit: its list is what the game shows to be needed up to the next one, not the plan alone.
		Needs take = l.kind == Line.Kind.BANK ? Needs.of(t, Needs.have(bag), t.position(), null) : null;
		if (take != null)
		{
			// Not what the player owns none of and nobody accounts for: a quest may hand it out, and the side panel says so.
			// Nor anything at a deposit box, which gives nothing out.
			take.rows.stream().filter(r -> !r.unsure && !l.bank.box).forEach(r -> needs.add(new Need(r, bag)));
		}
		int end = part ? t.route.endOfRun(t.position()) : t.position() + 1;
		Map<String, Guide.Item> items = new LinkedHashMap<>();
		Map<String, Guide.Foe> foes = new LinkedHashMap<>();
		boolean fight = false;
		// What is made already asks for its materials no more, and what is worn says so: see Made.
		Made made = Made.of(t.route, Needs.have(bag));
		// Every step of the part, ticked or not: what is shown must not change with our own count of the steps.
		for (int i = start; i < end; i++)
		{
			Line line = t.route.lines.get(i);
			Guide.Step step = line.step;
			if (step == null)
			{
				continue;
			}
			fight |= step.fight;
			step.foes.forEach(x -> foes.merge(x.name + x.level, x, (a, b) -> a.must ? a : b));
			if (part)
			{
				// A step that made something, as the game showed, and is ticked is behind the player, also when what it made is used up since.
				// A piece of a set stays, also one that the quest still hands out: the line of the set counts all its pieces.
				for (Guide.Item x : made.items(line, t.tick(i) != Tracker.Tick.OPEN && made.was(line)))
				{
					Guide.Item old = items.get(x.name);
					if (x.here && x.set == null)
					{
						continue;
					}
					Guide.Item now = old == null ? x : Made.merge(old, x);
					if (old != null && old.set == null && now.set != null)
					{
						// Named before as a thing by itself: it takes its place among the pieces of its set.
						items.remove(x.name);
					}
					items.put(x.name, now);
				}
			}
			else
			{
				made.items(line).forEach(x -> items.put(x.name, x));
			}
		}
		needs.addAll(Need.list(items.values(), bag, part));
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
		Shown shown = new Shown(lead, l, l.title, stop.n + "." + (start - t.route.firstLine(head.stop) + 1), t.route.file.stops.get(t.route.stops() - 1).n, l.home ? HOME : stop.place + (stop.area.isEmpty() || stop.area.equals(stop.place) ? "" : ", " + stop.area), take != null ? take.words() : l.kind == Line.Kind.TRAVEL ? journey(t, l) : led != null ? led.text : l.text, part && l.kind == Line.Kind.STEP ? t.route.lines.get(end - 1).text : null,
			l.quest == null || l.quest.danger == null ? -1 : l.quest.danger, met, met, fight,
			spot == null || spot.exact ? null : "The place is approximate" + (spot.near == null || spot.near.isEmpty() ? "." : ": about here, " + spot.near + "."),
			spot == null ? null : spot.from(here), Collections.unmodifiableList(needs), l.step == null ? Collections.emptyList() : l.step.chat, check,
			led != null && led != l ? Next.then(l) : Next.of(t, bag, part, theirs, needs));
		Line goal = l.kind == Line.Kind.TRAVEL ? t.target() : null;
		shown.heading = goal == null ? l.title : goal.title;
		shown.ahead = take != null ? take : Needs.NOTHING;
		// Also the list of something to make, which names what it is made from and with.
		if (l.kind == Line.Kind.STEP || (l.kind == Line.Kind.PICKUP && !l.guess && !l.uses.isEmpty()))
		{
			shown.listFrom = start;
			shown.listTo = end;
		}
		return shown;
	}

	/**
	 * What a journey is for, when the first thing to do after it is a step of a quest or a task of a diary: "Go to Unferth in Burthorpe
	 * to start A Tail of Two Cats: Games necklace: Burthorpe." Else the journey's own words.
	 */
	static String journey(Tracker t, Line l)
	{
		Line to = t.target();
		if (to == null || to == l || to.kind != Line.Kind.STEP)
		{
			return l.text;
		}
		// Every journey up to there, in order: "Lumbridge Teleport, then Games necklace: Burthorpe".
		List<String> how = new ArrayList<>();
		for (int i = t.position(); i < t.targetAt(); i = t.todo(i + 1))
		{
			RouteFile.Stop from = t.route.stop(t.route.lines.get(i));
			how.add(from.travel != null ? from.travel : "by boat");
		}
		Guide.Step step = to.step;
		// Only a person the step itself sends you to: "Talk to Unferth in his house".
		boolean person = step != null && step.npc != null && (step.text.startsWith("Talk to " + step.npc) || step.text.startsWith("Speak to " + step.npc));
		String why = step == null ? " for " : step.n == 1 ? " to start " : " to go on with ";
		RouteFile.Stop at = t.route.stop(to);
		// Many stops are named after the person, "Oziach" in the area Edgeville: then the area says where.
		boolean named = person && at.place.toLowerCase().contains(step.npc.toLowerCase());
		String where = !person ? at.place : !named ? step.npc + " in " + at.place : step.npc + (at.area.isEmpty() || at.area.equals(at.place) ? "" : " in " + at.area);
		return "Go to " + where + why + to.title + ": " + String.join(", then ", how) + ".";
	}

	/** Before the name of the quest or diary that Quest Helper shows. */
	static final String HELPER = "Quest Helper: ";
	/** Before the name of the one to open there by hand, for a Quest Helper that cannot be told. */
	static final String OPEN = "Quest Helper: open ";
	/** After Switch was pressed with a Quest Helper that cannot be told: the quest's name is on the clipboard. */
	static final String COPIED = "Name copied. Paste it in Quest Helper's search.";
	/** While the player looks at another quest in Quest Helper than the one of the plan: its name comes between these two. */
	static final String LOOKS = "Quest Helper shows ";
	static final String RETURN = "Press Switch to return to the route.";
	/** While the route is paused, see Conductor.pause. */
	static final String PAUSED = "The route is paused.";
	static final String GO_ON = "Press Go on in the side panel.";
	/** Before the name of the quest to close in a Quest Helper that cannot be told, and the line under it. */
	static final String CLOSE = "Quest Helper: close ";
	static final String CLOSE_HOW = "Not needed now. The X on its page closes it.";

	/**
	 * Under the line that asks to open a quest in Quest Helper by hand: the shortest ways there. Quest Helper adds "Start Quest Helper"
	 * to the game's own quest list, and "Start Helper" to its list of diaries. Our Switch button copies the name for its search box.
	 */
	String openHow()
	{
		return lead.open == null ? null : openHow(lead.open);
	}

	/** quest: Quest Helper's name for it. Its diaries are named "Karamja Easy Diary". */
	static String openHow(String quest)
	{
		return "Right-click it in your " + (quest.endsWith(" Diary") ? "diary" : "quest") + " list, or press Switch.";
	}

	/**
	 * Where the box shows one line of ours and Quest Helper leads all the same: on the journey to a quest, and at a task of a diary that
	 * it shows. The line that names what to have open in Quest Helper, or null. Null as well while it shows a quest that the player
	 * picked there: then the box says that instead.
	 */
	String helperLine()
	{
		if (until != null || (line.kind != Line.Kind.TRAVEL && line.step != null))
		{
			return null;
		}
		return lead.open != null ? OPEN + lead.open : lead.helper && namesHelper() ? HELPER + lead.quest : null;
	}

	static List<Guide.Foe> sorted(Collection<Guide.Foe> foes)
	{
		List<Guide.Foe> out = new ArrayList<>(foes);
		out.sort((a, b) -> a.must != b.must ? (a.must ? -1 : 1) : b.level - a.level);
		return Collections.unmodifiableList(out);
	}

	/**
	 * The text for the box: the line's own, or what to do about an item that is in the bank already, who to kill for it, or how many are
	 * still to get when the player has a part of them.
	 */
	String words()
	{
		boolean mine = goal.get == line && goal.text() != null;
		if (mine && goal.kind == Goal.Kind.BANK)
		{
			return goal.text();
		}
		return hunt != null && hunt.get == line && hunt.text != null ? hunt.text : mine ? goal.text() : text;
	}

	/** The goal's one more line for the box, or null: not when the box says those words already. */
	String note()
	{
		return goal.note == null || goal.note.equals(words()) ? null : goal.note;
	}

	/** The foes for the red part of the box: those of the step, or the monsters to kill for a drop when they are above the player's level. */
	List<Guide.Foe> danger()
	{
		return hunt != null && hunt.danger ? hunt.foes : foes;
	}

	/**
	 * Whether the folded box is red. Never without the red part in the open box. That part stays for a whole part of a quest while Quest
	 * Helper guides; this is only for the step to do now. Not while the route is paused.
	 */
	boolean dangerNow()
	{
		return !lead.paused && (fight || !danger().isEmpty()) && (until == null || nowDanger);
	}

	/** The needs that ask for something: in the bank, missing, or to put on. The others are one line, see have. */
	List<Need> lacking(boolean bankSeen)
	{
		List<Need> out = new ArrayList<>();
		needs.stream().filter(n -> !HAVE.equals(n.state(bankSeen))).forEach(out::add);
		return out;
	}

	/** "Have: Rope, 2 Plank", or null. */
	String have(boolean bankSeen)
	{
		List<String> out = new ArrayList<>();
		needs.stream().filter(n -> HAVE.equals(n.state(bankSeen))).forEach(n -> out.add(n.label()));
		return out.isEmpty() ? null : "Have: " + String.join(", ", out.subList(0, Math.min(MOST_HAVE, out.size()))) + (out.size() > MOST_HAVE ? " and " + (out.size() - MOST_HAVE) + " more" : "");
	}

	private static final String HAVE = "have";
	private static final int MOST_HAVE = 6;

	/** The step to do now is the last one of this part: then its words are not said twice. */
	boolean last()
	{
		return now != null && until != null && bare(until).startsWith(bare(cut(now, 60)));
	}

	private static String bare(String s)
	{
		return s.toLowerCase().replaceAll("[^a-z0-9 ]", "").trim();
	}

	/** Who the current step is about, or null: with the place in a colour of its own. */
	String npc()
	{
		return line == null || line.step == null ? null : line.step.npc;
	}

	/** Quest Helper's name for what it shows, when that is not the title of the box already. */
	boolean namesHelper()
	{
		return lead.quest != null && lead.chosen == null && !lead.quest.equalsIgnoreCase(heading);
	}

	static final String ITEMS = "Items needed:";
	/** The heading while Quest Helper guides: only what does not come from the quest itself. */
	static final String BRING = "Bring:";
	static final String IN_QUEST = "in the quest";
	/** For something that is worn or held, and for what the step wants worn while it is only carried. */
	static final String WEARING = "wearing";
	static final String PUT_ON = "put it on";

	String itemsHeading()
	{
		return line.kind == Line.Kind.BANK ? BankStep.TAKE : until != null ? BRING : ITEMS;
	}

	/** "Goblin mail: 2 of 3" for each thing that is gathered here, as one text. */
	String gatheredWords()
	{
		StringBuilder b = new StringBuilder();
		gathered.forEach(c -> b.append(c.words()).append('\n'));
		return b.toString();
	}

	/** Everything that Needs has to say here, as one text. */
	String said()
	{
		StringBuilder b = new StringBuilder();
		ahead.says(atBank, true).forEach(s -> b.append(s.text).append('\n'));
		return b.toString();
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
		if (o == null || line != o.line || !toSwitch.same(o.toSwitch) || !where.same(o.where) || !Objects.equals(pet, o.pet) || !Objects.equals(close, o.close) || !text.equals(o.text) || atBank != o.atBank || !said().equals(o.said()) || !goal.same(o.goal) || !Objects.equals(coins, o.coins) || !Objects.equals(until, o.until) || !Objects.equals(now, o.now) || !lead.same(o.lead) || (next == null ? o.next != null : !next.same(o.next)) || needs.size() != o.needs.size())
		{
			return false;
		}
		for (int i = 0; i < needs.size(); i++)
		{
			if (needs.get(i).have != o.needs.get(i).have || needs.get(i).owned != o.needs.get(i).owned || needs.get(i).wear != o.needs.get(i).wear || !needs.get(i).name.equals(o.needs.get(i).name) || !needs.get(i).state(true).equals(o.needs.get(i).state(true)))
			{
				return false;
			}
		}
		return Objects.equals(staff == null ? null : staff.text, o.staff == null ? null : o.staff.text) && (hunt == null ? o.hunt == null : hunt.same(o.hunt)) && gatheredWords().equals(o.gatheredWords())
			&& Objects.equals(stock == null ? null : stock.key(), o.stock == null ? null : o.stock.key());
	}
}
