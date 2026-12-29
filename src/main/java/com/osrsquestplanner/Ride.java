package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.coords.WorldPoint;

/** A boat, teleport or other transport on the way, in a few words. Doors, ladders and shortcuts are not worth a line: the path shows those. */
class Ride
{
	/** Who sails a boat: Shortest Path names the person and not the boat. */
	private static final List<String> CREWS = Arrays.asList("Squire", "Captain Bentley", "Cabin Boy Colin", "Bill Teach", "Antonia", "Captain Shanks", "Monk of Entrana", "Captain Barnaby", "Veos", "Customs officer", "Captain Tobias",
		"Sailor", "Barge guard", "Seaman Morris", "Captain Magoro", "Sandicrahb", "Kathy Corkat", "Fremennik warrior", "Jarvald", "Lumdo", "Jeb", "Holgart", "Ghost captain", "Dwarven Ferryman", "Dwarven Boatman", "Pirate Pete", "Achilka",
		"Larry", "Mord Gunnars", "Maria Gunnars", "Lokar Searunner");
	private static final Pattern BOAT = Pattern.compile("(?i)(.*?) ?\\b((?:row ?|fremennik |swamp )?boaty?|ferry|log raft)");
	/** What you choose in the menu, when that is not the name of a place. */
	private static final Set<String> VERBS = new HashSet<>(Arrays.asList("travel", "talk-to", "take-boat", "quick-travel", "board", "quick-board", "ride", "follow", "transport", "use", "enter", "exit", "tuxedo-time", "travel to platform", "pay-fare"));
	private static final Pattern NUMBER = Pattern.compile(" \\d+$");
	/** The key in the game's list of places: "D: Poison Waste", "4. Mushroom Meadow". */
	private static final Pattern KEY = Pattern.compile("^[0-9A-Z][:.] ");
	private static final Pattern LEAP = Pattern.compile("(?i)portal|teleport|\\blever\\b|obelisk|whirlpool");
	private static final int FAR = 64;

	final String what;
	/** Where to get on, or null for a teleport: that works anywhere. */
	final Spot from;
	/** The place on the path where it brings you. */
	final int at;
	/** For a teleport that has to wait after each use, else null. */
	final Cooldown cooldown;

	private Ride(String what, Spot from, int at)
	{
		this.what = what;
		this.from = from;
		this.at = at;
		cooldown = from == null ? Cooldown.of(what) : null;
	}

	/** From the words of Shortest Path. */
	static List<Ride> of(List<?> transports, List<WorldPoint> path)
	{
		List<Ride> out = new ArrayList<>();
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
			String object = text(t.get("objectInfo"));
			String what = name(object, text(t.get("displayInfo")), a, b);
			if (what != null)
			{
				out.add(new Ride(what, object.isEmpty() ? null : new Spot(a.getX(), a.getY(), a.getPlane()), at));
			}
		}
		return Collections.unmodifiableList(out);
	}

	private static String text(Object o)
	{
		// Never marks of ours or theirs in the words.
		return o instanceof String ? NUMBER.matcher(((String) o).replaceAll("[<>]", "").trim()).replaceAll("") : "";
	}

	/** @return null when it is not worth a line */
	private static String name(String object, String display, WorldPoint a, WorldPoint b)
	{
		String to = KEY.matcher(display).replaceFirst("");
		if (object.isEmpty())
		{
			return to.isEmpty() ? null : to;
		}
		if (AccountExport.house(a.getX(), a.getY()))
		{
			return to.isEmpty() ? null : "In your house: " + to;
		}
		if (object.endsWith("airy ring"))
		{
			return "Fairy ring" + (to.isEmpty() ? "" : " " + to);
		}
		if (object.toLowerCase().endsWith("spirit tree"))
		{
			return trip("Spirit tree", to, null);
		}
		if (object.endsWith("Trader Crewmember"))
		{
			return trip("Charter ship", to, "Trader Crewmember");
		}
		if (object.startsWith("Glider "))
		{
			return trip("Gnome glider", to, object.substring(7));
		}
		if (object.contains("Canoe"))
		{
			return trip("Canoe", to, null);
		}
		if (object.endsWith("Magic Mushtree"))
		{
			return trip("Magic Mushtree", to, null);
		}
		if (object.endsWith("Rug Merchant"))
		{
			return trip("Magic carpet", to, "Rug Merchant");
		}
		if (object.endsWith("Minecart") || object.endsWith("Train cart") || object.equals("Travel Trapdoor"))
		{
			return trip("Minecart", to, null);
		}
		if (object.equals("Use Basket"))
		{
			return trip("Balloon", to, null);
		}
		if (object.endsWith(" Renu"))
		{
			return trip("Quetzal", to, "Renu");
		}
		for (String crew : CREWS)
		{
			if (object.endsWith(" " + crew))
			{
				return trip("Boat", to.isEmpty() ? place(object.substring(0, object.length() - crew.length() - 1)) : to, crew);
			}
		}
		Matcher boat = BOAT.matcher(object);
		if (boat.matches())
		{
			String there = to.isEmpty() ? place(boat.group(1)) : to;
			// "Log raft" says more than "Boat".
			return there.isEmpty() ? object.substring(object.indexOf(' ') + 1) : trip("Boat", there, null);
		}
		int space = object.indexOf(' ');
		String thing = object.substring(space + 1);
		String verb = space < 0 ? "" : object.substring(0, space).toLowerCase();
		if (verb.equals("travel") || verb.equals("board") || verb.equals("ride") || verb.equals("follow") || verb.equals("transport"))
		{
			return trip(thing, to, null);
		}
		int dy = Math.abs(a.getY() - b.getY());
		// A cave lies 6400 north of its entrance: that is a ladder and not a journey.
		boolean far = Math.abs(a.getX() - b.getX()) > FAR || (dy > FAR && (dy < 6300 || dy > 6500));
		return far && LEAP.matcher(object).find() ? to.isEmpty() ? thing : to.contains(thing) ? to : trip(thing, to, null) : null;
	}

	private static String place(String option)
	{
		return VERBS.contains(option.toLowerCase()) ? "" : option;
	}

	private static String trip(String by, String to, String who)
	{
		return by + (to.isEmpty() ? "" : " to " + to) + (who == null ? "" : " (" + who + ")");
	}
}
