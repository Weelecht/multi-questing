package com.osrsquestplanner;

import com.google.common.primitives.Ints;
import java.util.*;
import java.util.function.*;
import java.util.regex.Pattern;
import java.util.stream.*;
import lombok.*;
import lombok.experimental.Accessors;

/** A route file joined with the quest steps inside the plugin. */
@RequiredArgsConstructor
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
	private final Guide guide;
	/** Whether the planner's bank visits are lines of this route. Not in a route from before they were sent along. */
	@Getter
	@Accessors(fluent = true)
	private final boolean bankSteps;

	/** Whether the quest of this line has handed these out itself and still asks for them here: a key item, which stays with the player. */
	boolean key(int line, int[] ids)
	{
		return line >= 0 && line < lines.size() && lines.get(line).isStep() && guide.key(lines.get(line).title, ids);
	}

	/**
	 * Takes a quest's own key items out of what the plan puts away, as long as that quest asks for them again. The planner leaves them out
	 * itself since 31 December 2026, except when there is no room; a route from before that says to bank them. When places run short the
	 * list of the inventory still offers them, last of all.
	 */
	private static void keepKeys(RouteFile file, Guide guide)
	{
		Map<Integer, RouteFile.Stop> byNumber = new HashMap<>();
		file.stops.forEach(s -> byNumber.put(s.n, s));
		for (RouteFile.Stop stop : file.stops)
		{
			for (BankVisit b : stop.banks)
			{
				b.put.removeIf(p ->
				{
					RouteFile.Stop next = p.stop > 0 ? byNumber.get(p.stop) : null;
					return next != null && next.visits.stream().anyMatch(v -> v.kind == null && guide.key(v.quest, guide.itemIds(p.item)));
				});
			}
		}
	}

	static Route of(RouteFile file, Guide guide)
	{
		keepKeys(file, guide);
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
				boolean make = "make".equals(p.how);
				// A route that does not say what a thing is made from: the way to make it that fits the place it names.
				List<Guide.Make> ways = make && p.uses.isEmpty() && p.tools.isEmpty() ? guide.ways(p.item, p.from) : List.of();
				Guide.Make recipe = ways.isEmpty() ? null : ways.get(0);
				String from = make && p.from.isEmpty() && recipe != null && recipe.at != null && ways.size() == 1 ? recipe.at : p.from;
				boolean gather = "gather".equals(p.how);
				boolean taken = gather || "drop".equals(p.how);
				Guide.Shop station = "shop".equals(p.how) ? guide.shop(from) : make || gather ? guide.station(from) : null;
				if (station == null && taken)
				{
					// A crate to search, a bush to pick from, a patch to rake: a thing that stands there, not a monster.
					station = guide.thing(from);
				}
				// The step keeps its name whatever the plugin learns about furnaces later.
				String key = "get|" + p.item + "|" + p.quantity + "|" + place(at);
				if (at == null && station != null && (make || gather))
				{
					// The route names no place: the furnace beside the stop, when the plugin knows of one.
					at = station.beside(stop.spot());
				}
				List<Line.Use> uses = new ArrayList<>();
				if (make)
				{
					// The route counts the materials for the whole pickup; a recipe for one.
					(recipe == null ? p.uses : recipe.uses).forEach(u -> uses.add(new Line.Use(u.item, guide.itemIds(u.item), recipe == null ? u.quantity : (int) Math.min((long) u.quantity * p.quantity, Integer.MAX_VALUE), false)));
					(recipe == null ? p.tools : recipe.tools).forEach(t -> uses.add(new Line.Use(t, guide.toolIds(t), 1, true)));
				}
				else
				{
					// What it takes to get it: an axe, a net, a rake, worn when it must be; and what is used up, such as the bait.
					// A patch is raked with a rake, whether the route says so or not.
					p.tools.forEach(t -> uses.add(new Line.Use(t, guide.toolIds(t), 1, true, p.worn)));
					p.uses.forEach(u -> uses.add(new Line.Use(u.item, guide.toolIds(u.item), u.quantity, false)));
					boolean raked = (station != null && "Rake".equalsIgnoreCase(station.option)) || ("Weeds".equalsIgnoreCase(p.item) && taken);
					if (raked && uses.stream().noneMatch(u -> "Rake".equalsIgnoreCase(u.name)))
					{
						uses.add(0, new Line.Use("Rake", guide.itemIds("Rake"), 1, true));
					}
					if (raked)
					{
						// Any patch with weeds in it will do, and one where something grows will not: the game says which, by its menu.
						Guide.Shop patch = new Guide.Shop();
						patch.objects = station == null ? patch.objects : station.objects;
						patch.spots = station == null ? patch.spots : station.spots;
						patch.option = "Rake";
						patch.works = "Rake";
						station = patch;
					}
				}
				// A shop whose name ends with a full stop gets no second one.
				String plain = pickupText(p, from, station);
				plain = plain.endsWith(".") ? plain : plain + ".";
				Making making = make ? Making.of(p.item, Math.max(1, p.quantity), uses, from, station, ways.size() > 1) : null;
				String worked = taken ? worked(p, from, station, uses) : null;
				boolean home = make && HOME.matcher(from).find();
				String words = (making != null ? making.text : worked != null ? worked : plain) + (home ? " It is in your own house." : "") + (p.needs.isEmpty() ? "" : " Needs " + String.join(", ", p.needs) + ".");
				Line l = new Line(Line.Kind.PICKUP, s, -1, "shop".equals(p.how) ? "Buy first" : make ? "Make first" : "unplanned".equals(p.how) ? "Not planned" : "Get first", words, at, key);
				l.making = making;
				l.says = worked != null || (making != null && making.full);
				if (making == null && p.quantity > 1)
				{
					// Where the amount and the name stand in the words, so that a part of the amount can be said: Line.say.
					String what = p.quantity + " " + p.item;
					int cut = words.indexOf(what);
					if (cut >= 0)
					{
						l.lead = words.substring(0, cut);
						l.tail = words.substring(cut + what.length());
					}
				}
				l.pickup = p;
				l.item = p.item;
				l.quantity = p.quantity;
				l.ids = guide.itemIds(p.item);
				l.stock = p.stock;
				l.quests = p.quests;
				l.seller = station;
				l.make = make;
				l.home = home;
				l.gather = gather;
				l.from = from;
				l.guess = ways.size() > 1;
				l.hint = p.hint;
				l.uses = uses;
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
					l.home = step != null && step.home;
					l.helpers = guide.helpers(visit.quest, visit.kind);
					diaryMark(l, guide, visit, null);
					lines.add(l);
				}
				for (RouteFile.Extra e : visit.extra)
				{
					Line l = new Line(Line.Kind.STEP, s, v, visit.quest, e.text, RouteFile.spot(e.at, false), "text|" + visit.quest + "|" + e.text);
					l.helpers = guide.helpers(visit.quest, visit.kind);
					diaryMark(l, guide, visit, e);
					l.diary = "diary".equals(visit.kind);
					lines.add(l);
				}
			}
			atHome(lines, first[s]);
			// The planner's bank visits, each at its place among the lines of this stop.
			BankStep.add(lines, first[s], s, stop, guide);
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
		Route route = new Route(file, Collections.unmodifiableList(lines), first, new ArrayList<>(quests), notice, guide, lines.stream().anyMatch(Line::isBank));
		route.findHandedOut();
		// For what the route gets as a drop: who drops it, see Hunt.
		lines.stream().filter(l -> l.isPickup() && "drop".equals(l.pickup.how)).forEach(l -> l.prey = guide.prey(l.pickup.item, l.pickup.from));
		route.findAlike();
		route.findTrips();
		return route;
	}

	/** In the words of a trip that the planner put in to get things, before the quests it is for. For a route text that does not list the things. */
	static final String TRIP = "the route does not pass a place that has";

	/**
	 * For a trip that the planner put in to get things: which lines those things are. The route text names them; an older one does not,
	 * and then everything that is got at the stop of the trip belongs to it. Tracker passes over a trip when the player has it all.
	 */
	private void findTrips()
	{
		for (Line l : lines)
		{
			RouteFile.Stop stop = stop(l);
			RouteFile.Visit visit = l.isStep() && l.visit >= 0 && l.visit < stop.visits.size() ? stop.visits.get(l.visit) : null;
			if (visit == null || !"prep".equals(visit.kind) || (visit.trip == null && !l.text.contains(TRIP)))
			{
				continue;
			}
			l.trip = IntStream.range(first[l.stop], first[l.stop + 1])
				.filter(k -> line(k).isPickup() && (visit.trip == null || visit.trip.stream().anyMatch(n -> n.equalsIgnoreCase(line(k).item)))).toArray();
		}
	}

	/**
	 * For each thing to get: what the steps of its quests take in its place. A step that asks for any pickaxe is served by the rune one
	 * in the bank as well as by the bronze one that the route would buy; and where the route names only a kind of thing ("Nails"), the
	 * step with that name says which items it means. When several steps ask, only what all of them take counts. A route that does not
	 * say which quests a thing is for: only a step item of the very same name counts, in the quests of this route.
	 */
	private void findAlike()
	{
		Map<String, int[]> found = new HashMap<>();
		for (Line l : lines)
		{
			if (l.isPickup() && l.item != null)
			{
				l.alike = found.computeIfAbsent(l.item.toLowerCase(Locale.ENGLISH) + "|" + String.join("|", l.quests), k -> alike(l));
			}
		}
		// A tool that another line gathers or makes with: every item that does its job serves. With a rune pickaxe in the bank, the
		// bronze one that the route would buy for the essence is not bought. Not where a step of its quests says what it takes.
		for (Line l : lines)
		{
			if (l.isPickup() && l.alike.length == 0 && l.ids.length > 0)
			{
				lines.stream().filter(x -> x != l).flatMap(x -> x.uses.stream()).filter(u -> u.tool && u.ids.length > 1 && Needs.overlap(u.ids, l.ids)).forEach(u -> l.alike = u.ids);
			}
		}
	}

	private int[] alike(Line l)
	{
		boolean named = !l.quests.isEmpty();
		Set<Integer> all = null;
		for (String name : named ? l.quests : quests)
		{
			Guide.Quest q = guide.quest(name);
			for (Guide.Step s : q == null ? List.<Guide.Step>of() : q.all())
			{
				for (Guide.Item x : s.items)
				{
					if (x.maybe || x.ids.length == 0 || !(x.name.equalsIgnoreCase(l.item) || (named && Needs.overlap(x.ids, l.ids))))
					{
						continue;
					}
					all = all == null ? new LinkedHashSet<>(Ints.asList(x.ids)) : all;
					all.retainAll(Ints.asList(x.ids));
				}
			}
		}
		Set<Integer> out = new LinkedHashSet<>(Ints.asList(l.ids));
		// Empty when no step says more than the item itself.
		return all == null || !out.addAll(all) ? new int[0] : Ints.toArray(out);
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
				Line by = l.isPickup() ? handedOut(l, s) : null;
				l.inQuest = by != null && !neededLater(l, i, by.title);
				if (l.inQuest)
				{
					handed.add(l);
				}
			}
			for (int i = first[s]; i < first[s + 1]; i++)
			{
				Line l = lines.get(i);
				l.inQuest |= l.isPickup() && !l.parts.isEmpty() && l.parts.stream().allMatch(p -> handed.stream().anyMatch(h -> Needs.overlap(p.ids, h.ids)));
			}
		}
	}

	/** Whether a step of another quest than this one needs the item brought, from this line on and before the route gets it again. */
	private boolean neededLater(Line pickup, int from, String quest)
	{
		for (int i = from + 1; i < lines.size(); i++)
		{
			Line l = lines.get(i);
			if (l.isPickup() && l.stop != pickup.stop && pickup.isFor(l.item, l.ids))
			{
				return false;
			}
			if (l.step != null && !l.title.equals(quest) && l.step.items.stream().anyMatch(x -> !x.here && !x.maybe && pickup.isFor(x.name, x.ids)))
			{
				return true;
			}
		}
		return false;
	}

	/** Furniture that players build in their own house, as the planner knows it (HOUSE in scripts/lib/supply.mjs). */
	private static final Pattern HOME = Pattern.compile("^crafting table \\d|workbench$|easel$|^pluming stand$|^bench with | lectern$", Pattern.CASE_INSENSITIVE);

	/**
	 * What is made in the player's own house comes right before the step that is done there, or else the first one that uses it, and not on
	 * arrival at the stop: that is a journey of its own, and a quest may allow it only by then. The wooden cats of The Great Brain Robbery
	 * cannot be made before Rufus has asked for them. from: the first line of the stop, the last one so far.
	 */
	private static void atHome(List<Line> lines, int from)
	{
		for (Line l : new ArrayList<>(lines.subList(from, lines.size())))
		{
			if (!l.isPickup() || !l.home)
			{
				continue;
			}
			Line before = null;
			for (Line x : lines.subList(from, lines.size()))
			{
				if (x.step == null || (!l.quests.isEmpty() && !l.quests.contains(x.title)))
				{
					continue;
				}
				if (x.home)
				{
					before = x;
					break;
				}
				before = before == null && x.step.items.stream().anyMatch(i -> l.isFor(i.name, i.ids)) ? x : before;
			}
			if (before != null)
			{
				lines.remove(l);
				lines.add(lines.indexOf(before), l);
			}
		}
	}

	/** Where to go for a line: its own place, else its stop. Null for what is done in the player's own house. */
	Spot spot(Line l)
	{
		return l.home ? null : l.spot != null ? l.spot : stop(l).spot();
	}

	/** The step at this stop that hands out what the pickup gets, or null. */
	private Line handedOut(Line pickup, int stop)
	{
		for (int i = first[stop]; i < first[stop + 1]; i++)
		{
			Line l = lines.get(i);
			if (l.step != null && !l.helpers.isEmpty() && ((pickup.home && l.home && pickup.quests.contains(l.title))
				|| l.step.items.stream().anyMatch(x -> x.here && pickup.quantity <= x.quantity && pickup.isFor(x.name, x.ids))))
			{
				return l;
			}
		}
		return null;
	}

	/**
	 * For a line of an achievement diary: what the game marks when it is done, see Line.task. From the route when it says so; for a route
	 * copied before that, from the name of the visit and the words of the task, when those leave no doubt.
	 */
	private static void diaryMark(Line l, Guide guide, RouteFile.Visit visit, RouteFile.Extra extra)
	{
		if (!"diary".equals(visit.kind))
		{
			return;
		}
		String task = extra != null && extra.task != null ? extra.task : visit.task;
		String reward = extra != null && extra.reward != null ? extra.reward : visit.reward;
		String found = task != null && !task.isEmpty() ? task : reward != null && !reward.isEmpty() ? reward : guide.diaryMark(visit.quest, extra != null ? extra.text : l.text);
		l.task = found;
		l.tier = guide.tierOf(found);
	}

	private static String place(Spot at)
	{
		return at == null ? "" : at.x + "," + at.y;
	}

	/** "the spinning wheel", "the Fire Altar": a place to make something at, as it reads in a sentence. */
	static String the(String place)
	{
		String low = place.toLowerCase(Locale.ENGLISH);
		return "the " + (place.substring(1).equals(low.substring(1)) ? low : place);
	}

	private static String pickupText(RouteFile.Pickup p, String from, Guide.Shop station)
	{
		String what = (p.quantity > 1 ? p.quantity + " " : "") + p.item;
		switch (p.how)
		{
			case "spawn":
				return "Take " + what + " from the ground" + (p.from.isEmpty() ? "" : " at " + p.from);
			case "shop":
				return "Buy " + what + (p.from.isEmpty() ? "" : " at " + p.from);
			case "make":
				// With a person, at a thing; and as the route has it when the plugin knows neither.
				return "Make " + what + (from.isEmpty() ? "" : station == null ? " at: " + from : station.objects.length == 0 ? " with " + from : " at " + the(from));
			case "drop":
				return "Get " + what + (p.from.isEmpty() ? "" : ", dropped by " + p.from);
			case "unplanned":
				// The planner found no way to it. It says so, and the hint has what is known about getting it.
				return "Get " + what + " yourself: the route has no way planned for it";
			default:
				return "Get " + what + (p.from.isEmpty() ? "" : " from " + p.from);
		}
	}

	/** Menu options that get something out of a thing that stands there, as they read in a sentence. */
	private static final List<String> WORKS = List.of("Search", "Open", "Loot", "Dig", "Chop down", "Chop", "Cut", "Cut down", "Mine", "Shake", "Harvest", "Check", "Milk", "Pick", "Pick-from", "Take", "Take-from", "Collect", "Fill", "Grab");

	/**
	 * For something that comes out of a thing that stands there, such as a crate, a bush or a farming patch: what to do with it, in the
	 * words of its menu option. "Search the Crate for 6 Goblin mail.", "Rake the patch for Weeds." Null when the plugin does not know the
	 * thing or its option. With the tool that the route names, a fishing spot and a sheep have words of their own: "Fish 3 Raw salmon with
	 * the Fly fishing rod and the Feather.", "Shear the Sheep for 2 Wool with the Shears." Without one, as in an older route, they keep the
	 * route's words.
	 */
	private static String worked(RouteFile.Pickup p, String from, Guide.Shop station, List<Line.Use> uses)
	{
		String what = (p.quantity > 1 ? p.quantity + " " : "") + p.item;
		String thing = Making.plain(from);
		Function<Predicate<Line.Use>, String> named = which -> uses.stream().filter(which).map(u -> u.name).collect(Collectors.joining(" and the "));
		String need = named.apply(u -> !u.worn);
		String wear = named.apply(u -> u.worn);
		String with = (need.isEmpty() ? "" : " You need the " + need + ".") + (wear.isEmpty() ? "" : " Wear the " + wear + ".");
		if (uses.stream().anyMatch(u -> "Rake".equalsIgnoreCase(u.name)))
		{
			// A farming patch, whatever the wiki calls the page it is on.
			return "Rake the patch for " + what + "." + with;
		}
		boolean tool = uses.stream().anyMatch(u -> u.tool);
		if (tool && from.toLowerCase(Locale.ENGLISH).contains("fishing spot"))
		{
			// The rod or the net first, then the bait.
			return "Fish " + what + " with the " + named.apply(u -> u.tool) + (uses.stream().anyMatch(u -> !u.tool) ? " and the " + named.apply(u -> !u.tool) : "") + ".";
		}
		if (uses.stream().anyMatch(u -> u.tool && "Shears".equalsIgnoreCase(u.name)))
		{
			return "Shear the " + thing + " for " + what + " with the Shears.";
		}
		if (station == null || station.objects.length == 0 || station.option == null || !WORKS.contains(station.option))
		{
			return null;
		}
		String verb = station.option.replaceAll("-from$", "");
		boolean out = station.option.startsWith("Pick") || station.option.startsWith("Take") || station.option.equals("Collect");
		// "Mine 20 Pure essence." at the Rune essence mine, not "Mine the mine".
		boolean bare = thing.equalsIgnoreCase(p.item) || (verb.equals("Mine") && thing.toLowerCase(Locale.ENGLISH).endsWith(" mine"));
		return (bare ? verb + " " + what + "." : out ? verb + " " + what + " from the " + thing + "." : verb + " the " + thing + " for " + what + ".") + with;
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
		int i = line + 1;
		while (i < lines.size() && joined(line, i))
		{
			i++;
		}
		return i;
	}

	/** Each task of a diary is a part of its own: the game marks them one by one. */
	private boolean joined(int a, int b)
	{
		Line x = line(a);
		Line y = line(b);
		return x.isStep() && x.step != null && y.isStep() && y.step != null && x.title.equals(y.title) && Objects.equals(x.task, y.task);
	}

	/** The first line of the part of a quest that this line is in; see endOfRun. */
	int startOfRun(int line)
	{
		int i = line;
		while (i > 0 && joined(line, i - 1))
		{
			i--;
		}
		return i;
	}

	int stops()
	{
		return file.stops.size();
	}

	Line line(int i)
	{
		return lines.get(i);
	}

	RouteFile.Stop stop(Line l)
	{
		return file.stops.get(l.stop);
	}
}
