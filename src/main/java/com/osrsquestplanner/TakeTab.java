package com.osrsquestplanner;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.bank.BankSearch;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.TagManager;

/**
 * The open bank with only what is still to take out: a tag of RuneLite's own Bank Tags plugin, made on the fly and kept in memory. It is
 * a filter and no more: the player takes everything out by hand, and none of their own tags or layouts is touched. Without Bank Tags, or
 * with it switched off, there is no such view and the marks and the list beside the bank go on as before.
 */
@Singleton
final class TakeTab
{
	/** Shown as the title of the bank. Bank Tags allows no colon in a tag of the player, so none of theirs can have this name or begin with it. */
	static final String NAME = "Multi questing: to take";
	/** No layout is looked up or saved for it, and nothing can be added to it or dragged in it. */
	static final int OPTIONS = BankTagsService.OPTION_NO_LAYOUT;
	/** The words of the button, see TakeTabButton. */
	static final String ONLY = "Show what to take";
	static final String WHOLE = "Show the whole bank";
	/** The game's own number for the potion store in place of a tab. */
	static final int POTIONS = 15;
	/** The name of the button that Quest Helper puts in the bank for its own tab. */
	static final String HELPER = "quest-helper";

	private final Client client;
	private final ClientThread clientThread;
	private final EventBus bus;
	private final PluginManager plugins;
	private final BankSearch search;
	private final BankList list;
	private final Supplier<Tracker> tracker;
	private final BooleanSupplier byItself;
	/** Both come from the Bank Tags plugin. Optional: without it they stay null, and everything else of ours works. */
	@com.google.inject.Inject(optional = true)
	BankTagsService service;
	@com.google.inject.Inject(optional = true)
	TagManager tags;

	/** For what the note beside the bank calls "take out as well": needed before the next bank, and not in the list of the plan. */
	Supplier<Stock> stock = () -> null;

	/** From here on: used on the client thread only. */
	private boolean started;
	/** The bank was just opened, and whether to open the tag by itself is still to decide. That happens once. */
	private boolean opening;
	/** What the tag shows: the numbers of the things that lie in the bank and are still to take. */
	private Set<Integer> ids = Collections.emptySet();
	/** The tab of the bank that the player looked at before ours, to go back to it. 0 is the whole bank. */
	private int before;

	@Inject
	TakeTab(PlannerRoutePlugin plugin, PlannerRouteConfig config, Client client, ClientThread clientThread, EventBus bus, PluginManager plugins, BankSearch search, BankList list, Holdings holdings)
	{
		// While the player does something else, such as a quest opened by hand, the bank stays as it is. The button is there all the same.
		this(client, clientThread, bus, plugins, search, list, plugin::tracker, () -> config.takeTab() && plugin.follows());
		this.stock = holdings::stock;
	}

	TakeTab(Client client, ClientThread clientThread, EventBus bus, PluginManager plugins, BankSearch search, BankList list, Supplier<Tracker> tracker, BooleanSupplier byItself)
	{
		this.client = client;
		this.clientThread = clientThread;
		this.bus = bus;
		this.plugins = plugins;
		this.search = search;
		this.list = list;
		this.tracker = tracker;
		this.byItself = byItself;
	}

	void start()
	{
		bus.register(this);
		clientThread.invoke(() ->
		{
			started = true;
			if (service != null && tags != null)
			{
				// Also while Bank Tags is off: it may be switched on later. It is one entry in a list in memory.
				tags.registerTag(NAME, this::contains);
			}
		});
	}

	void stop()
	{
		bus.unregister(this);
		clientThread.invoke(() ->
		{
			if (there() && open())
			{
				close();
			}
			if (service != null && tags != null)
			{
				tags.unregisterTag(NAME);
			}
			started = false;
			opening = false;
			ids = Collections.emptySet();
		});
	}

	/** Whether Bank Tags is there and switched on. */
	private boolean there()
	{
		return service instanceof Plugin && tags != null && plugins.isPluginActive((Plugin) service);
	}

	/** Whether the bank shows our tag now. Bank Tags itself closes it when the player goes to another tab, searches or closes the bank. */
	private boolean open()
	{
		return NAME.equals(service.getActiveTag());
	}

	private boolean bankOpen()
	{
		Widget w = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		return w != null && !w.isHidden();
	}

	/** Asked by Bank Tags for each thing in the bank, with the number it has there: a placeholder has another one than the item, and is never in. */
	boolean contains(int itemId)
	{
		return ids.contains(itemId);
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded e)
	{
		if (e.getGroupId() == InterfaceID.BANKMAIN)
		{
			opening = true;
		}
	}

	/** Before Bank Tags hears of it, while it still knows which tag was open. */
	@Subscribe(priority = 1)
	public void onWidgetClosed(WidgetClosed e)
	{
		if (e.getGroupId() != InterfaceID.BANKMAIN || !e.isUnload())
		{
			return;
		}
		opening = false;
		before = 0;
		ids = Collections.emptySet();
		if (there() && open())
		{
			// Bank Tags remembers the last tab and opens it again the next time. That must not be ours: it may have nothing to show then.
			clientThread.invokeLater(() ->
			{
				if (there() && (service.getActiveTag() == null || open()))
				{
					service.closeBankTag();
				}
			});
		}
	}

	/** At the end of the queue: a tab that Bank Tags or Quest Helper opens again together with the bank is open by then. */
	@Subscribe
	public void onGameTick(GameTick e)
	{
		if (bankOpen())
		{
			clientThread.invokeLater(this::look);
		}
	}

	/** Once a tick while the bank is open: what was taken leaves the tag, and the tag closes when nothing is left. */
	void look()
	{
		if (!started || !bankOpen())
		{
			return;
		}
		if (!there())
		{
			opening = false;
			ids = Collections.emptySet();
			return;
		}
		if (client.getItemContainer(InventoryID.BANK) == null)
		{
			// The window can come before what is in it.
			return;
		}
		boolean first = opening;
		opening = false;
		Set<Integer> old = ids;
		ids = toTake();
		if (!open())
		{
			if (first && byItself.getAsBoolean() && !ids.isEmpty() && service.getActiveTag() == null && !typing() && free())
			{
				show();
			}
			return;
		}
		if (helperTab())
		{
			// Quest Helper has the bank now, and sorts out itself which tab that is.
			before = 0;
			close();
		}
		else if (ids.isEmpty() || (first && !byItself.getAsBoolean()))
		{
			close();
		}
		else if (first)
		{
			// Bank Tags remembered ours, as after a crash of the game: opened again, the way we open it.
			show();
		}
		else if (wholeBank() || !ids.equals(old))
		{
			search.layoutBank();
		}
	}

	/** The button was clicked: to the tag, or back to the bank as it was. */
	void press()
	{
		if (!started || !bankOpen() || !there())
		{
			return;
		}
		if (open())
		{
			close();
			return;
		}
		ids = toTake();
		if (!ids.isEmpty() && free())
		{
			show();
		}
	}

	/** What the button says, or null when there is nothing for it to do. */
	String word()
	{
		if (!started || !bankOpen() || !there())
		{
			return null;
		}
		return open() ? WHOLE : !ids.isEmpty() && free() ? ONLY : null;
	}

	private void show()
	{
		before = 0;
		wholeBank();
		service.openBankTag(NAME, OPTIONS);
	}

	private void close()
	{
		// Back to the tab from before, if it still has something in it and the player did not go anywhere else.
		if (before > 0 && before <= BankList.TABS.length && client.getVarbitValue(VarbitID.BANK_CURRENTTAB) == 0 && client.getVarbitValue(BankList.TABS[before - 1]) > 0)
		{
			client.setVarbit(VarbitID.BANK_CURRENTTAB, before);
		}
		before = 0;
		service.closeBankTag();
	}

	/**
	 * A tag filters only the tab that the bank is at, so the bank has to be at the one with everything. Bank Tags and Quest Helper do the
	 * same for their own tabs. It is only about what the window shows: nothing is sent to the game. Whether that was needed.
	 */
	private boolean wholeBank()
	{
		int now = client.getVarbitValue(VarbitID.BANK_CURRENTTAB);
		if (now == 0)
		{
			return false;
		}
		before = now;
		client.setVarbit(VarbitID.BANK_CURRENTTAB, 0);
		return true;
	}

	/** Neither the potion store nor Quest Helper's tab is open: a tag on top of those would leave both half on the screen. */
	private boolean free()
	{
		return client.getVarbitValue(VarbitID.BANK_CURRENTTAB) != POTIONS && !helperTab();
	}

	/** The player is searching or typing something. Opening a tag would end that. */
	private boolean typing()
	{
		return client.getVarcIntValue(VarClientID.MESLAYERMODE) != 0;
	}

	/** Whether Quest Helper's own tab is open. It is no tag of Bank Tags; its button in the bank looks pressed then. */
	private boolean helperTab()
	{
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		Widget[] made = bank == null ? null : bank.getDynamicChildren();
		for (int i = made == null ? -1 : made.length - 1; i >= 0; i--)
		{
			if (made[i] != null && HELPER.equals(made[i].getName()) && !made[i].isHidden())
			{
				return made[i].getSpriteId() == SpriteID.Miscgraphics3.UNKNOWN_BUTTON_SQUARE_SMALL_SELECTED;
			}
		}
		return false;
	}

	/** What is still to take and lies in the bank: the rows that the marks go by, at a planned bank visit all of its list, and what to take out as well. */
	private Set<Integer> toTake()
	{
		Set<Integer> wanted = new HashSet<>();
		for (BankList.Row r : list.rows())
		{
			if (r.left > 0)
			{
				add(wanted, r.ids);
			}
		}
		Tracker t = tracker.get();
		if (t != null && list.bag() != null)
		{
			Needs n = Needs.of(t, Needs.have(list.bag()), t.position(), list.banks());
			if (n.atBank)
			{
				n.toTake(true).forEach(r -> add(wanted, r.ids));
			}
		}
		Stock s = stock.get();
		if (s != null)
		{
			s.takes().forEach(r -> wanted.addAll(r.members));
		}
		Set<Integer> out = new HashSet<>();
		ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		Item[] items = bank == null || wanted.isEmpty() ? null : bank.getItems();
		for (int i = 0; items != null && i < items.length; i++)
		{
			// The amount of a placeholder is 0.
			if (items[i] != null && items[i].getQuantity() > 0 && wanted.contains(items[i].getId()))
			{
				out.add(items[i].getId());
			}
		}
		return out;
	}

	private static void add(Set<Integer> to, int[] ids)
	{
		for (int id : ids)
		{
			to.add(id);
		}
	}
}
