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
			if (stop.travel != null || stop.boat)
			{
				String how = stop.travel != null ? stop.travel : "by boat";
				Spot at = stop.spot();
				lines.add(new Line(Line.Kind.TRAVEL, s, -1, "Travel", "Go to " + stop.place + ": " + how + ".", at, "go|" + stop.place + "|" + place(at)));
			}
			for (RouteFile.Pickup p : stop.pickups)
			{
				Spot at = RouteFile.spot(p.at, !p.about);
				Line l = new Line(Line.Kind.PICKUP, s, -1, "Get items", pickupText(p), at, "get|" + p.item + "|" + p.quantity + "|" + place(at));
				l.item = p.item;
				l.quantity = p.quantity;
				l.ids = guide.itemIds(p.item);
				l.stock = p.stock;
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
		return new Route(file, lines, first, new ArrayList<>(quests), notice);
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
	 * next stop. A teleport, a pickup or training ends it.
	 */
	int endOfRun(int line)
	{
		Line from = lines.get(line);
		int i = line + 1;
		while (from.kind == Line.Kind.STEP && i < lines.size() && lines.get(i).kind == Line.Kind.STEP && lines.get(i).title.equals(from.title))
		{
			i++;
		}
		return i;
	}

	/** The first line of the part of a quest that this line is in; see endOfRun. */
	int startOfRun(int line)
	{
		Line from = lines.get(line);
		int i = line;
		while (from.kind == Line.Kind.STEP && i > 0 && lines.get(i - 1).kind == Line.Kind.STEP && lines.get(i - 1).title.equals(from.title))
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
