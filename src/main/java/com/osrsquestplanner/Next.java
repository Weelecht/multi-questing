package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** What comes after the step in the box, in as few words as we can: what to do, what to have, and whether it is dangerous. No RuneLite in here. */
class Next
{
	private static final int LONGEST = 60;
	private static final int SHORTEST = 20;
	private static final int MOST = 3;
	/** What the guide says where the wiki only has a way to win: runelite/scripts leaves that out. */
	private static final String ONLY_A_FIGHT = "This step is a fight.";
	private static final Pattern ASIDE = Pattern.compile("\\s*[(\\[][^()\\[\\]]*[)\\]]");
	private static final Pattern SENTENCE = Pattern.compile("^.{8,}?(?<!\\b(?:St|Dr|Mr|Mrs|Ms|vs|e\\.g|i\\.e))[.!?](?=\\s|$)");
	/** Where the main thing is said. Not at a comma: that may be in the middle of a list. */
	private static final Pattern REST = Pattern.compile(",? (?:and )?then |; |,? so that | in order to | until |,? which |,? while |,? because ");

	/** On the way to a dangerous step: the journey before it. Otherwise null. */
	final String way;
	/** Empty for a dangerous step of which we know no more than that. */
	final String action;
	/** The same steps for which the box shows the red part once you are there. */
	final boolean danger;
	/** Whether there is something to kill, and not only something to look out for. */
	final boolean fight;
	/** Who is there, or null. */
	final String foes;
	/** What to have for it, without what the box asks for already and without what the quest itself hands out. */
	final List<Shown.Need> needs;
	/** While Quest Helper guides: the needs are for everything at the stop that comes next, the quests there together. */
	final boolean stop;

	/** For the box: only which quest, who and where, such as "Cold War: Larry, Rellekka". */
	final String where;

	private Next(String way, String action, boolean danger, boolean fight, String foes, List<Shown.Need> needs, boolean stop, String where)
	{
		this.where = where;
		this.way = way;
		this.action = action;
		this.danger = danger;
		this.fight = fight;
		this.foes = foes;
		this.needs = needs;
		this.stop = stop;
	}

	/** After a task of a diary that Quest Helper shows before the one the plan stands at: that one comes next. */
	static Next then(Line l)
	{
		return new Next(null, action(l), false, false, null, new ArrayList<>(), false, action(l));
	}

	/** On a journey the box names the place already: what comes next is the stop after it, unless there is danger at its end. */
	private static int after(Tracker t, int n, boolean danger)
	{
		Line now = t.current();
		if (danger || now == null || now.kind != Line.Kind.TRAVEL || t.route.lines.get(n).stop != now.stop)
		{
			return n;
		}
		int later = t.todo(t.route.endLine(now.stop));
		return later < t.route.lines.size() ? later : n;
	}

	/** Which quest, who and where. A journey is about what comes at its end. */
	private static String where(Tracker t, int n)
	{
		List<Line> lines = t.route.lines;
		Line l = lines.get(n);
		if (l.kind == Line.Kind.TRAVEL)
		{
			int there = t.todo(n + 1);
			l = there < lines.size() && lines.get(there).stop == l.stop ? lines.get(there) : l;
		}
		RouteFile.Stop stop = t.route.stop(l);
		String place = l.home ? "your own house" : stop.place + (stop.area.isEmpty() || stop.area.equals(stop.place) ? "" : ", " + stop.area);
		if (l.kind == Line.Kind.BANK)
		{
			return l.bank != null && l.bank.name != null ? l.bank.name : "bank, " + place;
		}
		if (l.kind == Line.Kind.PICKUP)
		{
			return l.item + ": " + place;
		}
		String npc = l.step == null ? null : l.step.npc;
		boolean said = npc == null || npc.isEmpty() || place.toLowerCase().contains(npc.toLowerCase());
		Line now = t.current();
		if (now != null && now.stop == l.stop && now.title.equals(l.title))
		{
			// The same quest at the same place: who, or else what.
			return l.title + ": " + (npc == null || npc.isEmpty() ? action(l) : npc);
		}
		// Many stops are named after the first person there: beside another one only the area helps.
		return l.title + ": " + (said ? place : npc + ", " + (stop.area.isEmpty() ? place : stop.area));
	}

	/** The one line of the box about what comes next, after "Next: ". */
	String line()
	{
		return where + (danger ? fight ? " (a fight)" : " (monsters around)" : "");
	}

	/**
	 * While Quest Helper guides this is what comes after the whole part of the quest, the same from its first step to its last. The monsters
	 * inside the part are in the box for all of it. asked: what the box asks for already.
	 */
	static Next of(Tracker t, Bag bag, boolean helper, Guide.Step theirs, List<Shown.Need> asked)
	{
		List<Line> lines = t.route.lines;
		int n = t.todo(helper ? t.route.endOfRun(t.position()) : t.position() + 1);
		boolean near = !helper;
		if (n >= lines.size())
		{
			return null;
		}
		Line l = lines.get(n);
		String way = null;
		if (near && l.kind == Line.Kind.TRAVEL)
		{
			// Warn before the journey: after it there may be no bank.
			int there = t.todo(n + 1);
			if (there < lines.size() && dangerous(lines.get(there)))
			{
				way = brief(l.text);
				l = lines.get(there);
			}
		}
		boolean danger = near && dangerous(l);
		List<Shown.Need> needs = new ArrayList<>();
		boolean stop = helper && !near;
		Map<String, Guide.Item> items = new LinkedHashMap<>();
		// Without the materials of what is made already: see Made.
		Made made = Made.of(t.route, Needs.have(bag));
		if (stop)
		{
			bring(t, n, items, made);
		}
		else if (l.step != null)
		{
			made.items(l).stream().filter(i -> !i.maybe && !i.here).forEach(i -> items.put(i.name, i));
		}
		List<Guide.Item> more = items.values().stream().filter(i -> asked.stream().noneMatch(a -> a.names(i))).collect(Collectors.toList());
		needs.addAll(Shown.Need.list(more, bag, true));
		String title = l.kind != Line.Kind.STEP || l.title.equals(t.goal().title) ? "" : l.title;
		// What is in the bank already is taken out, not bought.
		boolean seen = l.kind == Line.Kind.PICKUP && l.has().length > 0;
		int owned = seen ? bag.owned(l.has()) : 0;
		int carried = seen ? bag.carried(l.has()) : 0;
		boolean banked = seen && l.stock > 0 && owned >= l.stock && carried < l.toCarry();
		// With a part of them owned already, only the rest is to get: "Buy 2 Rope" when 3 of 5 are in the bank.
		String action = danger && l.text.startsWith(ONLY_A_FIGHT) ? "" : banked ? "Take " + (l.toCarry() - carried > 1 ? l.toCarry() - carried + " " : "") + l.item + " out of the bank"
			: seen && l.toGet(owned, carried) > 0 && l.toGet(owned, carried) < l.quantity ? action(l, l.toGet(owned, carried)) : action(l);
		return new Next(way, title + (title.isEmpty() || action.isEmpty() ? "" : ": ") + action, danger,
			danger && (l.fight() || l.step.foes.stream().anyMatch(f -> f.must)), danger ? foes(l.step.foes) : null, needs, stop, where(t, after(t, n, danger)));
	}

	/**
	 * What to take along for the stop where the next quest step is, from the line at this index on: the open steps of every quest there
	 * together. Without what is found or given in a quest, and without what the route itself gets on the way there.
	 */
	private static void bring(Tracker t, int from, Map<String, Guide.Item> items, Made made)
	{
		List<Line> lines = t.route.lines;
		int first = from;
		while (first < lines.size() && lines.get(first).step == null)
		{
			first = t.todo(first + 1);
		}
		if (first >= lines.size())
		{
			return;
		}
		int end = t.route.endLine(lines.get(first).stop);
		for (int i = first; i < end; i++)
		{
			Guide.Step s = lines.get(i).step;
			if (s != null && t.tick(i) == Tracker.Tick.OPEN)
			{
				made.items(lines.get(i)).stream().filter(x -> !x.maybe && !x.here).forEach(x -> items.merge(x.name, x, Made::merge));
			}
		}
		for (int i = from; i < end; i++)
		{
			Line got = lines.get(i);
			if (got.kind == Line.Kind.PICKUP && t.tick(i) == Tracker.Tick.OPEN)
			{
				items.values().removeIf(x -> x.name.equalsIgnoreCase(got.item) || IntStream.of(x.ids).anyMatch(id -> IntStream.of(got.ids).anyMatch(o -> o == id)));
			}
		}
	}

	static boolean dangerous(Line l)
	{
		return l.fight() || (l.step != null && !l.step.foes.isEmpty());
	}

	private static String foes(List<Guide.Foe> all)
	{
		List<Guide.Foe> foes = Shown.sorted(all);
		String some = foes.stream().limit(MOST).map(f -> f.name + (f.level > 0 ? " (level " + f.level + ")" : "")).collect(Collectors.joining(", "));
		return foes.isEmpty() ? null : some + (foes.size() > MOST ? " and " + (foes.size() - MOST) + " more" : "");
	}

	static String action(Line l)
	{
		return action(l, l.quantity);
	}

	/** n: for something to get, how many. */
	static String action(Line l, int n)
	{
		// "Buy 2 Rope": where comes later, and the map shows it.
		return l.kind == Line.Kind.PICKUP ? l.text.substring(0, l.text.indexOf(' ') + 1) + (n > 1 ? n + " " : "") + l.item : brief(l.text);
	}

	/** The first thing that a text says to do. Dots show where a sentence was cut in the middle. */
	static String brief(String text)
	{
		String s = text;
		for (int i = 0; i < 2; i++)
		{
			s = ASIDE.matcher(s).replaceAll("");
		}
		s = s.replaceAll("\\s+", " ").trim();
		if (s.length() < 4)
		{
			s = text.trim();
		}
		Matcher m = SENTENCE.matcher(s);
		if (m.find())
		{
			s = m.group();
		}
		s = bare(s);
		if (s.length() <= LONGEST)
		{
			return s;
		}
		int cut = -1;
		for (m = REST.matcher(s); m.find() && m.start() <= LONGEST; )
		{
			cut = m.start() >= SHORTEST ? m.start() : cut;
		}
		return cut > 0 ? bare(s.substring(0, cut)) : Shown.cut(s, LONGEST);
	}

	private static String bare(String s)
	{
		return s.replaceAll("[\\s.,:;]+$", "");
	}

	/** The items in one line, such as "2 Rope, Egg", or null for none. */
	String items()
	{
		return needs.isEmpty() ? null : needs.stream().limit(MOST).map(Shown.Need::label).collect(Collectors.joining(", ")) + (needs.size() > MOST ? " and " + (needs.size() - MOST) + " more" : "");
	}

	/** How it is with the item that is furthest away. */
	Bag.Have have()
	{
		Bag.Have worst = Bag.Have.CARRIED;
		for (Shown.Need n : needs)
		{
			worst = n.have == Bag.Have.UNKNOWN || n.have.compareTo(worst) <= 0 ? worst : n.have;
		}
		return worst;
	}

	boolean same(Next o)
	{
		return o != null && danger == o.danger && stop == o.stop && where.equals(o.where) && action.equals(o.action) && Objects.equals(way, o.way) && Objects.equals(foes, o.foes) && Objects.equals(items(), o.items()) && have() == o.have();
	}
}
