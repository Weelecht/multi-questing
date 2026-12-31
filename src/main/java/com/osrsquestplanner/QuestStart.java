package com.osrsquestplanner;

import java.util.List;

/**
 * Where a quest of the plan starts. While the game lists a quest, a miniquest or a part of Recipe for Disaster as not begun, the person,
 * object or place of its first steps is where to start it: that is marked in blue, from the journey to it on. No RuneLite in here.
 */
final class QuestStart
{
	/** A quest can begin with a step or two that only lead to the one who gives it: so many of its first steps count. */
	static final int FIRST_STEPS = 3;

	private QuestStart()
	{
	}

	/**
	 * The line of the plan that starts a quest, or null: the present line, or the first step at the stop that the player is on the way
	 * to, or still getting something for. Only while the game lists that quest as not begun.
	 */
	static Line of(Tracker t, Facts facts)
	{
		Line now = t.current();
		if (now == null)
		{
			return null;
		}
		List<Line> lines = t.route.lines;
		for (int i = t.position(); i < lines.size(); i = t.todo(i + 1))
		{
			Line l = lines.get(i);
			if (l.stop != now.stop)
			{
				return null;
			}
			if (l.kind == Line.Kind.STEP)
			{
				return starts(l, facts) ? l : null;
			}
		}
		return null;
	}

	/** Whether this step is one of the first of a quest that the game lists as not begun. Never a fight. */
	static boolean starts(Line l, Facts facts)
	{
		Guide.Quest q = l.quest;
		if (l.kind != Line.Kind.STEP || q == null || q.id == null || l.step == null || l.fight())
		{
			return false;
		}
		List<Guide.Step> all = q.all();
		for (int i = 0; i < all.size() && i < FIRST_STEPS; i++)
		{
			if (all.get(i).n == l.step.n)
			{
				return facts.untouched(q.id);
			}
		}
		return false;
	}

	/**
	 * What to outline where the quest of this step starts: the person, object or exact tile of our own step. Where our step has only an
	 * approximate place, the person or object that Quest Helper shows first for the quest.
	 */
	static List<Mark> marks(Route route, Line l)
	{
		return Coming.marks(route, shown(l));
	}

	/** The step to look for in the game: this one, or the same with what Quest Helper shows first when ours names nobody and no exact tile. */
	static Line shown(Line l)
	{
		if (!Coming.marks(null, l).isEmpty())
		{
			return l;
		}
		Line theirs = fromHelper(l);
		return theirs == null ? l : theirs;
	}

	/** The person or object of the first step that Quest Helper has for this quest, as a step of ours; null when it names none. */
	static Line fromHelper(Line l)
	{
		Guide.Quest q = l.quest;
		if (q == null || q.things == null || q.things.isEmpty())
		{
			return null;
		}
		int lowest = Integer.MAX_VALUE;
		for (Guide.Thing x : q.things)
		{
			lowest = Math.min(lowest, x.a);
		}
		for (Guide.Thing x : q.things)
		{
			if (x.a == lowest && !x.f && x.n.length + x.o.length > 0)
			{
				Guide.Step s = new Guide.Step();
				s.n = l.step == null ? 0 : l.step.n;
				s.npcs = x.n;
				s.objects = x.o;
				s.take = new int[0];
				Spot at = x.at == null || x.at.length < 3 ? l.spot : new Spot(x.at[0], x.at[1], x.at[2]);
				Line out = new Line(Line.Kind.STEP, l.stop, l.visit, l.title, l.text, at, l.key);
				out.quest = q;
				out.step = s;
				out.helpers = l.helpers;
				return out;
			}
		}
		return null;
	}

	/** "Start: Rune Mysteries". Of a part of Recipe for Disaster only the part's own name. */
	static String word(Line l)
	{
		String name = l.quest == null ? l.title : l.quest.name;
		int part = name.lastIndexOf('/');
		return "Start: " + (part >= 0 && part < name.length() - 1 ? name.substring(part + 1) : name);
	}
}
