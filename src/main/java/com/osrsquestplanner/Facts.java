package com.osrsquestplanner;

/** What the game shows at this moment. */
interface Facts
{
	int varbit(int id);

	int varp(int id);

	/** Whether the game lists the quest as finished. id: a name in net.runelite.api.Quest */
	boolean finished(String id);

	/** How many of these items are carried or worn. */
	int carried(int[] ids);

	/** How many of these the player has: carried, worn, as notes, and in the bank as it was last seen. */
	int owned(int[] ids);

	/** Whether we know what is in the bank. */
	boolean bankSeen();

	/** The level without boosts, or 0 for a skill the game does not have. */
	int level(String skill);

	/** Where the player is, or null. */
	Spot here();
}
