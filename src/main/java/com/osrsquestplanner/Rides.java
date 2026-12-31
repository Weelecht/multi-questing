package com.osrsquestplanner;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import javax.inject.Singleton;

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

		Board(Spot at, int id, String words, String choice)
		{
			this.at = at;
			this.id = id;
			this.words = words;
			this.choice = choice;
		}

		private Board to(String place)
		{
			return new Board(at, id, words, place);
		}
	}

	/** A way with two ends. */
	private static final class Link
	{
		private int ax;
		private int ay;
		private int bx;
		private int by;
		private List<Board> ab = Collections.emptyList();
		private List<Board> ba = Collections.emptyList();
	}

	/** A network: from every stop to every other. */
	private static final class Net
	{
		private final Map<String, List<Board>> stops = new LinkedHashMap<>();
		private List<Board> other = Collections.emptyList();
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
		try (InputStream in = Rides.class.getResourceAsStream(FILE))
		{
			if (in == null)
			{
				return;
			}
			try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				JsonObject file = gson.fromJson(r, JsonObject.class);
				if (file == null || !file.has("format") || !FORMAT.equals(file.get("format").getAsString()))
				{
					return;
				}
				for (Map.Entry<String, JsonElement> e : file.getAsJsonObject("links").entrySet())
				{
					JsonObject o = e.getValue().getAsJsonObject();
					Link l = new Link();
					l.ax = o.getAsJsonArray("a").get(0).getAsInt();
					l.ay = o.getAsJsonArray("a").get(1).getAsInt();
					l.bx = o.getAsJsonArray("b").get(0).getAsInt();
					l.by = o.getAsJsonArray("b").get(1).getAsInt();
					l.ab = boards(o.getAsJsonArray("ab"));
					l.ba = boards(o.getAsJsonArray("ba"));
					links.put(e.getKey(), l);
				}
				for (Map.Entry<String, JsonElement> e : file.getAsJsonObject("nets").entrySet())
				{
					JsonObject o = e.getValue().getAsJsonObject();
					Net n = new Net();
					for (Map.Entry<String, JsonElement> s : o.getAsJsonObject("stops").entrySet())
					{
						n.stops.put(s.getKey(), boards(s.getValue().getAsJsonObject().getAsJsonArray("boards")));
					}
					n.other = boards(o.getAsJsonArray("other"));
					nets.put(e.getKey(), n);
				}
				if (file.has("unmarked"))
				{
					for (JsonElement e : file.getAsJsonArray("unmarked"))
					{
						unmarked.add(e.getAsString());
					}
				}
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
			return Collections.emptyList();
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
		for (Map.Entry<String, List<Board>> s : net.stops.entrySet())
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
