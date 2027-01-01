package com.osrsquestplanner;

import java.util.*;

/** What the game shows at this moment. */
interface Facts
{
	int varbit(int id);

	int varp(int id);

	/** Whether the game lists the quest as finished. id: a name in net.runelite.api.Quest */
	boolean finished(String id);

	/** Whether the game lists the quest as begun and not yet finished. */
	boolean started(String id);

	/** Whether the game lists the quest as not begun at all. False for a quest it does not know. */
	boolean untouched(String id);

	/**
	 * Whether the game marks this achievement diary task as done (an id such as "KE1"), or, for the name of a tier such as
	 * "Karamja Easy", its reward as collected. False for a name the plugin does not know.
	 */
	boolean diary(String id);

	/** How many of these items are carried or worn. */
	int carried(int[] ids);

	/** How many of these items are worn or held in the hand. 0 where that is not known apart from carried. */
	default int worn(int[] ids)
	{
		return 0;
	}

	/** How many of these the player has: carried, worn, as notes, and in the bank as it was last seen. */
	int owned(int[] ids);

	/** Whether we know what is in the bank. */
	boolean bankSeen();

	/** The level without boosts, or 0 for a skill the game does not have. */
	int level(String skill);

	/** Where the player is, or null. */
	Spot here();

	// From here on: what Quest Helper's own conditions ask about (Reckon). Every answer can be "not known", and then nothing follows from it.

	/** How many are carried. wornOnly: only what is worn; notWorn: only what is in the pack. -1: not known. */
	default int carried(int[] ids, boolean wornOnly, boolean notWorn)
	{
		return wornOnly || notWorn ? -1 : carried(ids);
	}

	/** How many are in the bank as it was last seen, or -1 when it was not seen. */
	default int banked(int[] ids)
	{
		return bankSeen() ? Math.max(0, owned(ids) - carried(ids)) : -1;
	}

	/**
	 * { how many people or monsters with this id are in view, how many of those stand in one of the zones (doing this, when given) }, or null.
	 * base: the id they had before they changed their looks counts too, and each is placed on its own floor.
	 */
	default int[] npcs(int id, boolean base, String name, int[][] zones, Integer animation)
	{
		return null;
	}

	/**
	 * Whether one of these things (-1: any thing) stands on the player's floor, in one of the zones and closer than 'within' squares where
	 * those are given. gameOnly: no walls, floors or decorations. Null: not known.
	 */
	default Boolean object(int[] ids, int[][] zones, int within, boolean gameOnly)
	{
		return null;
	}

	/** Whether one of these items lies on the ground on the player's floor; at: on this square. Null: not known. */
	default Boolean ground(int[] ids, int[] at)
	{
		return null;
	}

	/** Whether a part of the screen (inner: -1 for none) shows one of the texts; kids: the parts inside it count, those from range[0] to before range[1]. Null: not known. */
	default Boolean widgetText(int group, int child, int inner, boolean kids, int[] range, String[] texts)
	{
		return null;
	}

	/** { model, sprite } of a part of the screen, an empty list when it is not there, null when not known. */
	default int[] widget(int group, int child, int inner)
	{
		return null;
	}

	/** Whether the player is in a private copy of an area. Null: not known. */
	default Boolean instance()
	{
		return null;
	}

	/** Free places in the pack, or -1. */
	default int freeSlots()
	{
		return -1;
	}

	/** Whether a spell can take the place of a teleport tablet: see Bag.spells. */
	default Spells spells()
	{
		return null;
	}

	/** A quest in the game's own list: NOT_STARTED, IN_PROGRESS or FINISHED. id: a name in net.runelite.api.Quest. Null: not known. */
	default String questState(String id)
	{
		return null;
	}

	/** What a plugin keeps in RuneLite's settings; forAccount: in the part for this account. Empty: nothing is kept. Null: not known. */
	default Optional<String> kept(String group, String key, boolean forAccount)
	{
		return null;
	}
}
