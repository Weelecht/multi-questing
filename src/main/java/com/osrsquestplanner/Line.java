package com.osrsquestplanner;

import java.util.Collections;
import java.util.List;

/** One thing to do. A route is a list of these, in order. */
class Line
{
	enum Kind
	{
		TRAVEL, PICKUP, TRAIN, STEP
	}

	final Kind kind;
	/** Index in the route's list of stops. */
	final int stop;
	/** Index in the stop's list of visits, or -1. */
	final int visit;
	/** The quest, or a word such as "Travel" for the other kinds. */
	final String title;
	final String text;
	final Spot spot;
	/** Stays the same when the route is planned again, so that ticks can be found back. */
	String key;

	/** For a step the plugin knows. */
	Guide.Quest quest;
	Guide.Step step;

	/** Quest Helper's names for this quest or diary, the one to ask for first. Empty when it has nothing for this line. */
	List<String> helpers = Collections.emptyList();

	/** For a pickup. */
	String item;
	int quantity;
	int[] ids = {};
	/** How many to own right after this pickup, or 0 when the route does not say. */
	int stock;
	/** What this ingredient becomes. With enough of one of these there is no need for it. */
	List<Part> parts = Collections.emptyList();

	static class Part
	{
		final int[] ids;
		final int stock;

		Part(int[] ids, int stock)
		{
			this.ids = ids;
			this.stock = stock;
		}
	}

	/** For training. */
	String skill;
	int level;

	Line(Kind kind, int stop, int visit, String title, String text, Spot spot, String key)
	{
		this.kind = kind;
		this.stop = stop;
		this.visit = visit;
		this.title = title;
		this.text = text;
		this.spot = spot;
		this.key = key;
	}

	/** Whether the player has what this pickup is for, also in the bank. Only for a route that says how many that is. */
	boolean owned(Facts facts)
	{
		return kind == Kind.PICKUP && stock > 0 && ((ids.length > 0 && facts.owned(ids) >= stock) || parts.stream().anyMatch(p -> p.ids.length > 0 && facts.owned(p.ids) >= p.stock));
	}

	boolean fight()
	{
		return step != null && step.fight;
	}
}
