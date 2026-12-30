package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** A route file joined with the quest steps inside the plugin. */
class Route
{
	final RouteFile file;
	final List<Line> lines;
	/** The first line of each stop; one more entry marks the end. */
	private final int[] first;
	/** Quests in the order in which they start. */
	final List<String> quests;
	/** Something the player should know about this route, or null. */
	final String notice;

	private Route(RouteFile file, List<Line> lines, int[] first, List<String> quests, String notice)
	{
		this.file = file;
		this.lines = Collections.unmodifiableList(lines);
		this.first = first;
		this.quests = Collections.unmodifiableList(quests);
		this.notice = notice;
	}

	static Route of(RouteFile file, Guide guide)
	{
		List<Line> lines = new ArrayList<>();
		int[] first = new int[file.stops.size() + 1];
		Set<String> quests = new LinkedHashSet<>();
		int unknown = 0;
		for (int s = 0; s < file.stops.size(); s++)
		{
			first[s] = lines.size();
			RouteFile.Stop stop = file.stops.get(s);
			stop.pay.forEach(p -> p.ids = p.item == null || p.item.isEmpty() ? new int[0] : guide.itemIds(p.item));
			if (stop.travel != null || stop.boat)
			{
				String how = stop.travel != null ? stop.travel : "by boat";
				Spot at = stop.spot();
				lines.add(new Line(Line.Kind.TRAVEL, s, -1, "Travel", "Go to " + stop.place + ": " + how + ".", at, "go|" + stop.place + "|" + place(at)));
			}
			for (RouteFile.Pickup p : stop.pickups)
			{
				Spot at = RouteFile.spot(p.at, !p.about);
				// It comes before the step it is for, and the box says so.
				Line l = new Line(Line.Kind.PICKUP, s, -1, "shop".equals(p.how) ? "Buy first" : "Get first", pickupText(p), at, "get|" + p.item + "|" + p.quantity + "|" + place(at));
				l.item = p.item;
				l.quantity = p.quantity;
				l.ids = guide.itemIds(p.item);
				l.stock = p.stock;
				l.seller = "shop".equals(p.how) ? guide.shop(p.from) : null;
				l.parts = p.parts.stream().map(x -> new Line.Part(guide.itemIds(x.item), x.stock)).collect(Collectors.toList());
				lines.add(l);
			}
			for (int v = 0; v < stop.visits.size(); v++)
			{
				RouteFile.Visit visit = stop.visits.get(v);
				quests.add(visit.quest);
				for (RouteFile.Goal g : visit.train)
				{
					Line l = new Line(Line.Kind.TRAIN, s, v, "Train", "Train " + g.skill + " to level " + g.level + " for " + visit.quest + ".", null, "train|" + g.skill + "|" + g.level + "|" + visit.quest);
					l.skill = g.skill;
					l.level = g.level;
					lines.add(l);
				}
				Guide.Quest quest = visit.kind == null ? guide.quest(visit.quest) : null;
				for (int n : visit.numbers)
				{
					Guide.Step step = quest == null ? null : quest.step(n);
					if (step == null)
					{
						unknown++;
					}
					Line l = new Line(Line.Kind.STEP, s, v, visit.quest, step == null ? "Step " + n + ". This plugin does not have the text of it: look it up on the quest's page." : step.text, step == null ? null : step.spot(), "step|" + visit.quest + "|" + n);
					l.quest = quest;
					l.step = step;
					l.helpers = guide.helpers(visit.quest, visit.kind);
					lines.add(l);
				}
				for (RouteFile.Extra e : visit.extra)
				{
					Line l = new Line(Line.Kind.STEP, s, v, visit.quest, e.text, RouteFile.spot(e.at, false), "text|" + visit.quest + "|" + e.text);
					l.helpers = guide.helpers(visit.quest, visit.kind);
					l.diary = "diary".equals(visit.kind);
					lines.add(l);
				}
			}
		}
		first[file.stops.size()] = lines.size();
		if (lines.isEmpty())
		{
			throw new IllegalArgumentException("This route has nothing to do in it.");
		}
		// The same line twice, such as a second trip to one place, still needs a name of its own.
		Map<String, Integer> seen = new HashMap<>();
		for (Line l : lines)
		{
			int times = seen.merge(l.key, 1, Integer::sum);
			if (times > 1)
			{
				l.key += "|" + times;
			}
		}
		String notice = unknown > 0 ? "The plugin does not know " + unknown + " of the steps. Build it again to get the newest quest steps."
			: file.guide != null && !file.guide.isEmpty() && !file.guide.equals(guide.stamp) ? "This route was made with other quest data than the plugin has. A step may show the wrong text. Make the route and the plugin again."
			: null;
		Route route = new Route(file, lines, first, new ArrayList<>(quests), notice);
		route.findHandedOut();
		return route;
	}

	/**
	 * Marks what the route gets at a stop although a quest at that same stop hands it out itself, and Quest Helper has that quest. Quest Helper
	 * sends the player for it at the right moment, which is shorter than fetching it first. Only when the route gets no more than the quest
	 * hands out, and no other quest needs it brought before the route gets one again: that quest counts on this one. What is got only to
	 * make such a thing is marked as well.
	 */
	void findHandedOut()
	{
		for (int s = 0; s < file.stops.size(); s++)
		{
			List<Line> handed = new ArrayList<>();
			for (int i = first[s]; i < first[s + 1]; i++)
			{
				Line l = lines.get(i);
				Line by = l.kind == Line.Kind.PICKUP ? handedOut(l, s) : null;
				l.inQuest = by != null && !neededLater(l, i, by.title);
				if (l.inQuest)
				{
					handed.add(l);
				}
			}
			for (int i = first[s]; i < first[s + 1]; i++)
			{
				Line l = lines.get(i);
				l.inQuest |= l.kind == Line.Kind.PICKUP && !l.parts.isEmpty() && l.parts.stream().allMatch(p -> handed.stream().anyMatch(h -> overlap(p.ids, h.ids)));
			}
		}
	}

	/** Whether a step of another quest than this one needs the item brought, from this line on and before the route gets it again. */
	private boolean neededLater(Line pickup, int from, String quest)
	{
		for (int i = from + 1; i < lines.size(); i++)
		{
			Line l = lines.get(i);
			if (l.kind == Line.Kind.PICKUP && l.stop != pickup.stop && same(pickup, l.item, l.ids))
			{
				return false;
			}
			if (l.step == null || l.title.equals(quest))
			{
				continue;
			}
			for (Guide.Item item : l.step.items)
			{
				if (!item.here && !item.maybe && same(pickup, item.name, item.ids))
				{
					return true;
				}
			}
		}
		return false;
	}

	private static boolean same(Line pickup, String name, int[] ids)
	{
		return pickup.item.equalsIgnoreCase(name) || overlap(ids, pickup.ids);
	}

	/** The step at this stop that hands out what the pickup gets, or null. */
	private Line handedOut(Line pickup, int stop)
	{
		for (int i = first[stop]; i < first[stop + 1]; i++)
		{
			Line l = lines.get(i);
			if (l.step == null || l.helpers.isEmpty())
			{
				continue;
			}
			for (Guide.Item item : l.step.items)
			{
				if (item.here && pickup.quantity <= item.quantity && same(pickup, item.name, item.ids))
				{
					return l;
				}
			}
		}
		return null;
	}

	private static boolean overlap(int[] a, int[] b)
	{
		for (int x : a)
		{
			for (int y : b)
			{
				if (x == y)
				{
					return true;
				}
			}
		}
		return false;
	}

	private static String place(Spot at)
	{
		return at == null ? "" : at.x + "," + at.y;
	}

	private static String pickupText(RouteFile.Pickup p)
	{
		String what = (p.quantity > 1 ? p.quantity + " " : "") + p.item;
		String text;
		switch (p.how)
		{
			case "spawn":
				text = "Take " + what + " from the ground" + (p.from.isEmpty() ? "" : " at " + p.from);
				break;
			case "shop":
				text = "Buy " + what + (p.from.isEmpty() ? "" : " at " + p.from);
				break;
			case "make":
				text = "Make " + what + (p.from.isEmpty() ? "" : " at: " + p.from);
				break;
			case "drop":
				text = "Get " + what + (p.from.isEmpty() ? "" : ", dropped by " + p.from);
				break;
			default:
				text = "Get " + what + (p.from.isEmpty() ? "" : " from " + p.from);
		}
		return text + (p.needs.isEmpty() ? "" : ". Needs " + String.join(", ", p.needs)) + ".";
	}

	/** As the box calls a line: the stop, a point, and the number of the line there. */
	String number(Line l)
	{
		return file.stops.get(l.stop).n + "." + (lines.indexOf(l) - firstLine(l.stop) + 1);
	}

	int firstLine(int stop)
	{
		return first[stop];
	}

	/** One past the stop's last line. */
	int endLine(int stop)
	{
		return first[stop + 1];
	}

	/**
	 * One past the last line that can be done without leaving the quest: as long as the next lines belong to the same quest, also at the
	 * next stop. A teleport, a pickup or training ends it. A line with our own text only, such as a task of a diary, is a part by itself:
	 * nothing says that the next task is done in the same go.
	 */
	int endOfRun(int line)
	{
		Line from = lines.get(line);
		int i = line + 1;
		while (joins(from) && i < lines.size() && joins(lines.get(i)) && lines.get(i).title.equals(from.title))
		{
			i++;
		}
		return i;
	}

	private static boolean joins(Line l)
	{
		return l.kind == Line.Kind.STEP && l.step != null;
	}

	/** The first line of the part of a quest that this line is in; see endOfRun. */
	int startOfRun(int line)
	{
		Line from = lines.get(line);
		int i = line;
		while (joins(from) && i > 0 && joins(lines.get(i - 1)) && lines.get(i - 1).title.equals(from.title))
		{
			i--;
		}
		return i;
	}

	int stops()
	{
		return file.stops.size();
	}

	RouteFile.Stop stop(Line l)
	{
		return file.stops.get(l.stop);
	}
}
