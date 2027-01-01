package com.osrsquestplanner;

import com.google.gson.*;
import java.util.*;
import javax.inject.*;
import lombok.RequiredArgsConstructor;

/**
 * Who or what to travel with, and where to get on, for the ways of travel that a route names in words: "Ship: Port Sarim - Musa Point",
 * "Fairy ring: DLQ", "Charter ship: Port Sarim to Port Tyras". From rides.json beside guide.json, made by runelite/scripts/plugin-rides.mjs
 * from Shortest Path's own tables and the planner's list of ways. It is for the marks in the world while Shortest Path has not said
 * which way it goes, or is not there: with its answer, the same words come from Shortest Path itself (Passage).
 */
@Singleton
final class Rides
{
	static final String FILE = "rides.json";
	static final String FORMAT = "osrs-quest-planner-rides";
	/** A place below ground is this far north of the place above it. */
	private static final int CAVE = 6400;
	private static final int DEEP = 4800;

	/** One person or object to travel with. */
	@RequiredArgsConstructor
	static final class Board
	{
		/** A tile to stand on beside it. */
		final Spot at;
		/** The game's number of the person or object. */
		final int id;
		/** The menu option and the name, as Shortest Path has them: "Travel Renu", "Musa Point Captain Tobias". */
		final String words;
		/** What to choose there, such as the place to go to, or empty. */
		final String choice;

		private Board to(String place)
		{
			return new Board(at, id, words, place);
		}
	}

	/** A way with two ends. */
	@RequiredArgsConstructor
	private static final class Link
	{
		private final int ax;
		private final int ay;
		private final int bx;
		private final int by;
		private final List<Board> ab;
		private final List<Board> ba;
	}

	/** A network: from every stop to every other. */
	private static final class Net
	{
		private final Map<String, List<Board>> stops = new LinkedHashMap<>();
		private List<Board> other = List.of();
	}

	private final Map<String, Link> links = new LinkedHashMap<>();
	private final Map<String, Net> nets = new LinkedHashMap<>();
	/** Ways that are a ride, with nobody and nothing that we could outline. */
	private final List<String> unmarked = new ArrayList<>();

	@Inject
	Rides(Gson gson)
	{
		read(gson);
	}

	static Rides load(Gson gson)
	{
		return new Rides(gson);
	}

	private void read(Gson gson)
	{
		try
		{
			JsonObject file = Resources.json(gson, FILE, FORMAT);
			if (file == null)
			{
				return;
			}
			for (var e : file.getAsJsonObject("links").entrySet())
			{
				JsonObject o = e.getValue().getAsJsonObject();
				JsonArray a = o.getAsJsonArray("a");
				JsonArray b = o.getAsJsonArray("b");
				links.put(e.getKey(), new Link(a.get(0).getAsInt(), a.get(1).getAsInt(), b.get(0).getAsInt(), b.get(1).getAsInt(), boards(o.getAsJsonArray("ab")), boards(o.getAsJsonArray("ba"))));
			}
			for (var e : file.getAsJsonObject("nets").entrySet())
			{
				JsonObject o = e.getValue().getAsJsonObject();
				Net n = new Net();
				for (var s : o.getAsJsonObject("stops").entrySet())
				{
					n.stops.put(s.getKey(), boards(s.getValue().getAsJsonObject().getAsJsonArray("boards")));
				}
				n.other = boards(o.getAsJsonArray("other"));
				nets.put(e.getKey(), n);
			}
			if (file.has("unmarked"))
			{
				file.getAsJsonArray("unmarked").forEach(e -> unmarked.add(e.getAsString()));
			}
		}
		catch (Exception e)
		{
			// Without the list, only what Shortest Path tells is marked.
			links.clear();
			nets.clear();
			unmarked.clear();
		}
	}

	private static List<Board> boards(JsonArray all)
	{
		List<Board> out = new ArrayList<>();
		for (JsonElement e : all)
		{
			JsonArray b = e.getAsJsonArray();
			out.add(new Board(new Spot(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt()), b.get(3).getAsInt(), b.get(4).getAsString(), b.get(5).getAsString()));
		}
		return out;
	}

	/** How many ways with two ends and how many networks are known. */
	int size()
	{
		return links.size() + nets.size();
	}

	/** Whether these words of a route name something to travel with, and not a teleport or a walk. */
	boolean knows(String travel)
	{
		String text = travel == null ? "" : travel.trim();
		int cut = text.indexOf(": ");
		return links.containsKey(text) || unmarked.contains(text) || (cut > 0 && nets.containsKey(text.substring(0, cut)));
	}

	/**
	 * Where to get on for this way of travel. travel: the route's words for the way to a stop. to: where that stop is, which says from
	 * which end of a ship's line the journey goes; null when not known, then both ends count. Empty when the words name nothing we know.
	 */
	List<Board> boards(String travel, Spot to)
	{
		String text = travel == null ? "" : travel.trim();
		Link link = links.get(text);
		if (link != null)
		{
			if (to == null)
			{
				List<Board> both = new ArrayList<>(link.ab);
				both.addAll(link.ba);
				return both;
			}
			int y = to.y >= DEEP + CAVE / 2 ? to.y - CAVE : to.y;
			int a = Math.max(Math.abs(link.ax - to.x), Math.abs(link.ay - y));
			int b = Math.max(Math.abs(link.bx - to.x), Math.abs(link.by - y));
			return b <= a ? link.ab : link.ba;
		}
		int cut = text.indexOf(": ");
		Net net = cut < 0 ? null : nets.get(text.substring(0, cut));
		if (net == null)
		{
			return List.of();
		}
		String rest = text.substring(cut + 2).trim();
		List<Board> out = new ArrayList<>();
		int between = rest.indexOf(" to ");
		// "Port Sarim to Port Tyras": on at the first, and the second is what to choose.
		if (between > 0 && rest.indexOf(" to ", between + 1) < 0 && net.stops.containsKey(rest.substring(0, between)))
		{
			String place = rest.substring(between + 4).trim();
			for (Board b : net.stops.get(rest.substring(0, between)))
			{
				out.add(b.to(place));
			}
			return out;
		}
		// "DLQ": from any other ring.
		if (!net.stops.containsKey(rest))
		{
			return out;
		}
		for (var s : net.stops.entrySet())
		{
			if (!s.getKey().equals(rest))
			{
				for (Board b : s.getValue())
				{
					out.add(b.to(rest));
				}
			}
		}
		for (Board b : net.other)
		{
			out.add(b.to(rest));
		}
		return out;
	}
}
