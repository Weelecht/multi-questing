package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.coords.WorldPoint;

/**
 * Something to click on a way that Shortest Path worked out: a door, gate, ladder, stairs, trapdoor, cave entrance, boat, fairy ring and
 * so on. Shortest Path names each with its menu option, its name and the game's number, and with the tile to stand on. That number and
 * that tile say which of several ladders it is, and the two ends say whether it goes up or down. Ride makes the lines in the box from
 * the same words; this is for the marks in the world.
 */
final class Passage
{
	/** "Climb-up Ladder 12964": the words, then the number. */
	private static final Pattern INFO = Pattern.compile("^(.*\\S)\\s+(\\d+)$");
	private static final Pattern UP = Pattern.compile("\\b(?:climb|go|walk|jump)[- ]?up\\b");
	private static final Pattern DOWN = Pattern.compile("\\b(?:climb|go|walk|jump)[- ]?down\\b");
	/** Both ends of a ladder or of stairs are this close on the map. */
	private static final int BESIDE = 8;
	/** A cave lies 6400 tiles north of its way in. */
	private static final int CAVE = 6400;
	private static final int ABOUT = 100;
	/** A door or a shortcut joins two places close by. Farther than this is a ride: a ship, a glider, a fairy ring. */
	private static final int RIDE = 20;
	/** "1: Brimhaven", "E: Aldarin", "2. Verdant Valley": a key to press, then the name. */
	private static final Pattern KEY = Pattern.compile("^[0-9A-Za-z]{1,2}[:.]\\s+");

	/** The game's number of the object, or of the person for a boat, a glider or a carpet. */
	final int id;
	/** The menu option and the name: "Climb-up Ladder", "Travel Captain Tobias". */
	final String words;
	/** Where you stand when you use it. */
	final Spot from;
	/** Where it brings you. */
	final Spot to;
	/** The place on the path where it brings you. */
	final int at;
	/** What to choose there, such as the place a ship sails to, in Shortest Path's own word; empty when it names none. */
	final String info;

	Passage(int id, String words, Spot from, Spot to, int at)
	{
		this(id, words, from, to, at, "");
	}

	Passage(int id, String words, Spot from, Spot to, int at, String info)
	{
		this.id = id;
		this.words = words;
		this.from = from;
		this.to = to;
		this.at = at;
		this.info = info == null ? "" : info;
	}

	/** From the words of Shortest Path, in the order of the way. A teleport has nothing to click in the world and is left out, and so is everything in a house. */
	static List<Passage> of(List<?> transports, List<WorldPoint> path)
	{
		List<Passage> out = new ArrayList<>();
		int at = 0;
		for (Object o : transports)
		{
			Map<?, ?> t = o instanceof Map ? (Map<?, ?>) o : Collections.emptyMap();
			if (!(t.get("origin") instanceof WorldPoint) || !(t.get("destination") instanceof WorldPoint))
			{
				continue;
			}
			WorldPoint a = (WorldPoint) t.get("origin");
			WorldPoint b = (WorldPoint) t.get("destination");
			for (int i = at + 1; i < path.size(); i++)
			{
				if (path.get(i).equals(b) && path.get(i - 1).equals(a))
				{
					at = i;
					break;
				}
			}
			Matcher m = INFO.matcher(t.get("objectInfo") instanceof String ? ((String) t.get("objectInfo")).replaceAll("[<>]", "").trim() : "");
			if (!m.matches() || m.group(2).length() > 9 || AccountExport.house(a.getX(), a.getY()))
			{
				continue;
			}
			out.add(new Passage(Integer.parseInt(m.group(2)), m.group(1), new Spot(a.getX(), a.getY(), a.getPlane()), new Spot(b.getX(), b.getY(), b.getPlane()), at,
				t.get("displayInfo") instanceof String ? choice((String) t.get("displayInfo")) : ""));
		}
		return Collections.unmodifiableList(out);
	}

	/** The name to choose, without the key to press for it. As choice in runelite/scripts/lib/rides.mjs. */
	static String choice(String info)
	{
		return info == null ? "" : KEY.matcher(info.replaceAll("[<>]", "").trim()).replaceFirst("").replaceFirst("\\.$", "").trim();
	}

	/** Whether it carries the player far: a ship, a glider, a fairy ring, a guide. Not a door, stairs or a way into a cave. */
	boolean far()
	{
		return way() == null && Math.max(Math.abs(to.x - from.x), Math.abs(to.y - from.y)) > RIDE;
	}

	/** For a ride, what to click and what to choose: "Captain Tobias: Musa Point", "Travel Renu: Aldarin", "Travel Holgart". Else null. */
	String ride()
	{
		return far() ? say(words, info) : null;
	}

	/** The words with the choice after them. A ship's menu option is the place it sails to: then only the name stands before it. */
	static String say(String words, String choice)
	{
		if (choice == null || choice.isEmpty())
		{
			return words;
		}
		for (String place : new String[]{choice, "The " + choice})
		{
			if (words.length() > place.length() + 1 && words.charAt(place.length()) == ' ' && words.regionMatches(true, 0, place, 0, place.length()))
			{
				return words.substring(place.length() + 1) + ": " + place;
			}
		}
		return words + ": " + choice;
	}

	/**
	 * "Up" or "Down" for a ladder, stairs or trapdoor, by the floors and places that it joins; null for a door, a boat and everything else.
	 * The menu option decides only where the two ends do not tell.
	 */
	String way()
	{
		int dx = Math.abs(to.x - from.x);
		int dy = to.y - from.y;
		if (to.plane != from.plane && dx <= BESIDE && Math.abs(dy) <= BESIDE)
		{
			return to.plane > from.plane ? "Up" : "Down";
		}
		if (dx <= ABOUT && Math.abs(Math.abs(dy) - CAVE) <= ABOUT)
		{
			return dy > 0 ? "Down" : "Up";
		}
		String w = words.toLowerCase(Locale.ENGLISH);
		return UP.matcher(w).find() ? "Up" : DOWN.matcher(w).find() ? "Down" : null;
	}
}
