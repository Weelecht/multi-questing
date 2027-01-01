package com.osrsquestplanner;

import java.util.*;
import java.util.stream.Collectors;
import net.runelite.api.WorldView;
import net.runelite.api.coords.*;


/** A place in the world. No RuneLite in here, so it can be tested without the game. */
class Spot
{
	final int x;
	final int y;
	final int plane;
	final boolean exact;
	/** The name of an approximate place, or null. */
	final String near;
	final int[] top;

	Spot(int x, int y, int plane, boolean exact, String near, int[] top)
	{
		this.x = x;
		this.y = y;
		this.plane = plane;
		this.exact = exact;
		this.near = near;
		this.top = top != null && top.length == 2 ? top : null;
	}

	Spot(int x, int y, int plane)
	{
		this(x, y, plane, true, null, null);
	}

	static Spot of(WorldPoint w)
	{
		return w == null ? null : new Spot(w.getX(), w.getY(), w.getPlane());
	}

	WorldPoint world()
	{
		return new WorldPoint(x, y, plane);
	}

	/** Its tiles in the area that the game has loaded, on the floor the player is on: more than one when a private copy of an area repeats it. */
	List<LocalPoint> tiles(WorldView view)
	{
		return WorldPoint.toLocalInstance(view, world()).stream().filter(w -> w.getPlane() == view.getPlane()).map(w -> LocalPoint.fromWorld(view, w)).filter(Objects::nonNull).collect(Collectors.toList());
	}

	/** Tiles between two places, whatever the floor. */
	int distance(Spot o)
	{
		return Math.max(Math.abs(x - o.x), Math.abs(y - o.y));
	}

	/** The square to head for from here: this one, the way in for a place underground, or null when it is on another map. */
	Spot toward(Spot here)
	{
		if (distance(here) <= FAR)
		{
			return this;
		}
		Spot in = top == null ? null : new Spot(top[0], top[1], 0);
		return in != null && in.distance(here) <= FAR ? in : null;
	}

	boolean same(Spot o)
	{
		return o != null && x == o.x && y == o.y && plane == o.plane;
	}

	/** Where to walk to from here: "120 tiles north-east". For a place underground, seen from the surface, the way in. */
	String from(Spot here)
	{
		if (here == null)
		{
			return null;
		}
		int d = distance(here);
		if (top != null && d > FAR)
		{
			Spot in = new Spot(top[0], top[1], 0);
			if (in.distance(here) < FAR)
			{
				int up = in.distance(here);
				return up < 8 ? "Underground: the way in is near here" : "Underground: go about " + up + " tiles " + direction(here, in) + " and look for the way in";
			}
		}
		if (d > FAR)
		{
			return "Far away, or on another map such as a cave";
		}
		if (d < 3)
		{
			return plane == here.plane ? "You are there" : plane > here.plane ? "Here, on a floor above you" : "Here, on a floor below you";
		}
		return d + " tiles " + direction(here, this) + (plane == here.plane ? "" : plane > here.plane ? ", on a floor above" : ", on a floor below");
	}

	/** The same in as few words as possible, or an empty text when it cannot be said so. */
	String brief(Spot here)
	{
		int d = here == null ? FAR + 1 : distance(here);
		return d > FAR ? "" : d < 3 ? "here" : d + " tiles " + direction(here, this);
	}

	/** Caves lie thousands of tiles north of their entrance on the map, so such a distance is not a walk. */
	private static final int FAR = 2500;
	private static final String[] WINDS = {"east", "north-east", "north", "north-west", "west", "south-west", "south", "south-east"};

	private static String direction(Spot a, Spot b)
	{
		double turn = Math.atan2(b.y - a.y, b.x - a.x) / (Math.PI / 4);
		return WINDS[Math.floorMod((int) Math.round(turn), 8)];
	}
}
