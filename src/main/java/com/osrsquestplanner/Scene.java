package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.ItemLayer;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InventoryID;

/** The people, objects and items of the current step that are around the player now. Looked up again every game tick, on the client thread. */
@Singleton // the plugin looks, and the overlays draw what it found
class Scene
{
	private static final int AROUND_OBJECT = 12;
	/** How far around the player a furnace, wheel or tree is looked for when the route gives no place for it. */
	static final int IN_SIGHT = 30;
	private static final int AROUND_PERSON = 40;

	private final Client client;
	private List<NPC> people = Collections.emptyList();
	private List<TileObject> objects = Collections.emptyList();
	private List<Ground> items = Collections.emptyList();
	private List<LocalPoint> places = Collections.emptyList();
	/** Everything that lies on the ground around the player, kept up to date by the game's own events. */
	private final Map<Tile, List<TileItem>> lying = new HashMap<>();
	/** The monsters to kill for the thing that is to get now, the nearest few. */
	private List<NPC> prey = Collections.emptyList();
	/** One of that thing lies on the floor: the monsters are drawn thin meanwhile. */
	private boolean preyThin;

	/** Something on the ground to pick up. */
	static class Ground
	{
		final ItemLayer layer;
		final TileItem item;
		/** Its name in the game, or null. */
		final String name;
		/** Whether it is what the current line is about, and not something else to get here. */
		final boolean now;

		private Ground(ItemLayer layer, TileItem item, String name, boolean now)
		{
			this.layer = layer;
			this.item = item;
			this.name = name;
			this.now = now;
		}
	}

	@Inject
	Scene(Client client)
	{
		this.client = client;
	}

	List<NPC> people()
	{
		return people;
	}

	List<TileObject> objects()
	{
		return objects;
	}

	/** What to pick up, wherever it lies on the floor you are on. */
	List<Ground> items()
	{
		return items;
	}

	/** The tile of the step, more than once when a private copy of an area repeats it. Only on the floor you are on. */
	List<LocalPoint> places()
	{
		return places;
	}

	/** Who to kill for what a monster drops: see hunt. */
	List<NPC> prey()
	{
		return prey;
	}

	boolean preyThin()
	{
		return preyThin;
	}

	void clear()
	{
		prey = Collections.emptyList();
		preyThin = false;
		people = Collections.emptyList();
		objects = Collections.emptyList();
		items = Collections.emptyList();
		places = Collections.emptyList();
	}

	void appeared(Tile tile, TileItem item)
	{
		lying.computeIfAbsent(tile, k -> new ArrayList<>()).add(item);
	}

	void vanished(Tile tile, TileItem item)
	{
		List<TileItem> here = lying.get(tile);
		if (here != null && here.remove(item) && here.isEmpty())
		{
			lying.remove(tile);
		}
	}

	/** The game loads another area and tells again what lies there. */
	void forgetGround()
	{
		lying.clear();
	}

	/** Once, for a plugin that is switched on in the middle of the game: what lay there before is not told again. */
	void readGround()
	{
		lying.clear();
		WorldView view = client.getTopLevelWorldView();
		if (view == null || view.getScene() == null)
		{
			return;
		}
		for (Tile[][] floor : view.getScene().getTiles())
		{
			for (Tile[] row : floor)
			{
				for (Tile t : row)
				{
					readGround(t);
					readGround(t == null ? null : t.getBridge());
				}
			}
		}
	}

	private void readGround(Tile t)
	{
		if (t != null && t.getGroundItems() != null)
		{
			t.getGroundItems().forEach(i -> appeared(t, i));
		}
	}

	/** Which kinds of things were found, for the log. Settings can still hide a kind. */
	String marks()
	{
		List<String> found = new ArrayList<>();
		if (!people.isEmpty())
		{
			found.add("people");
		}
		if (!prey.isEmpty())
		{
			found.add("monsters to kill");
		}
		if (!objects.isEmpty())
		{
			found.add("objects");
		}
		if (!items.isEmpty())
		{
			found.add("items on the ground");
		}
		if (!places.isEmpty())
		{
			found.add("place");
		}
		return String.join(", ", found);
	}

	/** Nothing at all is marked in the world while the step is a fight. toGet: the pickups at this stop that are still needed. */
	void look(Line line, List<Line> toGet)
	{
		clear();
		WorldView view = client.getTopLevelWorldView();
		if (line == null || line.fight() || view == null)
		{
			return;
		}
		Guide.Step step = line.step;
		if (step != null && (step.npcs.length > 0 || step.npc != null))
		{
			List<NPC> found = new ArrayList<>();
			for (NPC n : view.npcs())
			{
				if (n != null && isPerson(n, step, line.spot))
				{
					found.add(n);
				}
			}
			people = found;
		}
		items = ground(view, step == null ? new int[0] : step.take, line, toGet);
		if (line.spot == null)
		{
			return;
		}
		int[] wantedObjects = step == null ? new int[0] : step.objects;
		List<LocalPoint> at = new ArrayList<>();
		List<TileObject> things = new ArrayList<>();
		for (WorldPoint w : WorldPoint.toLocalInstance(view, new WorldPoint(line.spot.x, line.spot.y, line.spot.plane)))
		{
			LocalPoint p = LocalPoint.fromWorld(view, w);
			if (p == null || w.getPlane() != view.getPlane())
			{
				continue;
			}
			at.add(p);
			if (wantedObjects.length > 0)
			{
				search(view.getScene().getTiles()[w.getPlane()], p, wantedObjects, things);
			}
		}
		places = at;
		objects = things;
	}

	/**
	 * After look: also everybody and everything that opens this shop, so that the player sees whom to buy from. A shop can have a keeper and
	 * an assistant, or be a stall or a chest. at: where the shop is, or null. People only around it: a keeper's number can be used in two towns.
	 */
	void sellers(Guide.Shop shop, Spot at)
	{
		WorldView view = client.getTopLevelWorldView();
		if (shop == null || view == null)
		{
			return;
		}
		if (shop.npcs.length > 0)
		{
			List<NPC> found = new ArrayList<>(people);
			for (NPC n : view.npcs())
			{
				if (n != null && !found.contains(n) && sells(n, shop, at))
				{
					found.add(n);
				}
			}
			people = found;
		}
		if ((shop.objects.length > 0 || shop.works != null) && at != null)
		{
			List<TileObject> things = new ArrayList<>(objects);
			works = shop.works;
			try
			{
				for (WorldPoint w : WorldPoint.toLocalInstance(view, new WorldPoint(at.x, at.y, at.plane)))
				{
					LocalPoint p = LocalPoint.fromWorld(view, w);
					if (p != null && w.getPlane() == view.getPlane())
					{
						search(view.getScene().getTiles()[w.getPlane()], p, shop.objects, things);
					}
				}
			}
			finally
			{
				works = null;
			}
			objects = things;
		}
	}

	/**
	 * Where the nearest thing or person of this kind is, in what the game shows around the player on their floor, or null when none is in
	 * sight. For something to make or gather that the route gives no place: a furnace is a furnace, so one in sight is the one to use.
	 */
	Spot nearest(Guide.Shop kind, Spot here)
	{
		WorldView view = client.getTopLevelWorldView();
		if (kind == null || here == null || view == null)
		{
			return null;
		}
		Spot best = null;
		if ((kind.objects.length > 0 || kind.works != null) && view.getScene() != null)
		{
			List<TileObject> things = new ArrayList<>();
			works = kind.works;
			try
			{
				for (WorldPoint w : WorldPoint.toLocalInstance(view, new WorldPoint(here.x, here.y, here.plane)))
				{
					LocalPoint p = LocalPoint.fromWorld(view, w);
					if (p != null && w.getPlane() == view.getPlane())
					{
						// By its menu every object in reach has to be asked: not as far as for a number.
						search(view.getScene().getTiles()[w.getPlane()], p, kind.objects, things, kind.works != null ? BY_MENU : IN_SIGHT);
					}
				}
			}
			finally
			{
				works = null;
			}
			for (TileObject o : things)
			{
				best = nearer(best, o.getLocalLocation(), here);
			}
		}
		if (kind.npcs.length > 0)
		{
			for (NPC n : view.npcs())
			{
				if (n != null && sells(n, kind, null))
				{
					best = nearer(best, n.getLocalLocation(), here);
				}
			}
		}
		return best;
	}

	private Spot nearer(Spot best, LocalPoint p, Spot here)
	{
		WorldPoint w = p == null ? null : WorldPoint.fromLocalInstance(client, p);
		if (w == null || w.getPlane() != here.plane)
		{
			return best;
		}
		Spot s = new Spot(w.getX(), w.getY(), w.getPlane());
		return s.distance(here) <= IN_SIGHT && (best == null || s.distance(here) < best.distance(here)) ? s : best;
	}

	private boolean sells(NPC n, Guide.Shop shop, Spot at)
	{
		NPCComposition c = n.getTransformedComposition();
		if (!has(shop.npcs, n.getId()) && (c == null || !has(shop.npcs, c.getId())))
		{
			return false;
		}
		if (at == null)
		{
			return true;
		}
		WorldPoint w = WorldPoint.fromLocalInstance(client, n.getLocalLocation());
		return w != null && new Spot(w.getX(), w.getY(), w.getPlane()).distance(at) <= AROUND_PERSON;
	}

	private List<Ground> ground(WorldView view, int[] take, Line line, List<Line> toGet)
	{
		Set<Integer> now = new HashSet<>();
		IntStream.of(take).forEach(now::add);
		Set<Integer> wanted = new HashSet<>(now);
		for (Line l : toGet)
		{
			IntStream.of(l.ids).forEach(l == line ? now::add : wanted::add);
		}
		wanted.addAll(now);
		if (wanted.isEmpty())
		{
			return Collections.emptyList();
		}
		List<Ground> out = new ArrayList<>();
		lying.forEach((t, on) ->
		{
			if (t.getWorldLocation().getPlane() == view.getPlane())
			{
				ground(t, on, wanted, now, out);
			}
		});
		return out;
	}

	private void ground(Tile t, List<TileItem> on, Set<Integer> wanted, Set<Integer> now, List<Ground> out)
	{
		if (t.getItemLayer() == null)
		{
			return;
		}
		for (TileItem i : on)
		{
			// What another player dropped or killed for is not ours to take, least of all for an ironman.
			if (i != null && wanted.contains(i.getId()) && i.getOwnership() != TileItem.OWNERSHIP_OTHER)
			{
				ItemComposition c = client.getItemDefinition(i.getId());
				out.add(new Ground(t.getItemLayer(), i, c == null ? null : c.getName(), now.contains(i.getId())));
			}
		}
	}

	private void search(Tile[][] tiles, LocalPoint p, int[] objectIds, List<TileObject> things)
	{
		search(tiles, p, objectIds, things, AROUND_OBJECT);
	}

	private void search(Tile[][] tiles, LocalPoint p, int[] objectIds, List<TileObject> things, int around)
	{
		for (int x = Math.max(0, p.getSceneX() - around); x <= p.getSceneX() + around && x < tiles.length; x++)
		{
			for (int y = Math.max(0, p.getSceneY() - around); y <= p.getSceneY() + around && y < tiles[x].length; y++)
			{
				Tile t = tiles[x][y];
				if (t == null)
				{
					continue;
				}
				add(t, objectIds, things);
				if (t.getBridge() != null)
				{
					add(t.getBridge(), objectIds, things);
				}
			}
		}
	}

	private void add(Tile t, int[] ids, List<TileObject> things)
	{
		add(t.getWallObject(), ids, things);
		add(t.getDecorativeObject(), ids, things);
		add(t.getGroundObject(), ids, things);
		if (t.getGameObjects() != null)
		{
			for (GameObject g : t.getGameObjects())
			{
				add(g, ids, things);
			}
		}
	}

	/** A large object stands on several tiles, but is one thing. */
	private void add(TileObject o, int[] ids, List<TileObject> things)
	{
		if (o != null && !things.contains(o) && isObject(o.getId(), ids))
		{
			things.add(o);
		}
	}

	/** While sellers or nearest search: an object that offers this menu option right now counts too. Else null. */
	private String works;
	/** How far around the player a thing is looked for by its menu option. */
	static final int BY_MENU = 15;

	private boolean isObject(int id, int[] ids)
	{
		if (has(ids, id))
		{
			return true;
		}
		// Some objects take another shape during a quest, and a farming patch with all that grows in it.
		ObjectComposition c = works == null && ids.length == 0 ? null : client.getObjectDefinition(id);
		if (c == null)
		{
			return false;
		}
		ObjectComposition now = c.getImpostorIds() == null ? c : c.getImpostor();
		return now != null && ((c != now && has(ids, now.getId())) || offers(now.getActions(), works));
	}

	/** Whether a menu has this option, such as Rake on a patch with weeds in it. */
	static boolean offers(String[] actions, String option)
	{
		if (actions == null || option == null)
		{
			return false;
		}
		for (String a : actions)
		{
			if (option.equalsIgnoreCase(a))
			{
				return true;
			}
		}
		return false;
	}

	private boolean isPerson(NPC n, Guide.Step step, Spot spot)
	{
		if (has(step.npcs, n.getId()))
		{
			return true;
		}
		NPCComposition c = n.getTransformedComposition();
		if (c != null && has(step.npcs, c.getId()))
		{
			return true;
		}
		// By name only near the place: many people share a name such as "Guard".
		if (step.npc == null || spot == null || n.getName() == null || !step.npc.equalsIgnoreCase(n.getName()))
		{
			return false;
		}
		WorldPoint w = WorldPoint.fromLocalInstance(client, n.getLocalLocation());
		return w != null && new Spot(w.getX(), w.getY(), w.getPlane()).distance(spot) <= AROUND_PERSON;
	}

	private static boolean has(int[] ids, int id)
	{
		return IntStream.of(ids).anyMatch(i -> i == id);
	}

	/** The places in the inventory. */
	private static final int INVENTORY = 28;

	/**
	 * For something a monster drops: the monsters of that kind around the player and what of the item lies on the player's floor, see Hunt.
	 * One pass over the people in sight, once a game tick and only while such a thing is to get. Marks nothing by itself: see mark.
	 * @return null when no monster drops it
	 */
	Hunt hunt(Line get, Facts facts, Hunt before)
	{
		WorldView view = client.getTopLevelWorldView();
		if (get == null || get.prey.isEmpty() || view == null)
		{
			return null;
		}
		Player me = client.getLocalPlayer();
		LocalPoint here = me == null ? null : me.getLocalLocation();
		// Whom another player fights: an ironman gets nothing from that one.
		Set<Actor> busy = new HashSet<>();
		if (view.players() != null)
		{
			for (Player p : view.players())
			{
				if (p != null && p != me && p.getInteracting() instanceof NPC)
				{
					busy.add(p.getInteracting());
				}
			}
		}
		List<Hunt.Beast> around = new ArrayList<>();
		if (view.npcs() != null)
		{
			for (NPC n : view.npcs())
			{
				if (n == null)
				{
					continue;
				}
				NPCComposition c = n.getTransformedComposition();
				Hunt.Prey kind = Hunt.kind(get.prey, n.getId(), c == null ? -1 : c.getId(), n.getName(), attackable(c));
				if (kind == null)
				{
					continue;
				}
				LocalPoint at = n.getLocalLocation();
				int far = here == null || at == null ? 0 : Math.max(Math.abs(at.getX() - here.getX()), Math.abs(at.getY() - here.getY())) / Perspective.LOCAL_TILE_SIZE;
				Actor fights = n.getInteracting();
				around.add(new Hunt.Beast(n, kind, n.getCombatLevel(), far, n.isDead(), busy.contains(n) || (fights instanceof Player && fights != me)));
			}
		}
		List<Hunt.Lying> floor = new ArrayList<>();
		lying.forEach((t, on) ->
		{
			if (t.getWorldLocation().getPlane() == view.getPlane())
			{
				on.stream().filter(i -> i != null && has(get.ids, i.getId())).forEach(i -> floor.add(new Hunt.Lying(i.getQuantity(), i.getOwnership())));
			}
		});
		ItemContainer bag = client.getItemContainer(InventoryID.INV);
		int room = -1;
		if (bag != null)
		{
			room = INVENTORY;
			for (Item i : bag.getItems())
			{
				room -= i != null && i.getId() > 0 && i.getQuantity() > 0 ? 1 : 0;
			}
			room = Math.max(0, room);
		}
		ItemComposition item = floor.isEmpty() || get.ids.length == 0 ? null : client.getItemDefinition(get.ids[0]);
		return Hunt.of(get, facts, around, floor, room, item != null && item.isStackable(), before);
	}

	/** After look: the monsters of this hunt get their mark, or none for null. */
	void mark(Hunt hunt)
	{
		List<NPC> found = new ArrayList<>();
		if (hunt != null)
		{
			hunt.marked.forEach(b -> found.add((NPC) b.npc));
		}
		prey = found;
		preyThin = hunt != null && hunt.thin;
	}

	private static boolean attackable(NPCComposition c)
	{
		if (c == null || c.getActions() == null)
		{
			return false;
		}
		for (String a : c.getActions())
		{
			if ("Attack".equalsIgnoreCase(a))
			{
				return true;
			}
		}
		return false;
	}
}
