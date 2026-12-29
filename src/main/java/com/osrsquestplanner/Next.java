package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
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
	/** What to have for it, without what the box asks for already. */
	final List<Shown.Need> needs;

	private Next(String way, String action, boolean danger, boolean fight, String foes, List<Shown.Need> needs)
	{
		this.way = way;
		this.action = action;
		this.danger = danger;
		this.fight = fight;
		this.foes = foes;
		this.needs = needs;
	}

	/**
	 * While Quest Helper leads this is what comes after the whole part, unless the very next step in it is dangerous.
	 * theirs: the step that Quest Helper shows, or null. asked: what the box asks for already.
	 */
	static Next of(Tracker t, Bag bag, boolean helper, Guide.Step theirs, List<Shown.Need> asked)
	{
		List<Line> lines = t.route.lines;
		int end = helper ? t.route.endOfRun(t.position()) : t.position() + 1;
		int from = t.position();
		for (int i = from; theirs != null && i < end; i++)
		{
			from = lines.get(i).step == theirs ? i : from;
		}
		int n = t.todo(from + 1);
		boolean near = true;
		if (n < end && !dangerous(lines.get(n)))
		{
			n = t.todo(end);
			near = false;
		}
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
		if (l.step != null)
		{
			l.step.items.stream().filter(i -> !i.maybe && asked.stream().noneMatch(a -> a.name.equals(i.name))).forEach(i -> needs.add(new Shown.Need(i.name, i.quantity, false, i.ids, bag)));
		}
		String title = l.kind != Line.Kind.STEP || l.title.equals(t.current().title) ? "" : l.title;
		String action = danger && l.text.startsWith(ONLY_A_FIGHT) ? "" : action(l);
		return new Next(way, title + (title.isEmpty() || action.isEmpty() ? "" : ": ") + action, danger,
			danger && (l.fight() || l.step.foes.stream().anyMatch(f -> f.must)), danger ? foes(l.step.foes) : null, needs);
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
		// "Buy 2 Rope": where comes later, and the map shows it.
		return l.kind == Line.Kind.PICKUP ? l.text.substring(0, l.text.indexOf(' ') + 1) + (l.quantity > 1 ? l.quantity + " " : "") + l.item : brief(l.text);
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
		return o != null && danger == o.danger && action.equals(o.action) && Objects.equals(way, o.way) && Objects.equals(foes, o.foes) && Objects.equals(items(), o.items()) && have() == o.have();
	}
}
