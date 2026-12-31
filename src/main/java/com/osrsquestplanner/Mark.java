package com.osrsquestplanner;

import java.awt.Color;

/**
 * One thing to outline in the game world: a person, an object, an item on the ground, a tile, or a door, ladder, boat or other ride on the way.
 * Only what to look for; Marks finds it around the player and SceneOverlay draws it. No RuneLite in here.
 */
final class Mark
{
	enum Kind
	{
		PERSON, OBJECT, ITEM, PLACE,
		/** Something to click on the way: an object at its place, or the person who sails the boat. */
		PASSAGE
	}

	/** A person named by a step walks about; an object stands near the place of its step. The same distances as for the present step (Scene). */
	static final int AROUND_PERSON = 40;
	static final int AROUND_OBJECT = 12;
	/** Shortest Path names the tile to stand on, right beside the door or ladder. */
	static final int AROUND_PASSAGE = 3;
	/** The crew of a boat walks about a little. */
	static final int AROUND_CREW = 12;
	private static final int[] NONE = {};
	/** For a coming target where monsters are, in place of the grey: red-orange, so that it differs from the orange of the path. */
	static final Color WARNING = new Color(255, 90, 50);

	final Kind kind;
	/** The game's numbers for it. An object can have more than one, such as a door that is open or closed. */
	final int[] ids;
	/** For a person without a number: the name, looked for near the place only. For a passage: the menu option and the name. Else null. */
	final String name;
	/** Where it is, or null for wherever it stands in the loaded area. */
	final Spot spot;
	/** How far from that place it may be, in tiles; 0 for anywhere. */
	final int around;
	/** To use right now: drawn in the present colour. Else it comes later: thin and light grey. */
	final boolean now;
	/** It belongs to a step with monsters around: the warning colour instead of grey. */
	final boolean warn;
	/** Which of the coming steps it is for: 1 is the next one. 0 for the present one. */
	final int step;
	/** A word beside it, such as "Up" on stairs that go both ways, or null. */
	final String label;
	/** For who or what to travel with: what to click and what to choose, "Captain Tobias: Musa Point". Said beside the present one. Else null. */
	final String ride;
	/** It is where a quest starts that the game lists as not begun: "Start: Rune Mysteries". Blue instead of grey. Else null. */
	final String start;

	private Mark(Kind kind, int[] ids, String name, Spot spot, int around, boolean now, boolean warn, int step, String label)
	{
		this(kind, ids, name, spot, around, now, warn, step, label, null, null);
	}

	private Mark(Kind kind, int[] ids, String name, Spot spot, int around, boolean now, boolean warn, int step, String label, String ride, String start)
	{
		this.ride = ride;
		this.start = start;
		this.kind = kind;
		this.ids = ids == null ? NONE : ids;
		this.name = name;
		this.spot = spot;
		this.around = around;
		this.now = now;
		this.warn = warn;
		this.step = step;
		this.label = label;
	}

	/** By its numbers wherever it walks, and by its name near the place. */
	static Mark person(int[] ids, String name, Spot spot)
	{
		return new Mark(Kind.PERSON, ids, name, spot, 0, false, false, 0, null);
	}

	/** By its numbers, but only near the place: a shop keeper has namesakes in every town. */
	static Mark personAt(int[] ids, Spot spot, int around)
	{
		return new Mark(Kind.PERSON, ids, null, spot, spot == null ? 0 : around, false, false, 0, null);
	}

	/** spot: null for an object that can stand in several places. */
	static Mark object(int[] ids, Spot spot)
	{
		return new Mark(Kind.OBJECT, ids, null, spot, spot == null ? 0 : AROUND_OBJECT, false, false, 0, null);
	}

	static Mark item(int[] ids)
	{
		return new Mark(Kind.ITEM, ids, null, null, 0, false, false, 0, null);
	}

	static Mark place(Spot spot)
	{
		return new Mark(Kind.PLACE, NONE, null, spot, 0, false, false, 0, null);
	}

	static Mark passage(Passage p)
	{
		return new Mark(Kind.PASSAGE, new int[]{p.id}, p.words, p.from, AROUND_PASSAGE, false, false, 0, p.way(), p.ride(), null);
	}

	/** Who or what to travel with, from our own list (Rides): found like a boat on a way of Shortest Path. */
	static Mark board(Rides.Board b)
	{
		return new Mark(Kind.PASSAGE, new int[]{b.id}, b.words, b.at, AROUND_PASSAGE, false, false, 0, null, Passage.say(b.words, b.choice), null);
	}

	/** The same thing as the one to use right now. */
	Mark present()
	{
		return new Mark(kind, ids, name, spot, around, true, false, 0, label, ride, start);
	}

	/** The same thing for the coming step with this number. */
	Mark later(int step, boolean warn)
	{
		return new Mark(kind, ids, name, spot, around, false, warn, step, label, ride, start);
	}

	/** The same thing as the place where a quest starts. */
	Mark starting(String word)
	{
		return new Mark(kind, ids, name, spot, around, now, warn, step, label, ride, word);
	}

	boolean has(int id)
	{
		for (int i : ids)
		{
			if (i == id)
			{
				return true;
			}
		}
		return false;
	}
}
