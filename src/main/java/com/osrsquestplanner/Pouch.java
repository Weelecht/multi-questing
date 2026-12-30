package com.osrsquestplanner;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;

/** The rune pouch: the game tells what is in it, wherever the pouch is. */
final class Pouch
{
	/** The pouch itself, plain and divine, and each with the lock of Trouver. */
	static final int[] IDS = {ItemID.BH_RUNE_POUCH, ItemID.BH_RUNE_POUCH_TROUVER, ItemID.DIVINE_RUNE_POUCH, ItemID.DIVINE_RUNE_POUCH_TROUVER};
	/** net.runelite.api.EnumID.RUNEPOUCH_RUNE: from the number of a kind of rune in the pouch to its item. */
	static final int RUNES = 982;
	private static final int[] KINDS = {VarbitID.RUNE_POUCH_TYPE_1, VarbitID.RUNE_POUCH_TYPE_2, VarbitID.RUNE_POUCH_TYPE_3, VarbitID.RUNE_POUCH_TYPE_4, VarbitID.RUNE_POUCH_TYPE_5, VarbitID.RUNE_POUCH_TYPE_6};
	private static final int[] AMOUNTS = {VarbitID.RUNE_POUCH_QUANTITY_1, VarbitID.RUNE_POUCH_QUANTITY_2, VarbitID.RUNE_POUCH_QUANTITY_3, VarbitID.RUNE_POUCH_QUANTITY_4, VarbitID.RUNE_POUCH_QUANTITY_5, VarbitID.RUNE_POUCH_QUANTITY_6};

	private Pouch()
	{
	}

	/** The runes in the pouch by item, or nothing when the game does not say. On the client thread. */
	static Map<Integer, Integer> runes(Client client)
	{
		Map<Integer, Integer> out = null;
		EnumComposition items = null;
		for (int i = 0; i < KINDS.length; i++)
		{
			int kind = client.getVarbitValue(KINDS[i]);
			int amount = client.getVarbitValue(AMOUNTS[i]);
			if (kind <= 0 || amount <= 0)
			{
				continue;
			}
			if (items == null)
			{
				items = client.getEnum(RUNES);
				if (items == null)
				{
					break;
				}
			}
			int id = items.getIntValue(kind);
			if (id > 0)
			{
				out = out == null ? new HashMap<>() : out;
				out.merge(id, amount, Integer::sum);
			}
		}
		return out == null ? Collections.emptyMap() : out;
	}

	static boolean in(Map<Integer, Integer> items)
	{
		if (items != null)
		{
			for (int id : IDS)
			{
				if (items.getOrDefault(id, 0) > 0)
				{
					return true;
				}
			}
		}
		return false;
	}
}
