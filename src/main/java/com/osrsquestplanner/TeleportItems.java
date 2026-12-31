package com.osrsquestplanner;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;

/**
 * The teleports on the way and what they need: a word for each line of the transport box, and at a bank what the teleports up to the next bank
 * still lack, which BankList then marks in the bank. Looks at the game only when a tick has passed or the inventory or the bank changed.
 */
@Singleton
final class TeleportItems implements BankList.Source
{
	/** Tiles to a bank within which the list of what to take along shows. */
	static final int AT_BANK = 15;
	static final String WHY = "teleports";

	/** What to say at a bank about the teleports up to the next one. */
	static final class Along
	{
		final int ready;
		final int all;
		/** The later teleports that are not ready: name and word, and how it stands. The ones of the walk in the box have their word there. */
		final List<TeleportCheck.Result> open;

		Along(int ready, int all, List<TeleportCheck.Result> open)
		{
			this.ready = ready;
			this.all = all;
			this.open = open;
		}
	}

	private final Supplier<List<Ride>> rides;
	private final Supplier<Tracker> tracker;
	private final Supplier<Spot> here;
	private final Supplier<Facts> facts;
	private final BooleanSupplier on;
	private final Client client;
	private final BankList list;
	private final Teleports data;

	private List<TeleportCheck.Result> results = Collections.emptyList();
	private final Map<Ride, TeleportCheck.Result> words = new IdentityHashMap<>();
	private int inBox;
	private boolean atBank;
	private Along along;
	private String page;
	/** A book in the bank that a page with the player belongs in, or 0. */
	private int book;
	private int tick = -1;
	private int position = -1;
	private Object carried;
	private Object bank;
	private Object ridden;
	private Tracker seen;

	@Inject
	TeleportItems(PlannerRoutePlugin plugin, PlannerRouteConfig config, Client client, BankList list, Gson gson)
	{
		this(() -> plugin.trip().rides(), plugin::tracker, plugin::here, () -> new GameFacts(client, list.bag()), config::teleportItems, client, list, new Teleports(gson));
	}

	TeleportItems(Supplier<List<Ride>> rides, Supplier<Tracker> tracker, Supplier<Spot> here, Supplier<Facts> facts, BooleanSupplier on, Client client, BankList list, Teleports data)
	{
		this.rides = rides;
		this.tracker = tracker;
		this.here = here;
		this.facts = facts;
		this.on = on;
		this.client = client;
		this.list = list;
		this.data = data;
		list.add(this);
	}

	/** The word for a line of the transport box, or null when the line is no teleport that we know: then the box is as it was. */
	TeleportCheck.Result word(Ride r)
	{
		look();
		return words.get(r);
	}

	/** A page with the player that is not in its book yet: what to do with it, or null. */
	String page()
	{
		look();
		return page;
	}

	/** At a bank: how the teleports up to the next bank stand. Null elsewhere, and when there is none. */
	Along along()
	{
		look();
		return along;
	}

	private Along count()
	{
		if (!atBank || results.isEmpty())
		{
			return null;
		}
		int ready = 0;
		List<TeleportCheck.Result> open = new ArrayList<>();
		for (int i = 0; i < results.size(); i++)
		{
			TeleportCheck.Result r = results.get(i);
			if (r.state == TeleportCheck.State.READY || r.state == TeleportCheck.State.WIELD)
			{
				ready++;
			}
			else if (i >= inBox)
			{
				open.add(r);
			}
		}
		return new Along(ready, results.size(), open);
	}

	@Override
	public List<Take> takes(Tracker t, BankStretch stretch)
	{
		look();
		Map<Integer, Integer> all = new LinkedHashMap<>();
		for (TeleportCheck.Result r : results)
		{
			r.takes.forEach((id, n) -> all.merge(id, n, Integer::sum));
		}
		if (book > 0)
		{
			all.putIfAbsent(book, 1);
		}
		List<Take> out = new ArrayList<>();
		all.forEach((id, n) ->
		{
			String name = data.item(id);
			out.add(new Take(name == null ? "Item " + id : name, new int[]{id}, n, WHY, false).net());
		});
		return out;
	}

	/** All teleports of the last look, the ones of the box first. For tests. */
	List<TeleportCheck.Result> results()
	{
		look();
		return results;
	}

	private void look()
	{
		Bag bag = list.bag();
		if (bag == null || !on.getAsBoolean())
		{
			results = Collections.emptyList();
			words.clear();
			along = null;
			page = null;
			book = 0;
			tick = -1;
			return;
		}
		Tracker t = tracker.get();
		List<Ride> box = rides.get();
		int now = client.getTickCount();
		if (now == tick && t == seen && (t == null || t.position() == position) && carried == bag.carried() && bank == bag.bank() && ridden == box)
		{
			return;
		}
		tick = now;
		seen = t;
		position = t == null ? -1 : t.position();
		carried = bag.carried();
		bank = bag.bank();
		ridden = box;
		Facts f = facts.get();
		boolean free = Staff.free(f);
		pages(bag, f);
		List<TeleportCheck.Use> uses = new ArrayList<>();
		List<Ride> asked = new ArrayList<>();
		// First what the box shows: that is what the player does now.
		for (Ride r : box)
		{
			TeleportCheck.Use u = r.cooldown != null ? null : use(r.what, true, free);
			if (u != null)
			{
				uses.add(u);
				asked.add(r);
			}
		}
		inBox = uses.size();
		// Then what the route names for the journeys up to the next stop with a bank. The journey that the box shows is in the lines above.
		if (t != null && t.current() != null)
		{
			BankStretch s = BankStretch.of(t.route, t.position(), list.banks());
			RouteFile.Stop current = t.route.stop(t.current());
			for (RouteFile.Stop stop : s.journeys(t.route))
			{
				boolean shown = stop == current && !box.isEmpty();
				// A teleport of your own first and then a network (RouteFile.Board): both have to be there, the cloak and the staff for the ring.
				TeleportCheck.Use first = shown || stop.board == null ? null : use(stop.board.teleport, stop == current, free);
				if (first != null)
				{
					uses.add(first);
				}
				TeleportCheck.Use u = shown ? null : use(stop.travel, stop == current, free);
				if (u != null)
				{
					uses.add(u);
				}
				// The door to Zanaris wants the staff whatever the diary says: Staff.door.
				if (stop.staff != null && stop.staff.at == stop.n && Staff.DOOR.equals(stop.staff.why))
				{
					uses.add(TeleportCheck.Use.staff("Door to Zanaris", false));
				}
			}
		}
		results = uses.isEmpty() ? Collections.emptyList() : TeleportCheck.check(data, Kit.of(client, f, bag), uses);
		words.clear();
		for (int i = 0; i < asked.size() && i < results.size(); i++)
		{
			words.put(asked.get(i), results.get(i));
		}
		// What is to take out may have changed with the way in the box: the list for the bank looks again.
		list.again();
		Widget open = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		atBank = (open != null && !open.isHidden()) || list.banks().near(here.get(), AT_BANK);
		along = count();
	}

	/** Whether the player carries a page that a quest gave and that is not in the book yet: the teleport opens only when it is used on it. */
	private void pages(Bag bag, Facts f)
	{
		page = null;
		book = 0;
		for (Teleports.Way w : data.pages())
		{
			if (bag.carried(new int[]{w.page.id}) == 0 || f.varbit(w.page.varbit) != 0)
			{
				continue;
			}
			int[] books = w.parts.get(0).ids;
			if (bag.carried(books) > 0)
			{
				page = "Use " + w.page.name + " on the book: it opens a new teleport.";
				return;
			}
			for (int id : books)
			{
				if (bag.bank() != null && bag.bank().getOrDefault(id, 0) > 0)
				{
					book = id;
					page = "The page " + w.page.name + " goes in " + data.item(id) + ": it is in your bank.";
				}
			}
		}
	}

	private TeleportCheck.Use use(String name, boolean now, boolean free)
	{
		if (name == null || name.isEmpty())
		{
			return null;
		}
		List<Teleports.Way> ways = data.ways(name);
		if (!ways.isEmpty())
		{
			return TeleportCheck.Use.of(name, ways, now);
		}
		return Teleports.RING.equals(data.kind(name)) ? TeleportCheck.Use.staff(name, free) : null;
	}
}
