package com.osrsquestplanner;

import com.google.gson.Gson;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import javax.inject.Inject;
import javax.inject.Provider;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * Stock with the game as it is now: the pack place by place, what is worn, the bank as it was last seen. Worked out again only when a
 * tick has passed or the pack, the bank or the place in the route changed; in between the marks and the lists read the same answer.
 * On the client thread. It only reads: nothing is moved, clicked or written.
 */
@Singleton
final class Holdings
{
	/** One place of the pack that is best put away at a bank. */
	static final class Mark
	{
		/** How many of this place go. */
		final int amount;
		/** Only a part of the stack goes: the amount is shown. */
		final boolean part;
		/** The route does not know the item: paler, and only when the player asked for it. */
		final boolean pale;

		Mark(int amount, boolean part, boolean pale)
		{
			this.amount = amount;
			this.part = part;
			this.pale = pale;
		}

		String label()
		{
			return part ? Stock.number(amount) : null;
		}
	}

	private final Supplier<Tracker> tracker;
	private final Supplier<Spot> here;
	private final Client client;
	private final BankList list;
	private final Banks banks;
	private final IntUnaryOperator plain;
	private final IntPredicate stacks;
	private final IntFunction<String> names;
	private final BooleanSupplier on;
	private final BooleanSupplier own;
	private final RoomTable table;
	private final Teleports tele;
	private final Map<Integer, Boolean> stackable = new HashMap<>();
	private Stock.Index index;
	private Stock stock;
	private Mark[] marks = new Mark[Room.PLACES];
	private int[] slots = new int[Room.PLACES];
	private Set<Integer> wornMarks = Collections.emptySet();
	private int tick = -1;
	private int position = -1;
	private Object carried;
	private Object bank;
	private Tracker seen;
	private boolean wasAt;
	private boolean started;
	private OverlayManager overlays;
	private Provider<PutOverlay> frames;
	private Provider<PutNote> note;

	@Inject
	Holdings(PlannerRoutePlugin plugin, PlannerRouteConfig config, Client client, ItemManager items, BankList list, Banks banks, Gson gson, OverlayManager overlays, Provider<PutOverlay> frames, Provider<PutNote> note)
	{
		this(plugin::tracker, plugin::here, client, list, banks, items::canonicalize, id ->
		{
			ItemComposition c = items.getItemComposition(id);
			return c != null && c.isStackable();
		}, id ->
		{
			ItemComposition c = items.getItemComposition(id);
			return c == null || c.getName() == null || c.getName().isEmpty() || "null".equals(c.getName()) ? null : c.getName();
		}, () -> config.putAway() && plugin.follows(), config::putAwayOwn, RoomTable.load(gson), new Teleports(gson));
		this.overlays = overlays;
		this.frames = frames;
		this.note = note;
	}

	Holdings(Supplier<Tracker> tracker, Supplier<Spot> here, Client client, BankList list, Banks banks, IntUnaryOperator plain, IntPredicate stacks, IntFunction<String> names, BooleanSupplier on, BooleanSupplier own, RoomTable table, Teleports tele)
	{
		this.tracker = tracker;
		this.here = here;
		this.client = client;
		this.list = list;
		this.banks = banks;
		this.plain = plain;
		this.stacks = stacks;
		this.names = names;
		this.on = on;
		this.own = own;
		this.table = table;
		this.tele = tele;
	}

	/** With the plugin: the frames in the pack and the list beside the bank come and go with it. */
	void start()
	{
		started = true;
		tick = -1;
		if (overlays != null)
		{
			overlays.add(frames.get());
			overlays.add(note.get());
		}
	}

	void stop()
	{
		if (overlays != null)
		{
			overlays.remove(frames.get());
			overlays.remove(note.get());
		}
		started = false;
		stock = null;
		index = null;
		marks = new Mark[Room.PLACES];
		wornMarks = Collections.emptySet();
	}

	boolean bankOpen()
	{
		Widget w = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		return w != null && !w.isHidden();
	}

	boolean boxOpen()
	{
		Widget w = client.getWidget(InterfaceID.BankDepositbox.UNIVERSE);
		return w != null && !w.isHidden();
	}

	/** The bank or a deposit box is on the screen: only then anything is marked. */
	boolean putting()
	{
		return bankOpen() || boxOpen();
	}

	private boolean stacks(int id)
	{
		return stackable.computeIfAbsent(id, stacks::test);
	}

	/** The answer for this moment, or null: no route, switched off, or not started. */
	Stock stock()
	{
		Tracker t = tracker.get();
		Bag bag = list.bag();
		if (!started || t == null || bag == null || !on.getAsBoolean())
		{
			stock = null;
			seen = null;
			return null;
		}
		int now = client.getTickCount();
		boolean at = putting() || Needs.near(banks, here.get());
		if (stock != null && now == tick && t == seen && t.position() == position && carried == bag.carried() && bank == bag.bank() && at == wasAt)
		{
			return stock;
		}
		tick = now;
		seen = t;
		position = t.position();
		carried = bag.carried();
		bank = bag.bank();
		wasAt = at;
		if (index == null || index.route != t.route)
		{
			index = Stock.Index.of(t.route, table, tele);
		}
		Item[] inv = items(InventoryID.INV);
		Map<Integer, Integer> pack = new LinkedHashMap<>();
		Map<Integer, Integer> notes = new LinkedHashMap<>();
		slots = new int[Room.PLACES];
		boolean[] note = new boolean[Room.PLACES];
		int used = 0;
		for (int i = 0; i < inv.length && i < Room.PLACES; i++)
		{
			Item it = inv[i];
			if (it == null || it.getId() <= 0 || it.getQuantity() <= 0)
			{
				continue;
			}
			used++;
			int id = plain.applyAsInt(it.getId());
			slots[i] = it.getId();
			note[i] = id != it.getId();
			(note[i] ? notes : pack).merge(id, it.getQuantity(), Bag::plus);
		}
		Map<Integer, Integer> worn = new LinkedHashMap<>();
		for (Item it : items(InventoryID.WORN))
		{
			if (it != null && it.getId() > 0 && it.getQuantity() > 0)
			{
				worn.merge(it.getId(), it.getQuantity(), Bag::plus);
			}
		}
		Stock.Held h = new Stock.Held(pack, notes, worn, bag.bank(), client.getItemContainer(InventoryID.INV) == null ? -1 : Room.PLACES - used);
		h.stacks = this::stacks;
		h.names = names;
		Banks.Bank nearest = banks == null || here.get() == null ? null : banks.nearest(here.get());
		stock = Stock.of(t, h, Needs.of(t, Needs.have(bag), t.position(), banks), list.rows(), index, banks, at, own.getAsBoolean(), nearest == null ? null : nearest.name);
		mark(inv, note);
		return stock;
	}

	private Item[] items(int container)
	{
		ItemContainer c = client.getItemContainer(container);
		Item[] items = c == null ? null : c.getItems();
		return items == null ? new Item[0] : items;
	}

	/** Which places of the pack go: of several of one kind the last ones, so that the first stay where the player keeps them. */
	private void mark(Item[] inv, boolean[] note)
	{
		marks = new Mark[Room.PLACES];
		wornMarks = new HashSet<>();
		for (Stock.Row row : stock.rows)
		{
			if (!row.puts())
			{
				continue;
			}
			if (row.putWorn)
			{
				wornMarks.addAll(row.members);
			}
			int left = row.put;
			for (int i = Math.min(inv.length, Room.PLACES) - 1; i >= 0; i--)
			{
				if (inv[i] == null || slots[i] == 0 || !row.members.contains(plain.applyAsInt(slots[i])))
				{
					continue;
				}
				int n = inv[i].getQuantity();
				if (note[i])
				{
					if (row.putNotes)
					{
						marks[i] = new Mark(n, false, row.pale);
					}
				}
				else if (left > 0)
				{
					int go = Math.min(n, left);
					marks[i] = new Mark(go, go < n, row.pale);
					left -= go;
				}
			}
		}
	}

	/** The mark for an item drawn in the pack beside the bank or in a deposit box, or null. place: the place in the pack, or -1 when not known. */
	Mark mark(int place, int itemId)
	{
		if (stock() == null || !putting())
		{
			return null;
		}
		if (place >= 0 && place < Room.PLACES && slots[place] == itemId)
		{
			return marks[place];
		}
		// Which place it is, is not known: then only when every place with this item goes. Not in the pack at all: something worn, as a deposit box shows it.
		Mark same = null;
		boolean inPack = false;
		for (int i = 0; i < Room.PLACES; i++)
		{
			if (slots[i] == itemId)
			{
				if (marks[i] == null || marks[i].part)
				{
					return null;
				}
				inPack = true;
				same = marks[i];
			}
		}
		return inPack ? same : wornMarks.contains(itemId) ? new Mark(1, false, false) : null;
	}

	/** For tests: the marks of the pack, place by place. */
	Mark[] marks()
	{
		stock();
		return marks;
	}
}
