package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * What the player will have to use after the present target, in order: for the thin light grey outlines in the game world, so that one
 * can see where the route goes on. And the door, ladder, boat or other ride that is next on the way to the present goal, which is to use now.
 * It is never a way: no line and no arrow leads to any of it, also not while something is still to buy first. Nothing while the present
 * step is a fight. No RuneLite in here.
 *
 * Our own steps: the lines after the present one. A quest that Quest Helper guides: Quest Helper's own steps for it, by the quest's
 * progress number. Of the quest that it shows right now, only what surely comes later counts, and what it may be marking itself at this
 * moment gets no mark of ours.
 */
final class Coming
{
	/** So many steps at most, whatever the setting says. */
	static final int MOST_STEPS = 10;
	/** Up the stairs already: this close to their far end, on that floor. */
	private static final int BEHIND = 2;
	/** Of the places to get on that our own list names, only those this near to the player are looked for. */
	private static final int NEAR = 120;

	/** What to outline, in the order in which the player comes to it. */
	static final class Plan
	{
		static final Plan NOTHING = new Plan(Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptySet(), Collections.emptySet());

		/**
		 * The door, ladder or ride that is next on the way to the present goal: in the present colour. One, as Shortest Path tells it. Where
		 * it has not told, every place near the player to get on for this journey, by the route's own words: a fairy ring is entered at any ring.
		 */
		final List<Mark> now;
		/** What comes after it: thin and light grey. */
		final List<Mark> coming;
		/** The walks between the places of the coming steps. Shortest Path is asked what there is to click on each (Walks). */
		final List<Ahead.Leg> legs;
		/** The people and objects that Quest Helper may be marking right now. Never a mark of ours on one of these. */
		final Set<Integer> theirPeople;
		final Set<Integer> theirObjects;

		Plan(List<Mark> now, List<Mark> coming, List<Ahead.Leg> legs, Set<Integer> theirPeople, Set<Integer> theirObjects)
		{
			this.now = Collections.unmodifiableList(now);
			this.coming = Collections.unmodifiableList(coming);
			this.legs = legs;
			this.theirPeople = theirPeople;
			this.theirObjects = theirObjects;
		}

		/** The numbers of every object that is asked for, so that only those are kept track of. */
		Set<Integer> objects()
		{
			Set<Integer> out = new HashSet<>();
			for (Mark m : now)
			{
				add(m, out);
			}
			for (Mark m : coming)
			{
				add(m, out);
			}
			return out;
		}

		private static void add(Mark m, Set<Integer> out)
		{
			if (m.kind == Mark.Kind.OBJECT || m.kind == Mark.Kind.PASSAGE)
			{
				for (int id : m.ids)
				{
					out.add(id);
				}
			}
		}

		boolean isEmpty()
		{
			return now.isEmpty() && coming.isEmpty();
		}
	}

	/** What the plugin knows at this moment. */
	static final class Ask
	{
		/** Quest Helper is there and guides the quests it has. */
		boolean guided;
		/** It guides the present line: the present target is its own to mark. */
		boolean helper;
		/** The short name of the step it shows (StepWatch.key), or null when it does not tell. */
		String theirs;
		/** How many of the steps after this one to look at; 0 for none. */
		int steps;
		/** Something to buy or pick up that comes first. It is the present goal, so not one of the coming ones. Else null. */
		Line get;
		/** Who or what to travel with, by the route's own words for a journey; null for none. */
		Rides rides;
		/** Shortest Path has not told the way to the present goal, or is not there: then the route's own words say who to travel with now. */
		boolean own;
	}

	/** One coming line of the route, or one part of a quest that Quest Helper guides, with what to outline for it. */
	private static final class Entry
	{
		/** Where it is, for the walk that leads to it. Null for the rest of the part that the player is in. */
		private final Line line;
		private final int step;
		private final List<Mark> marks = new ArrayList<>();
		/** For a journey: who or what to travel with, by the route's own words. Used where Shortest Path has not told the walk. */
		private final List<Mark> rides = new ArrayList<>();

		private Entry(Line line, int step)
		{
			this.line = line;
			this.step = step;
		}
	}

	private final Tracker t;
	private final List<Line> lines;
	private final Facts facts;
	private final Ask ask;
	private final List<Mark> now = new ArrayList<>();
	private final List<Mark> coming = new ArrayList<>();
	private final List<Entry> entries = new ArrayList<>();
	private final Set<Integer> theirPeople = new HashSet<>();
	private final Set<Integer> theirObjects = new HashSet<>();
	/** The quest that Quest Helper shows now, its progress number, the line of ours where it is, and its step when it tells. */
	private Guide.Quest quest;
	private int number;
	private int shownAt = -1;
	private int index = -1;
	/** The step that Quest Helper shows is a fight. */
	private boolean fight;
	private int steps;
	private Spot here;
	/** The quests that the plan has come to, up to the line that is looked at: only the first line of a quest can be its start. */
	private final Set<Guide.Quest> met = new HashSet<>();

	private Coming(Tracker t, Facts facts, Ask ask)
	{
		this.t = t;
		this.lines = t.route.lines;
		this.facts = facts;
		this.ask = ask;
	}

	/**
	 * way: what there is to click on the way to the present goal, in order (Trip). walks: what there is to click on a walk between two
	 * of the coming steps, or null where Shortest Path has not told (Walks); the walks to ask for are in the answer.
	 */
	static Plan of(Tracker t, Facts facts, Ask ask, List<Passage> way, Function<Ahead.Leg, List<Passage>> walks)
	{
		Line goal = t.goal();
		if (goal == null)
		{
			return Plan.NOTHING;
		}
		Coming c = new Coming(t, facts, ask);
		c.theirs(goal);
		// In a fight nothing at all is marked in the world, as for the present step (Scene): also not what comes after it.
		if (goal.fight() || c.fight)
		{
			return Plan.NOTHING;
		}
		Spot here = facts.here();
		c.here = here;
		for (Passage p : way)
		{
			// The two ends of stairs are one square on the map, so the way does not tell that the player is up already. The floor does.
			if (here != null && p.from.plane != p.to.plane && here.plane == p.to.plane && here.distance(p.to) <= BEHIND)
			{
				continue;
			}
			Mark m = Mark.passage(p);
			if (c.now.isEmpty())
			{
				c.now.add(m.present());
			}
			else if (ask.steps > 0)
			{
				c.coming.add(m.later(0, false));
			}
		}
		// No word from Shortest Path about this journey: the route's own words say who or what to travel with.
		if (ask.own && c.now.isEmpty())
		{
			for (Mark m : c.rides(goal))
			{
				c.now.add(m.present());
			}
		}
		List<Ahead.Leg> legs = Collections.emptyList();
		if (ask.steps > 0)
		{
			Line from = c.entries(goal);
			List<Line> places = new ArrayList<>();
			for (Entry e : c.entries)
			{
				if (e.line != null)
				{
					places.add(e.line);
				}
			}
			legs = Ahead.of(from, places, null, 0).legs;
			c.lay(from, legs, walks);
		}
		return new Plan(c.now, c.coming, legs, c.theirPeople, c.theirObjects);
	}

	/** What Quest Helper may be marking right now: the step it tells us, else every step that it can show at the quest's present number. */
	private void theirs(Line goal)
	{
		if (!ask.helper)
		{
			return;
		}
		// On a journey it shows the quest at the journey's end already, as Tracker.helpers.
		int at = t.position();
		int after = t.todo(at + 1);
		int shown = goal.kind == Line.Kind.TRAVEL && after < lines.size() && lines.get(after).stop == goal.stop ? after : at;
		Line l = lines.get(shown);
		if (l.kind != Line.Kind.STEP || l.quest == null || l.quest.things.isEmpty())
		{
			return;
		}
		shownAt = shown;
		quest = l.quest;
		number = Tracker.number(l, facts);
		for (int i = 0; ask.theirs != null && index < 0 && i < quest.things.size(); i++)
		{
			index = Arrays.asList(quest.things.get(i).k).contains(ask.theirs) ? i : -1;
		}
		fight = index >= 0 && quest.things.get(index).f;
		for (int i = 0; i < quest.things.size(); i++)
		{
			Guide.Thing x = quest.things.get(i);
			if (index >= 0 ? i == index : x.a <= number && number <= x.b)
			{
				Arrays.stream(x.n).forEach(theirPeople::add);
				Arrays.stream(x.o).forEach(theirObjects::add);
			}
		}
	}

	/** The coming lines and parts, in order, each with its marks. Returns the line where the player sets out from for the first of them. */
	private Line entries(Line goal)
	{
		int at = t.position();
		Line from = goal;
		if (goal.quest != null)
		{
			met.add(goal.quest);
		}
		int i = t.todo(at + 1);
		// With our own steps, the rest of this part of the quest is ours as well.
		int own = !ask.helper && goal.kind == Line.Kind.STEP ? t.route.endOfRun(at) : at;
		if (ask.helper && guides(goal))
		{
			int end = t.route.endOfRun(at);
			part(null, at, end);
			from = lines.get(end - 1);
			i = t.todo(end);
		}
		while (i < lines.size() && steps < ask.steps)
		{
			Line l = lines.get(i);
			// Not what lies in the bank in the amount needed: it is taken out, and nothing leads to its shop (Tracker.inBank).
			if (l == ask.get || t.inBank(i))
			{
				i = t.todo(i + 1);
				continue;
			}
			if (i >= own && guides(l))
			{
				int end = t.route.endOfRun(i);
				part(l, i, end);
				i = t.todo(end);
				continue;
			}
			Entry e = new Entry(l, ++steps);
			boolean warn = Next.dangerous(l);
			// Where a quest starts that is not begun: blue, so that it is found among the grey.
			String start = l.quest != null && met.add(l.quest) && QuestStart.starts(l, facts) ? QuestStart.word(l) : null;
			for (Mark m : start == null ? marks(t.route, l) : QuestStart.marks(t.route, l))
			{
				Mark later = m.later(e.step, warn);
				e.marks.add(start == null ? later : later.starting(start));
			}
			for (Mark m : rides(l))
			{
				e.rides.add(m.later(e.step, false));
			}
			entries.add(e);
			i = t.todo(i + 1);
		}
		return from;
	}

	/** In order: what there is to click on the walk to each place, then what the step there is about. The walks as Ahead makes them. */
	private void lay(Line from, List<Ahead.Leg> legs, Function<Ahead.Leg, List<Passage>> walks)
	{
		Spot last = from.spot;
		int leg = 0;
		for (Entry e : entries)
		{
			Spot to = e.line == null ? null : e.line.spot;
			if (to != null)
			{
				if (last != null && !Ahead.together(last, to) && leg < legs.size())
				{
					List<Passage> known = walks.apply(legs.get(leg++));
					if (known == null)
					{
						// Shortest Path has not told this walk: the route's own words for the journey.
						coming.addAll(e.rides);
					}
					else
					{
						for (Passage p : known)
						{
							coming.add(Mark.passage(p).later(e.step, false));
						}
					}
				}
				last = to;
			}
			coming.addAll(e.marks);
		}
	}

	/** Who or what to travel with on the journey of this line, by the route's own words, as far as it is near the player. */
	private List<Mark> rides(Line l)
	{
		if (ask.rides == null || l.kind != Line.Kind.TRAVEL)
		{
			return Collections.emptyList();
		}
		List<Mark> out = new ArrayList<>();
		for (Rides.Board b : ask.rides.boards(t.route.stop(l).travel, l.spot))
		{
			if (here == null || b.at.distance(here) <= NEAR)
			{
				out.add(Mark.board(b));
			}
		}
		return out;
	}

	/** Whether Quest Helper guides this line, so that the steps inside its part of the quest are Quest Helper's and not ours. */
	private boolean guides(Line l)
	{
		return ask.guided && l.kind == Line.Kind.STEP && l.quest != null && !l.helpers.isEmpty();
	}

	/**
	 * Quest Helper's own steps for the lines from..end, one part of a quest that it guides. Each of its steps counts as one step.
	 * The part that the player is in: with the step it tells us, every step after that one; else only the steps for a higher progress
	 * number than the present one, because those at the present number may be done already or be the one it marks now.
	 * A part that comes later: from the number at which it begins.
	 * place: the line where this part begins, for the walk to it; null for the part that the player is in.
	 */
	private void part(Line place, int from, int end)
	{
		Line first = lines.get(from);
		Guide.Quest q = first.quest;
		Entry e = new Entry(place, steps + 1);
		entries.add(e);
		// A quest that is not begun: where it starts is blue, before whatever Quest Helper's own first step names.
		if (met.add(q) && place != null && QuestStart.starts(first, facts))
		{
			for (Mark m : QuestStart.marks(t.route, first))
			{
				e.marks.add(m.later(steps + 1, false).starting(QuestStart.word(first)));
			}
		}
		if (q.things.isEmpty())
		{
			steps++;
			return;
		}
		int v = Tracker.number(first, facts);
		int begins = begins(q, first);
		int over = over(q, lines.get(end - 1));
		boolean present = q == quest && from <= shownAt && shownAt < end;
		boolean told = present && index >= 0;
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < q.things.size(); i++)
		{
			Guide.Thing x = q.things.get(i);
			boolean later = told ? i > index && x.b >= v : present || v > begins ? x.a > v : x.a >= begins;
			if (later && x.a < over)
			{
				order.add(i);
			}
		}
		if (!told)
		{
			// The side panel's order, but what belongs to a lower progress number comes first.
			order.sort(Comparator.comparingInt(i -> q.things.get(i).a));
		}
		for (int i : order)
		{
			if (steps >= ask.steps)
			{
				return;
			}
			steps++;
			Guide.Thing x = q.things.get(i);
			// Nothing is marked in a fight.
			if (!x.f)
			{
				add(e, x, Next.dangerous(lineOf(x, from, end)));
			}
		}
	}

	/** The quest's progress number at which the part that ends with this line is over. Quest Helper's steps from that number on belong to a later part. */
	private static int over(Guide.Quest q, Line last)
	{
		for (int n = last.step == null ? -1 : last.step.n; n > 0; n++)
		{
			Guide.Step s = q.step(n);
			if (s == null || s.finish)
			{
				break;
			}
			if (s.done > 0)
			{
				return s.done;
			}
		}
		return Integer.MAX_VALUE;
	}

	/** The quest's progress number at which the part that starts with this line begins: the number that ends the step before it, when that is known. */
	private static int begins(Guide.Quest q, Line first)
	{
		for (int n = first.step == null ? 0 : first.step.n - 1; n > 0; n--)
		{
			Guide.Step s = q.step(n);
			if (s == null)
			{
				break;
			}
			if (s.done > 0 && !s.later)
			{
				return s.done;
			}
		}
		return 0;
	}

	/** The line of ours that a step of Quest Helper belongs to, by the progress numbers: to know whether there are monsters around. */
	private Line lineOf(Guide.Thing x, int from, int end)
	{
		for (int i = from; i < end; i++)
		{
			Guide.Step s = lines.get(i).step;
			if (s != null && s.done > 0 && x.a < s.done)
			{
				return lines.get(i);
			}
		}
		return lines.get(end - 1);
	}

	private void add(Entry e, Guide.Thing x, boolean warn)
	{
		Spot at = x.at == null || x.at.length < 3 ? null : new Spot(x.at[0], x.at[1], x.at[2]);
		if (x.n.length > 0)
		{
			e.marks.add(Mark.person(x.n, null, at).later(steps, warn));
		}
		if (x.o.length > 0)
		{
			e.marks.add(Mark.object(x.o, at).later(steps, warn));
		}
		if (x.t.length > 0)
		{
			e.marks.add(Mark.item(x.t).later(steps, warn));
		}
		if (x.n.length + x.o.length + x.t.length == 0 && at != null)
		{
			e.marks.add(Mark.place(at).later(steps, warn));
		}
	}

	/**
	 * What one line of the route is about: the person, the object and the item on the ground of a step; who sells something to buy, or
	 * the item itself where it lies on the ground. Nothing for a fight, for travel and for training. A step with nothing but an exact
	 * place gives that tile.
	 */
	static List<Mark> marks(Route route, Line l)
	{
		List<Mark> out = new ArrayList<>();
		if (l.kind == Line.Kind.PICKUP)
		{
			RouteFile.Pickup p = pickup(route, l);
			if (l.seller != null)
			{
				// Only around the shop: a keeper's number can be used in two towns.
				if (l.seller.npcs.length > 0)
				{
					out.add(Mark.personAt(l.seller.npcs, l.spot, Mark.AROUND_PERSON));
				}
				if (l.seller.objects.length > 0 && l.spot != null)
				{
					out.add(Mark.object(l.seller.objects, l.spot));
				}
			}
			else if (p != null && "spawn".equals(p.how) && l.ids.length > 0)
			{
				out.add(Mark.item(l.ids));
			}
			return out;
		}
		Guide.Step s = l.step;
		if (l.kind != Line.Kind.STEP || s == null || s.fight)
		{
			return out;
		}
		if (s.npcs.length > 0 || (s.npc != null && l.spot != null))
		{
			out.add(Mark.person(s.npcs, s.npc, l.spot));
		}
		if (s.objects.length > 0 && l.spot != null)
		{
			out.add(Mark.object(s.objects, l.spot));
		}
		if (s.take.length > 0)
		{
			out.add(Mark.item(s.take));
		}
		if (out.isEmpty() && l.spot != null && l.spot.exact)
		{
			out.add(Mark.place(l.spot));
		}
		return out;
	}

	/** The route's own words for something to get: a route has one line for each, in the same order. */
	static RouteFile.Pickup pickup(Route route, Line l)
	{
		int n = 0;
		for (int i = route.firstLine(l.stop); i < route.endLine(l.stop) && route.lines.get(i) != l; i++)
		{
			n += route.lines.get(i).kind == Line.Kind.PICKUP ? 1 : 0;
		}
		List<RouteFile.Pickup> all = route.stop(l).pickups;
		return n < all.size() ? all.get(n) : null;
	}
}
