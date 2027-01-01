package com.osrsquestplanner;

import java.util.*;
import lombok.RequiredArgsConstructor;

/** One thing to do. A route is a list of these, in order. */
class Line
{
	enum Kind
	{
		TRAVEL, PICKUP, TRAIN, STEP,
		/** A visit to a bank that the planner put here: see BankStep. */
		BANK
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

	/** For a pickup: the route's own words for it. The lines of a stop are not always in the order of the route file, see Route.atHome. */
	RouteFile.Pickup pickup;
	/** For a pickup. */
	String item;
	int quantity;
	int[] ids = {};
	/**
	 * What else counts as having this thing: its own ids together with what the steps of its quests take in its place, such as any pickaxe
	 * where the route names a bronze one, or the kinds of a thing that the route names without saying which ("Nails"). Route fills it.
	 * Empty where no step says more than the name: then the ids alone count. Read it through has().
	 */
	int[] alike = {};
	/** The words of the line before and after the amount and the name, so that it can be said with another amount: see say. */
	String lead;
	String tail;
	/**
	 * For a trip that the planner put in to get things on the way: the lines of those things, as their places in the route. Null for
	 * every other line. When all of them are behind the player or owned, nobody is sent on the trip.
	 */
	int[] trip;
	/** For something a monster drops: who to kill for it, first the one the route names. Empty for everything else. */
	List<Hunt.Prey> prey = List.of();
	/** How many to own right after this pickup, or 0 when the route does not say. */
	int stock;
	/** What this ingredient becomes. With enough of one of these there is no need for it. */
	List<Part> parts = List.of();
	/**
	 * For a line of an achievement diary: what the game marks when it is done, as Facts.diary reads it. The id of the task, or the name of
	 * the tier for the line that collects its reward. Null when the route does not say and the words do not tell for certain.
	 */
	String task;
	/** For a diary task: the name of its tier. When that tier's reward is collected, the task is done as well. */
	String tier;
	/** The quests this pickup is for, or empty when the route does not say. */
	List<String> quests = List.of();
	/** For something bought: who or what opens the shop. For something made or gathered: the furnace, wheel, person or tree. Null when the plugin does not know. */
	Guide.Shop seller;
	/** Something to make, not to buy or pick up. */
	boolean make;
	/** Something to cut, mine, fish or pick from a thing that stands in many places. */
	boolean gather;
	/** The name of the shop, the place to make it at or the thing it comes from; empty when the route does not say. */
	String from = "";
	/** For something made: the materials and the tools, when the route or the item's one recipe names them. */
	List<Use> uses = List.of();
	/** There are several ways to make it and the route does not say which: what is named is one of them, as an example. */
	boolean guess;
	/** One line of the route on how the thing is got, for the small text under the step. Null when it has none. */
	String hint;
	/** For something made: how, in plain words, and what to outline in the inventory. Null for everything else. */
	Making making;
	/** The line's own words say what to click or to use, so no second line repeats it. */
	boolean says;
	/** A quest at this same stop hands this out itself, and Quest Helper has that quest: it sends the player for it at the right moment. */
	boolean inQuest;
	/** Done or made in the player's own house. Where that stands is theirs to choose, so there is no path to it and the box says so. */
	boolean home;
	/** A task of an achievement diary. Quest Helper has the diary, but not this one task alone: our own text stays. */
	boolean diary;

	/** A material or a tool of something made. */
	@RequiredArgsConstructor
	static class Use
	{
		final String name;
		final int[] ids;
		/** How many this pickup takes in all; 1 for a tool. */
		final int quantity;
		final boolean tool;
		/** A tool that works only when worn, such as gloves for nettles. */
		final boolean worn;

		Use(String name, int[] ids, int quantity, boolean tool)
		{
			this(name, ids, quantity, tool, false);
		}
	}

	@RequiredArgsConstructor
	static class Part
	{
		final int[] ids;
		final int stock;
	}

	/** For a bank visit: what the plan takes out and puts away there. */
	BankVisit bank;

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

	boolean isTravel()
	{
		return kind == Kind.TRAVEL;
	}

	boolean isPickup()
	{
		return kind == Kind.PICKUP;
	}

	boolean isTraining()
	{
		return kind == Kind.TRAIN;
	}

	boolean isStep()
	{
		return kind == Kind.STEP;
	}

	boolean isBank()
	{
		return kind == Kind.BANK;
	}

	/** For a pickup: whether a thing with this name and these ids is the same thing. */
	boolean isFor(String name, int[] ids)
	{
		return item.equalsIgnoreCase(name) || (ids != null && Needs.overlap(ids, this.ids));
	}

	/** Whether something that is made here takes this other pickup as a material. */
	boolean takes(Line pickup)
	{
		return uses.stream().anyMatch(u -> !u.tool && pickup.isFor(u.name, u.ids));
	}

	/** The ids to count for "does the player have it": the item's own, and what serves in its place. Empty when the plugin cannot see it. */
	int[] has()
	{
		return alike.length > 0 ? alike : ids;
	}

	/**
	 * For a pickup: how many are still to buy, make or pick up. What the player has already is not got a second time, wherever it is: with
	 * 3 of 5 in the bank it is 2. owned: how many they have in all; carried: how many of those are with them. An older route does not say
	 * how many to own: then only what is carried counts.
	 */
	int toGet(int owned, int carried)
	{
		return Math.max(0, stock > 0 ? stock - owned : toCarry() - carried);
	}

	int toGet(Facts facts)
	{
		return has().length == 0 ? toCarry() : toGet(facts.owned(has()), facts.carried(has()));
	}

	/** The line's own words with another amount: "Buy 2 Rope at Ned's Handmade Rope." */
	String say(int n)
	{
		return lead == null || tail == null ? text : lead + (n > 1 ? n + " " : "") + item + tail;
	}

	/** For a pickup: how many to have with you, carried or worn, before it counts as got. That is what is fetched here, never more than the route wants owned. */
	int toCarry()
	{
		return Math.max(1, stock > 0 ? Math.min(quantity, stock) : quantity);
	}

	/** Whether there is enough of what this ingredient becomes, wherever it is. */
	boolean made(Facts facts)
	{
		return isPickup() && stock > 0 && parts.stream().anyMatch(p -> p.ids.length > 0 && facts.owned(p.ids) >= p.stock);
	}

	/**
	 * Whether this pickup is behind the player: enough is owned for what is still to come, and what is fetched here is with them. In the bank
	 * alone is not enough for that: see banked. Only for a route that says how many to own.
	 */
	boolean got(Facts facts)
	{
		return isPickup() && stock > 0 && (made(facts) || (has().length > 0 && facts.owned(has()) >= stock && facts.carried(has()) >= toCarry()));
	}

	/** Enough is owned, but it is in the bank or carried as notes: nothing to buy, something to take out. */
	boolean banked(Facts facts)
	{
		return isPickup() && stock > 0 && has().length > 0 && !made(facts) && facts.owned(has()) >= stock && facts.carried(has()) < toCarry();
	}

	boolean fight()
	{
		return step != null && step.fight;
	}
}
