package com.osrsquestplanner;

import java.util.Collections;
import java.util.Map;

/** The items you carry, wear, and had in the bank when you last opened it. */
class Bag
{
	enum Have
	{
		CARRIED, NOTED, BANK, MISSING, UNKNOWN
	}

	private Map<Integer, Integer> carried = Collections.emptyMap();
	private Map<Integer, Integer> worn = Collections.emptyMap();
	/** What you carry as bank notes, under the number of the item itself. */
	private Map<Integer, Integer> noted = Collections.emptyMap();
	private Map<Integer, Integer> bank;
	/** Whether the runes for a spell are there in place of its tablet; null: nobody looks, and the tablet is asked for. */
	Spells spells;

	void carried(Map<Integer, Integer> items)
	{
		carried = items;
	}

	Map<Integer, Integer> carried()
	{
		return carried;
	}

	void noted(Map<Integer, Integer> items)
	{
		noted = items;
	}

	void worn(Map<Integer, Integer> items)
	{
		worn = items;
	}

	/** null forgets the bank, for another account. */
	void bank(Map<Integer, Integer> items)
	{
		bank = items;
	}

	boolean bankSeen()
	{
		return bank != null;
	}

	int carried(int[] ids)
	{
		return count(carried, ids) + count(worn, ids);
	}

	/** Only what is worn or held in the hand. */
	int worn(int[] ids)
	{
		return count(worn, ids);
	}

	/** Everything together: with you, as notes, and in the bank if we know it. */
	int owned(int[] ids)
	{
		return plus(plus(carried(ids), count(noted, ids)), bank == null ? 0 : count(bank, ids));
	}

	Have have(int[] ids, int quantity)
	{
		if (ids.length == 0)
		{
			return Have.UNKNOWN;
		}
		int now = carried(ids);
		if (now >= quantity)
		{
			return Have.CARRIED;
		}
		if (plus(now, count(noted, ids)) >= quantity)
		{
			return Have.NOTED;
		}
		return owned(ids) >= quantity ? Have.BANK : Have.MISSING;
	}

	/** Two stacks together, never more than an int can hold. */
	static int plus(int a, int b)
	{
		return (int) Math.min((long) a + b, Integer.MAX_VALUE);
	}

	/** What was in the bank, or null. */
	Map<Integer, Integer> bank()
	{
		return bank;
	}

	private static int count(Map<Integer, Integer> items, int[] ids)
	{
		long n = 0;
		for (int id : ids)
		{
			n += items.getOrDefault(id, 0);
		}
		return (int) Math.min(n, Integer.MAX_VALUE);
	}
}
