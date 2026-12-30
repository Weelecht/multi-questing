package com.osrsquestplanner;

/** One thing to take out of the bank before leaving it: the runes or the item of a teleport on the way, or coins for what is bought later. */
final class Take
{
	final String name;
	/** The item's numbers as the game has them unnoted; any of them will do. A note or a placeholder has another number and never counts. */
	final int[] ids;
	final int amount;
	/** What it is for, in a few words. */
	final String why;
	/** A rough amount, shown as "about 1,200". */
	final boolean about;
	/** The source has counted what the player carries by itself: amount is what is still to take, not what is needed in all. */
	final boolean net;

	Take(String name, int[] ids, int amount, String why, boolean about)
	{
		this(name, ids, amount, why, about, false);
	}

	private Take(String name, int[] ids, int amount, String why, boolean about, boolean net)
	{
		this.name = name;
		this.ids = ids.clone();
		this.amount = amount;
		this.why = why == null ? "" : why;
		this.about = about;
		this.net = net;
	}

	/** For a source that has looked into the inventory itself, as the teleports do for runes, staffs and charges. */
	Take net()
	{
		return new Take(name, ids, amount, why, about, true);
	}
}
