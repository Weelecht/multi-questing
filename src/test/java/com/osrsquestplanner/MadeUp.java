package com.osrsquestplanner;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Skill;
import net.runelite.api.gameval.InventoryID;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A made-up client for tests: an inventory, what is worn, a bank, a rune pouch, levels and the game's numbers, and the plugin's Bag filled as the plugin fills it. */
final class MadeUp
{
	/** What a note or a placeholder of an item is called here: any other number will do, as in the game. */
	static final int NOTE = 100000;
	static final int PLACEHOLDER = 200000;

	final Client client = mock(Client.class);
	final Bag bag = new Bag();
	final Map<Integer, Integer> varbits = new HashMap<>();
	final Map<Integer, Integer> varps = new HashMap<>();
	final Map<Skill, Integer> levels = new HashMap<>();
	/** The game's own list: from the number of a kind of rune in the pouch to its item. */
	final Map<Integer, Integer> pouchRunes = new HashMap<>();
	private final Map<Integer, Item[]> containers = new HashMap<>();
	int tick = 1;

	MadeUp()
	{
		when(client.getVarbitValue(anyInt())).thenAnswer(i -> varbits.getOrDefault((Integer) i.getArgument(0), 0));
		when(client.getVarpValue(anyInt())).thenAnswer(i -> varps.getOrDefault((Integer) i.getArgument(0), 0));
		when(client.getTickCount()).thenAnswer(i -> tick);
		when(client.getGameCycle()).thenAnswer(i -> tick * 30);
		when(client.getBoostedSkillLevel(any())).thenAnswer(i -> levels.getOrDefault((Skill) i.getArgument(0), 1));
		when(client.getRealSkillLevel(any())).thenAnswer(i -> levels.getOrDefault((Skill) i.getArgument(0), 1));
		when(client.getItemContainer(anyInt())).thenAnswer(i ->
		{
			Item[] items = containers.get((Integer) i.getArgument(0));
			if (items == null)
			{
				return null;
			}
			ItemContainer c = mock(ItemContainer.class);
			when(c.getItems()).thenReturn(items);
			return c;
		});
		EnumComposition runes = mock(EnumComposition.class);
		when(runes.getIntValue(anyInt())).thenAnswer(i -> pouchRunes.getOrDefault((Integer) i.getArgument(0), -1));
		when(client.getEnum(Pouch.RUNES)).thenReturn(runes);
		inventory();
		worn();
	}

	private static Map<Integer, Integer> map(int... pairs)
	{
		Map<Integer, Integer> m = new LinkedHashMap<>();
		for (int i = 0; i + 1 < pairs.length; i += 2)
		{
			m.merge(pairs[i], pairs[i + 1], Integer::sum);
		}
		return m;
	}

	private static Item[] items(int... pairs)
	{
		Item[] out = new Item[pairs.length / 2];
		for (int i = 0; i < out.length; i++)
		{
			out[i] = new Item(pairs[2 * i], pairs[2 * i + 1]);
		}
		return out;
	}

	/** Pairs of item and amount. A note is the item's number plus NOTE. A new tick, as when the game tells of a change. */
	MadeUp inventory(int... pairs)
	{
		containers.put(InventoryID.INV, items(pairs));
		Map<Integer, Integer> all = map(pairs);
		Map<Integer, Integer> plain = new HashMap<>();
		Map<Integer, Integer> notes = new HashMap<>();
		all.forEach((id, n) -> (id >= NOTE ? notes : plain).merge(id >= NOTE ? id - NOTE : id, n, Integer::sum));
		// The plugin keeps what is carried under the game's own numbers, so a note is there under the note's number.
		bag.carried(all);
		bag.noted(notes);
		tick++;
		return this;
	}

	MadeUp worn(int... pairs)
	{
		containers.put(InventoryID.WORN, items(pairs));
		bag.worn(map(pairs));
		tick++;
		return this;
	}

	/** The bank was opened and holds this. A placeholder is the item's number plus PLACEHOLDER with amount 0: the plugin leaves those out. */
	MadeUp bank(int... pairs)
	{
		containers.put(InventoryID.BANK, items(pairs));
		Map<Integer, Integer> real = new HashMap<>();
		map(pairs).forEach((id, n) ->
		{
			if (id < PLACEHOLDER && n > 0)
			{
				real.merge(id, n, Integer::sum);
			}
		});
		bag.bank(real);
		tick++;
		return this;
	}

	/** Kind 1 to 4 of the pouch, as the game numbers its places. */
	MadeUp pouch(int place, int kind, int item, int amount)
	{
		int[] kinds = {29, 1622, 1623, 14285};
		int[] amounts = {1624, 1625, 1626, 14286};
		pouchRunes.put(kind, item);
		varbits.put(kinds[place - 1], kind);
		varbits.put(amounts[place - 1], amount);
		tick++;
		return this;
	}
}
