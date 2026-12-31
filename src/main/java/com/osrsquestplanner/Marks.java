package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.ItemLayer;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Point;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.DecorativeObjectDespawned;
import net.runelite.api.events.DecorativeObjectSpawned;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GroundObjectDespawned;
import net.runelite.api.events.GroundObjectSpawned;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.WallObjectDespawned;
import net.runelite.api.events.WallObjectSpawned;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;

/**
 * Finds around the player what Coming asks for: the door or ladder that is next on the way, and the things of the steps after this one.
 * SceneOverlay only draws what was found here.
 *
 * Nothing is searched for while a frame is drawn. The people, the items on the ground and the objects that matter are kept in lists by the
 * game's own events as they come and go. The loaded area is read once when an object is asked for that was not asked for before, which is
 * when the route moves on, and once a game tick the few lists are matched with what is asked for. All on the client thread.
 */
@Slf4j
@Singleton // the plugin looks, and the overlay draws what it found
class Marks
{
	/** So many light grey outlines at once, so that a town does not fill up. */
	static final int MOST = 8;
	/** Of many of a kind, such as cows or rocks, only the nearest ones. */
	static final int FEW = 3;
	private static final int[] NONE = {};
	/** A line in the log about the time it takes, every so many game ticks. */
	private static final int TELL = 1000;

	/** One thing that was found, with the mark it is for. */
	static final class Seen
	{
		final Mark mark;
		final NPC person;
		final TileObject object;
		final ItemLayer layer;
		final TileItem item;
		final LocalPoint place;
		/** Tiles from the player, or for a door or ladder from where Shortest Path says to stand. */
		private final int far;

		private Seen(Mark mark, NPC person, TileObject object, ItemLayer layer, TileItem item, LocalPoint place, int far)
		{
			this.mark = mark;
			this.person = person;
			this.object = object;
			this.layer = layer;
			this.item = item;
			this.place = place;
			this.far = far;
		}

		private Object thing()
		{
			return person != null ? person : object != null ? object : item;
		}
	}

	/** An object that one of the marks may be about, with the tiles it stands on. */
	private static final class Kept
	{
		private final TileObject o;
		private final int x0;
		private final int y0;
		private final int x1;
		private final int y1;
		private final int plane;

		private Kept(TileObject o, int x0, int y0, int x1, int y1, int plane)
		{
			this.o = o;
			this.x0 = x0;
			this.y0 = y0;
			this.x1 = x1;
			this.y1 = y1;
			this.plane = plane;
		}

		private int far(Spot s)
		{
			return Math.max(s.x < x0 ? x0 - s.x : s.x > x1 ? s.x - x1 : 0, s.y < y0 ? y0 - s.y : s.y > y1 ? s.y - y1 : 0);
		}
	}

	/** A person near the player, looked at once a tick. */
	private static final class Near
	{
		private final NPC n;
		private final int id;
		private final int shown;
		private final Spot at;

		private Near(NPC n, int id, int shown, Spot at)
		{
			this.n = n;
			this.id = id;
			this.shown = shown;
			this.at = at;
		}

		private boolean is(Mark m)
		{
			return m.has(id) || m.has(shown);
		}

		private boolean in(Set<Integer> ids)
		{
			return ids.contains(id) || ids.contains(shown);
		}
	}

	private final Client client;
	private final EventBus bus;
	private final Scene scene;
	private final Starts starts;
	/** Everybody in the loaded area. */
	private final Set<NPC> people = new LinkedHashSet<>();
	/** Everything that lies on the ground. */
	private final Map<Tile, List<TileItem>> lying = new HashMap<>();
	/** The objects that have one of the numbers asked for, or can take its shape, by that number. */
	private final Map<Integer, List<Kept>> objects = new HashMap<>();
	/** The other shapes that an object can take, such as a door open and closed, by its number. Asked of the game once for each. */
	private final Map<Integer, int[]> shapes = new HashMap<>();
	/** The numbers of the objects that are kept track of: all that were asked for since the area was loaded. */
	private Set<Integer> wanted = Collections.emptySet();
	private Coming.Plan plan = Coming.Plan.NOTHING;
	private volatile List<Seen> now = Collections.emptyList();
	private volatile List<Seen> coming = Collections.emptyList();
	private boolean listening;
	/** For the log and the tests: how long it takes, in nanoseconds. */
	private int looks;
	private long spent;
	private long worst;
	private long lastRead;
	private String said = "";

	@Inject
	Marks(Client client, EventBus bus, Scene scene, Starts starts)
	{
		this.client = client;
		this.bus = bus;
		this.scene = scene;
		this.starts = starts;
	}

	/** The door, ladder or boat to use now on the way to the present goal, when it is in sight. */
	List<Seen> now()
	{
		return now;
	}

	/** What the steps after this one are about, near the player, in the order in which it comes. At most MOST. */
	List<Seen> coming()
	{
		return coming;
	}

	/** How long the last reading of the loaded area took, in nanoseconds. */
	long lastRead()
	{
		return lastRead;
	}

	/** How many objects are kept track of. */
	int kept()
	{
		return objects.values().stream().mapToInt(List::size).sum();
	}

	/** Start to listen to what comes and goes. For a plugin that is switched on in the middle of the game: what is there already is not told again. */
	void start()
	{
		if (!listening)
		{
			bus.register(this);
			listening = true;
		}
		forget();
		WorldView view = client.getTopLevelWorldView();
		if (client.getGameState() != GameState.LOGGED_IN || view == null || view.getScene() == null)
		{
			return;
		}
		if (view.npcs() != null)
		{
			for (NPC n : view.npcs())
			{
				if (n != null)
				{
					people.add(n);
				}
			}
		}
		for (Tile[][] floor : view.getScene().getTiles())
		{
			for (Tile[] row : floor)
			{
				for (Tile t : row)
				{
					ground(t);
					ground(t == null ? null : t.getBridge());
				}
			}
		}
	}

	void stop()
	{
		if (listening)
		{
			bus.unregister(this);
			listening = false;
		}
		forget();
	}

	private void forget()
	{
		people.clear();
		lying.clear();
		objects.clear();
		wanted = Collections.emptySet();
		clear();
	}

	/** Nothing to mark: no route, or the route waits. The lists stay. */
	void clear()
	{
		plan = Coming.Plan.NOTHING;
		now = Collections.emptyList();
		coming = Collections.emptyList();
	}

	private void ground(Tile t)
	{
		if (t != null && t.getGroundItems() != null)
		{
			lying.computeIfAbsent(t, k -> new ArrayList<>()).addAll(t.getGroundItems());
		}
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned e)
	{
		people.add(e.getNpc());
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned e)
	{
		people.remove(e.getNpc());
		gone(e.getNpc());
	}

	@Subscribe
	public void onItemSpawned(ItemSpawned e)
	{
		lying.computeIfAbsent(e.getTile(), k -> new ArrayList<>()).add(e.getItem());
	}

	@Subscribe
	public void onItemDespawned(ItemDespawned e)
	{
		List<TileItem> here = lying.get(e.getTile());
		if (here != null && here.remove(e.getItem()) && here.isEmpty())
		{
			lying.remove(e.getTile());
		}
		gone(e.getItem());
	}

	@Subscribe
	public void onGameObjectSpawned(GameObjectSpawned e)
	{
		keep(e.getGameObject());
	}

	@Subscribe
	public void onGameObjectDespawned(GameObjectDespawned e)
	{
		drop(e.getGameObject());
	}

	@Subscribe
	public void onWallObjectSpawned(WallObjectSpawned e)
	{
		keep(e.getWallObject());
	}

	@Subscribe
	public void onWallObjectDespawned(WallObjectDespawned e)
	{
		drop(e.getWallObject());
	}

	@Subscribe
	public void onDecorativeObjectSpawned(DecorativeObjectSpawned e)
	{
		keep(e.getDecorativeObject());
	}

	@Subscribe
	public void onDecorativeObjectDespawned(DecorativeObjectDespawned e)
	{
		drop(e.getDecorativeObject());
	}

	@Subscribe
	public void onGroundObjectSpawned(GroundObjectSpawned e)
	{
		keep(e.getGroundObject());
	}

	@Subscribe
	public void onGroundObjectDespawned(GroundObjectDespawned e)
	{
		drop(e.getGroundObject());
	}

	/** The game loads another area and tells again which objects and items are there. People stay until the game says that they left. */
	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		GameState s = e.getGameState();
		if (s == GameState.LOADING || s == GameState.LOGIN_SCREEN || s == GameState.HOPPING)
		{
			objects.clear();
			lying.clear();
			// Only what is asked for now is kept from here on.
			wanted = plan.objects();
			now = Collections.emptyList();
			coming = Collections.emptyList();
		}
		if (s == GameState.LOGIN_SCREEN || s == GameState.HOPPING)
		{
			people.clear();
		}
	}

	/** Something left before the next look: its outline goes at once. */
	private void gone(Object thing)
	{
		if (now.stream().anyMatch(s -> s.thing() == thing))
		{
			now = now.stream().filter(s -> s.thing() != thing).collect(Collectors.toList());
		}
		if (coming.stream().anyMatch(s -> s.thing() == thing))
		{
			coming = coming.stream().filter(s -> s.thing() != thing).collect(Collectors.toList());
		}
	}

	private void keep(TileObject o)
	{
		if (o == null || wanted.isEmpty())
		{
			return;
		}
		int id = o.getId();
		Kept k = wanted.contains(id) ? put(id, o, null) : null;
		for (int shape : shapes(id))
		{
			if (shape != id && wanted.contains(shape))
			{
				k = put(shape, o, k);
			}
		}
	}

	private Kept put(int id, TileObject o, Kept made)
	{
		List<Kept> list = objects.computeIfAbsent(id, x -> new ArrayList<>());
		for (Kept k : list)
		{
			if (k.o == o)
			{
				return k;
			}
		}
		Kept k = made != null ? made : kept(o);
		if (k != null)
		{
			list.add(k);
		}
		return k;
	}

	/** Where it stands on the normal map, also inside a private copy of an area. A large object stands on several tiles. */
	private Kept kept(TileObject o)
	{
		LocalPoint at = o.getLocalLocation();
		Spot w = where(at, o.getPlane());
		if (w == null)
		{
			return null;
		}
		if (o instanceof GameObject)
		{
			Point min = ((GameObject) o).getSceneMinLocation();
			Point max = ((GameObject) o).getSceneMaxLocation();
			if (min != null && max != null)
			{
				int x0 = w.x - (at.getSceneX() - min.getX());
				int y0 = w.y - (at.getSceneY() - min.getY());
				return new Kept(o, x0, y0, x0 + max.getX() - min.getX(), y0 + max.getY() - min.getY(), w.plane);
			}
		}
		return new Kept(o, w.x, w.y, w.x, w.y, w.plane);
	}

	private void drop(TileObject o)
	{
		if (o == null)
		{
			return;
		}
		for (List<Kept> list : objects.values())
		{
			list.removeIf(k -> k.o == o);
		}
		gone(o);
	}

	private int[] shapes(int id)
	{
		return shapes.computeIfAbsent(id, k ->
		{
			ObjectComposition c = client.getObjectDefinition(k);
			int[] all = c == null ? null : c.getImpostorIds();
			return all == null ? NONE : all;
		});
	}

	/** Once, when an object is asked for that was not asked for before: which objects of the loaded area have the numbers. After that the game's events keep the lists right. */
	private void read()
	{
		long began = System.nanoTime();
		objects.clear();
		WorldView view = client.getTopLevelWorldView();
		if (!wanted.isEmpty() && view != null && view.getScene() != null)
		{
			for (Tile[][] floor : view.getScene().getTiles())
			{
				for (Tile[] row : floor)
				{
					for (Tile t : row)
					{
						keep(t);
						keep(t == null ? null : t.getBridge());
					}
				}
			}
		}
		lastRead = System.nanoTime() - began;
		log.debug("Marks: the loaded area was read for {} kinds of object in {} ms, {} kept", wanted.size(), lastRead / 100_000 / 10.0, kept());
	}

	private void keep(Tile t)
	{
		if (t == null)
		{
			return;
		}
		keep(t.getWallObject());
		keep(t.getDecorativeObject());
		keep(t.getGroundObject());
		GameObject[] all = t.getGameObjects();
		if (all != null)
		{
			for (GameObject g : all)
			{
				keep(g);
			}
		}
	}

	/** Once a game tick. here: where the player stands. reach: how far from the player a thing is still marked, in tiles. */
	void look(Coming.Plan plan, Spot here, int reach)
	{
		long began = System.nanoTime();
		this.plan = plan;
		Set<Integer> ids = plan.objects();
		if (!wanted.containsAll(ids))
		{
			// What was asked for before stays: the way grows shorter as the player walks, and that is no reason to read the area again.
			Set<Integer> all = new HashSet<>(ids);
			all.addAll(wanted);
			wanted = all;
			read();
		}
		if (plan.isEmpty() || here == null)
		{
			now = Collections.emptyList();
			coming = Collections.emptyList();
			return;
		}
		// What is marked for the present step is not marked a second time: needed now and later, it has the present colour.
		Set<Object> taken = Collections.newSetFromMap(new IdentityHashMap<>());
		taken.addAll(scene.people());
		taken.addAll(scene.objects());
		// Who drops the thing to get is marked by Scene, also while thin; and where a quest starts now is blue (Starts).
		taken.addAll(scene.prey());
		taken.addAll(starts.people());
		taken.addAll(starts.objects());
		scene.items().forEach(i -> taken.add(i.item));
		Set<LocalPoint> tiles = new HashSet<>(scene.places());
		List<Near> near = near(here, reach);
		List<Seen> first = new ArrayList<>();
		for (Mark m : plan.now)
		{
			// Of a crew, any of them will do: a few of the same name. Of two ladders, the one.
			find(m, here, reach, m.ride != null ? FEW : 1, near, taken, tiles, first);
		}
		List<Seen> later = new ArrayList<>();
		for (Mark m : plan.coming)
		{
			if (later.size() >= MOST)
			{
				break;
			}
			find(m, here, reach, Math.min(m.kind == Mark.Kind.PASSAGE || m.kind == Mark.Kind.PLACE ? 1 : FEW, MOST - later.size()), near, taken, tiles, later);
		}
		now = first;
		coming = later;
		tell(System.nanoTime() - began);
	}

	/** For the log: what is outlined, once for each change, and now and then how long a look takes. */
	private void tell(long took)
	{
		spent += took;
		worst = Math.max(worst, took);
		if (++looks >= TELL)
		{
			log.debug("Marks: a look takes {} thousandths of a millisecond on average and {} at most; {} people and {} objects are kept", spent / looks / 1000, worst / 1000, people.size(), kept());
			looks = 0;
			spent = 0;
			worst = 0;
		}
		String news = now.size() + " to use now on the way, " + coming.size() + " for later";
		if (!news.equals(said))
		{
			said = news;
			if (!now.isEmpty() || !coming.isEmpty())
			{
				log.debug("Outlined in the game: {}", news);
			}
		}
	}

	/** Everybody within reach, read once for all marks. Only when a mark asks for a person. */
	private List<Near> near(Spot here, int reach)
	{
		boolean asked = false;
		for (Mark m : plan.now)
		{
			asked |= m.kind == Mark.Kind.PERSON || m.kind == Mark.Kind.PASSAGE;
		}
		for (Mark m : plan.coming)
		{
			asked |= m.kind == Mark.Kind.PERSON || m.kind == Mark.Kind.PASSAGE;
		}
		if (!asked)
		{
			return Collections.emptyList();
		}
		List<Near> out = new ArrayList<>();
		for (NPC n : people)
		{
			// The game only tells of people on the floor that the player is on.
			Spot at = where(n.getLocalLocation(), here.plane);
			if (at != null && at.distance(here) <= reach)
			{
				NPCComposition c = n.getTransformedComposition();
				out.add(new Near(n, n.getId(), c == null ? n.getId() : c.getId(), at));
			}
		}
		return out;
	}

	/** Where a place of the loaded area is on the normal map, also inside a private copy of an area. */
	private Spot where(LocalPoint at, int plane)
	{
		WorldView top = client.getTopLevelWorldView();
		// Only the world itself: what stands on a ship that sails has places of its own.
		if (at == null || top == null || at.getWorldView() != top.getId())
		{
			return null;
		}
		WorldPoint w = top.isInstance() ? WorldPoint.fromLocalInstance(client, at, plane) : WorldPoint.fromLocal(top, at.getX(), at.getY(), plane);
		return w == null ? null : new Spot(w.getX(), w.getY(), w.getPlane());
	}

	private void find(Mark m, Spot here, int reach, int most, List<Near> near, Set<Object> taken, Set<LocalPoint> tiles, List<Seen> out)
	{
		List<Seen> found = new ArrayList<>();
		switch (m.kind)
		{
			case PERSON:
				people(m, here, near, taken, found);
				break;
			case OBJECT:
				objects(m, here, reach, taken, found);
				break;
			case PASSAGE:
				objects(m, here, reach, taken, found);
				if (found.isEmpty())
				{
					crew(m, near, taken, found);
				}
				break;
			case ITEM:
				items(m, here, reach, taken, found);
				break;
			default:
				place(m, here, reach, tiles, found);
		}
		found.sort(Comparator.comparingInt(s -> s.far));
		for (int i = 0; i < found.size() && i < most; i++)
		{
			Seen s = found.get(i);
			if (s.place != null)
			{
				tiles.add(s.place);
			}
			else
			{
				taken.add(s.thing());
			}
			out.add(s);
		}
	}

	private void people(Mark m, Spot here, List<Near> near, Set<Object> taken, List<Seen> found)
	{
		for (Near p : near)
		{
			if (taken.contains(p.n) || p.in(plan.theirPeople))
			{
				continue;
			}
			boolean known = p.is(m) && (m.around <= 0 || m.spot == null || p.at.distance(m.spot) <= m.around);
			// By name only near the place: many people share a name such as "Guard".
			boolean named = !known && m.name != null && m.spot != null && m.name.equalsIgnoreCase(p.n.getName()) && p.at.distance(m.spot) <= Mark.AROUND_PERSON;
			if (known || named)
			{
				found.add(new Seen(m, p.n, null, null, null, null, p.at.distance(here)));
			}
		}
	}

	/**
	 * Who sails the boat, flies the glider or leads the way: Shortest Path gives the menu option with the person's name, and where to
	 * stand. Everybody of that name near that place counts, whatever number the game gives them: a crew has many, and one person has
	 * several over the course of a quest.
	 */
	private void crew(Mark m, List<Near> near, Set<Object> taken, List<Seen> found)
	{
		String words = m.name == null ? "" : m.name.toLowerCase(Locale.ENGLISH);
		for (Near p : near)
		{
			String name = p.n.getName();
			if (!taken.contains(p.n) && !p.in(plan.theirPeople) && named(words, name) && p.at.distance(m.spot) <= Mark.AROUND_CREW)
			{
				found.add(new Seen(m, p.n, null, null, null, null, p.at.distance(m.spot)));
			}
		}
	}

	/** "travel captain tobias" ends with the name "Captain Tobias", as whole words. */
	static boolean named(String words, String name)
	{
		if (name == null || name.isEmpty())
		{
			return false;
		}
		String n = name.toLowerCase(Locale.ENGLISH);
		return words.equals(n) || words.endsWith(" " + n);
	}

	private void objects(Mark m, Spot here, int reach, Set<Object> taken, List<Seen> found)
	{
		for (int id : m.ids)
		{
			for (Kept k : objects.getOrDefault(id, Collections.emptyList()))
			{
				if (k.plane != here.plane || k.far(here) > reach || taken.contains(k.o) || (m.spot != null && m.around > 0 && (k.plane != m.spot.plane || k.far(m.spot) > m.around)))
				{
					continue;
				}
				int shape = shape(k.o);
				if ((k.o.getId() != id && shape != id) || plan.theirObjects.contains(k.o.getId()) || plan.theirObjects.contains(shape) || found.stream().anyMatch(s -> s.object == k.o))
				{
					continue;
				}
				// Of two ladders the one where Shortest Path says to stand; of twenty rocks the ones nearest to the player.
				found.add(new Seen(m, null, k.o, null, null, null, m.kind == Mark.Kind.PASSAGE ? k.far(m.spot) : k.far(here)));
			}
		}
	}

	/** The number of the shape that an object has right now: a door that is open is another object than the same door closed. */
	private int shape(TileObject o)
	{
		if (shapes(o.getId()).length == 0)
		{
			return o.getId();
		}
		ObjectComposition c = client.getObjectDefinition(o.getId());
		ObjectComposition shape = c == null ? null : c.getImpostor();
		return shape == null ? -1 : shape.getId();
	}

	private void items(Mark m, Spot here, int reach, Set<Object> taken, List<Seen> found)
	{
		for (Map.Entry<Tile, List<TileItem>> e : lying.entrySet())
		{
			Tile t = e.getKey();
			Spot at = t.getItemLayer() == null ? null : where(t.getLocalLocation(), t.getPlane());
			if (at == null || at.plane != here.plane || at.distance(here) > reach)
			{
				continue;
			}
			for (TileItem i : e.getValue())
			{
				// What another player dropped or killed for is not ours to take.
				if (i != null && m.has(i.getId()) && i.getOwnership() != TileItem.OWNERSHIP_OTHER && !taken.contains(i))
				{
					found.add(new Seen(m, null, null, t.getItemLayer(), i, null, at.distance(here)));
				}
			}
		}
	}

	private void place(Mark m, Spot here, int reach, Set<LocalPoint> tiles, List<Seen> found)
	{
		WorldView view = client.getTopLevelWorldView();
		if (view == null || m.spot == null || m.spot.plane != here.plane || m.spot.distance(here) > reach)
		{
			return;
		}
		for (WorldPoint w : WorldPoint.toLocalInstance(view, new WorldPoint(m.spot.x, m.spot.y, m.spot.plane)))
		{
			LocalPoint p = LocalPoint.fromWorld(view, w);
			if (p != null && w.getPlane() == view.getPlane() && !tiles.contains(p))
			{
				found.add(new Seen(m, null, null, null, null, p, m.spot.distance(here)));
			}
		}
	}
}
