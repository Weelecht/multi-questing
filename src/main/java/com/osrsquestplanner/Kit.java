package com.osrsquestplanner;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToIntFunction;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Skill;
import net.runelite.api.gameval.InventoryID;

/** Everything a teleport can ask about, as the game shows it at this moment. Nothing is assumed: what is not seen is not there. */
final class Kit
{
	/** The inventory under the game's own numbers. A note has another number than its item and so counts for nothing. */
	final Map<Integer, Integer> bag;
	final Map<Integer, Integer> worn;
	/** The runes in the rune pouch, while the pouch is in the inventory. */
	final Map<Integer, Integer> pouch;
	/** The bank as it was last seen, or null when it was never opened. Placeholders are not in it. */
	final Map<Integer, Integer> bank;
	/** The game's numbers and the quests. */
	final Facts facts;
	/** The level as it is now, with a boost or a drain: that is what a spell goes by. */
	final ToIntFunction<String> level;

	Kit(Map<Integer, Integer> bag, Map<Integer, Integer> worn, Map<Integer, Integer> pouch, Map<Integer, Integer> bank, Facts facts, ToIntFunction<String> level)
	{
		this.bag = bag;
		this.worn = worn;
		this.pouch = pouch;
		this.bank = bank;
		this.facts = facts;
		this.level = level;
	}

	/** On the client thread. memory: what the plugin remembers of the bank. */
	static Kit of(Client client, Facts facts, Bag memory)
	{
		Map<Integer, Integer> bag = items(client.getItemContainer(InventoryID.INV));
		return new Kit(bag, items(client.getItemContainer(InventoryID.WORN)), Pouch.in(bag) ? Pouch.runes(client) : Collections.emptyMap(), memory.bank(), facts, skill ->
		{
			try
			{
				return client.getBoostedSkillLevel(Skill.valueOf(skill.toUpperCase(Locale.ENGLISH)));
			}
			catch (IllegalArgumentException e)
			{
				// A skill this RuneLite does not know: not there, so never ready by mistake.
				return 0;
			}
		});
	}

	private static Map<Integer, Integer> items(ItemContainer c)
	{
		Map<Integer, Integer> out = new HashMap<>();
		if (c != null)
		{
			for (Item i : c.getItems())
			{
				if (i != null && i.getId() > 0 && i.getQuantity() > 0)
				{
					out.merge(i.getId(), i.getQuantity(), Bag::plus);
				}
			}
		}
		return out;
	}
}
