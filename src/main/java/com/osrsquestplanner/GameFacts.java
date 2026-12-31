package com.osrsquestplanner;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Scene;
import net.runelite.api.Skill;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.widgets.Widget;
import net.runelite.client.config.ConfigManager;

/** What the game shows during one game tick. Use it on the client thread and make a new one for the next tick. */
class GameFacts implements Facts
{
	private final Client client;
	private final Bag bag;
	private final Map<String, QuestState> states = new HashMap<>();
	private final Spot here;
	/** Knows where the game keeps the diaries; null where nobody asks about them. */
	private final AccountExport diaries;

	GameFacts(Client client, Bag bag)
	{
		this(client, bag, null);
	}

	GameFacts(Client client, Bag bag, AccountExport diaries)
	{
		this.client = client;
		this.bag = bag;
		this.diaries = diaries;
		here = locate(client);
	}

	@Override
	public Spells spells()
	{
		return bag.spells;
	}

	@Override
	public boolean diary(String id)
	{
		return diaries != null && id != null && diaries.diary(id);
	}

	/** The place on the normal map, also inside a private copy of an area or aboard a boat. */
	static Spot locate(Client client)
	{
		Player p = client.getLocalPlayer();
		if (p == null || p.getLocalLocation() == null)
		{
			return null;
		}
		LocalPoint at = p.getLocalLocation();
		WorldView top = client.getTopLevelWorldView();
		WorldView own = p.getWorldView();
		if (own != null && top != null && !own.isTopLevel())
		{
			WorldEntity boat = top.worldEntities().byIndex(own.getId());
			if (boat == null || boat.getLocalLocation() == null)
			{
				return null;
			}
			at = boat.getLocalLocation();
		}
		WorldPoint w = WorldPoint.fromLocalInstance(client, at);
		return w == null ? null : new Spot(w.getX(), w.getY(), w.getPlane());
	}

	/**
	 * Whether the player fights right now, as far as the game shows it: the health bar of the player is up, or the player has turned to a
	 * monster that has turned to the player. Only read. During a fight nothing of ours may draw the eye.
	 */
	boolean fighting()
	{
		Player p = client.getLocalPlayer();
		if (p == null)
		{
			return false;
		}
		if (p.getHealthScale() > 0)
		{
			return true;
		}
		Actor to = p.getInteracting();
		return to instanceof NPC && ((NPC) to).getCombatLevel() > 0 && to.getInteracting() == p;
	}

	@Override
	public int varbit(int id)
	{
		try
		{
			return client.getVarbitValue(id);
		}
		catch (IndexOutOfBoundsException e)
		{
			return 0; // a game update took it away
		}
	}

	@Override
	public int varp(int id)
	{
		try
		{
			return client.getVarpValue(id);
		}
		catch (IndexOutOfBoundsException e)
		{
			return 0;
		}
	}

	@Override
	public boolean finished(String id)
	{
		return state(id) == QuestState.FINISHED;
	}

	@Override
	public boolean started(String id)
	{
		return state(id) == QuestState.IN_PROGRESS;
	}

	@Override
	public boolean untouched(String id)
	{
		return state(id) == QuestState.NOT_STARTED;
	}

	/** The quest's state in the game's own quest list, or null for a quest this RuneLite does not know. */
	QuestState state(String id)
	{
		return states.computeIfAbsent(id, k ->
		{
			try
			{
				return Quest.valueOf(k).getState(client);
			}
			catch (IllegalArgumentException e)
			{
				return null;
			}
		});
	}

	@Override
	public int carried(int[] ids)
	{
		return bag.carried(ids);
	}

	@Override
	public int worn(int[] ids)
	{
		return bag.worn(ids);
	}

	@Override
	public int owned(int[] ids)
	{
		return bag.owned(ids);
	}

	@Override
	public boolean bankSeen()
	{
		return bag.bankSeen();
	}

	@Override
	public int level(String skill)
	{
		try
		{
			return client.getRealSkillLevel(Skill.valueOf(skill.toUpperCase(Locale.ENGLISH)));
		}
		catch (IllegalArgumentException e)
		{
			return 0;
		}
	}

	@Override
	public Spot here()
	{
		return here;
	}

	// What Quest Helper's conditions ask about, read the way Quest Helper's requirement classes read it ((c) 2020 Zoinkwiz, BSD 2-Clause,
	// see licence-quest-helper.txt). Everything here is RuneLite's own API; nothing reaches into Quest Helper.

	private ConfigManager settings;
	/** Things and items on the floor in view, found once in a tick and only when asked: ids, and for each its square (x, y, floor) and, for things, whether it is a game object. */
	private int[] thingIds;
	private int[] thingAt;
	private int things = -1;
	private int[] itemIds;
	private int[] itemAt;
	private int items;

	/** Where RuneLite keeps settings, for what Quest Helper notes there. Without it those notes count as not known. */
	void settings(ConfigManager manager)
	{
		settings = manager;
	}

	@Override
	public int carried(int[] ids, boolean wornOnly, boolean notWorn)
	{
		int worn = bag.worn(ids);
		return wornOnly ? worn : notWorn ? bag.carried(ids) - worn : bag.carried(ids);
	}

	/** True when the player stands in the world everybody sees, not on a boat: only then is the scene read as Quest Helper reads it. */
	private boolean plainView()
	{
		Player p = client.getLocalPlayer();
		WorldView top = client.getTopLevelWorldView();
		return p != null && top != null && p.getWorldView() == top && top.getScene() != null;
	}

	@Override
	public int[] npcs(int id, boolean base, String name, int[][] zones, Integer animation)
	{
		if (!plainView())
		{
			return null;
		}
		int found = 0;
		int inside = 0;
		for (NPC npc : client.getTopLevelWorldView().npcs())
		{
			if (npc == null || !(npc.getId() == id || (base && npc.getComposition() != null && npc.getComposition().getId() == id)))
			{
				continue;
			}
			if (name != null && !name.equals(npc.getName()))
			{
				continue;
			}
			found++;
			if (zones == null || npc.getLocalLocation() == null)
			{
				continue;
			}
			WorldPoint w = base ? WorldPoint.fromLocalInstance(client, npc.getLocalLocation(), npc.getWorldLocation().getPlane()) : WorldPoint.fromLocalInstance(client, npc.getLocalLocation());
			if (w != null && Reckon.inside(zones, w.getX(), w.getY(), w.getPlane()) && (animation == null || npc.getAnimation() == animation))
			{
				inside++;
			}
		}
		return new int[]{found, zones == null ? found : inside};
	}

	private static final int GAME = 1 << 30;
	private static final int SIDE = 1 << 14;

	private static int x(int at)
	{
		return at & (SIDE - 1);
	}

	private static int y(int at)
	{
		return at >> 14 & (SIDE - 1);
	}

	private static int plane(int at)
	{
		return at >> 28 & 3;
	}

	/** One pass over the squares in view on the player's floor. */
	private boolean scan()
	{
		if (things >= 0)
		{
			return true;
		}
		if (!plainView())
		{
			return false;
		}
		Scene scene = client.getTopLevelWorldView().getScene();
		Tile[][] tiles = scene.getTiles()[client.getTopLevelWorldView().getPlane()];
		thingIds = new int[2048];
		thingAt = new int[2048];
		itemIds = new int[64];
		itemAt = new int[64];
		int n = 0;
		items = 0;
		for (Tile[] row : tiles)
		{
			for (Tile tile : row)
			{
				if (tile == null)
				{
					continue;
				}
				WorldPoint w = WorldPoint.fromLocalInstance(client, tile.getLocalLocation());
				if (w == null || w.getX() < 0 || w.getX() >= SIDE || w.getY() < 0 || w.getY() >= SIDE)
				{
					continue;
				}
				int at = w.getX() | w.getY() << 14 | (w.getPlane() & 3) << 28;
				TileObject[] plain = {tile.getDecorativeObject(), tile.getGroundObject(), tile.getWallObject()};
				GameObject[] game = tile.getGameObjects();
				for (int k = 0; k < plain.length + (game == null ? 0 : game.length); k++)
				{
					TileObject o = k < plain.length ? plain[k] : game[k - plain.length];
					if (o == null)
					{
						continue;
					}
					if (n == thingIds.length)
					{
						thingIds = Arrays.copyOf(thingIds, n * 2);
						thingAt = Arrays.copyOf(thingAt, n * 2);
					}
					thingIds[n] = o.getId();
					thingAt[n++] = at | (k < plain.length ? 0 : GAME);
				}
				List<TileItem> lying = tile.getGroundItems();
				if (lying != null)
				{
					for (TileItem item : lying)
					{
						if (items == itemIds.length)
						{
							itemIds = Arrays.copyOf(itemIds, items * 2);
							itemAt = Arrays.copyOf(itemAt, items * 2);
						}
						itemIds[items] = item.getId();
						itemAt[items++] = at;
					}
				}
			}
		}
		things = n;
		return true;
	}

	private static boolean has(int[] ids, int id)
	{
		for (int i : ids)
		{
			if (i == id)
			{
				return true;
			}
		}
		return false;
	}

	@Override
	public Boolean object(int[] ids, int[][] zones, int within, boolean gameOnly)
	{
		Player me = client.getLocalPlayer();
		if (!scan() || me == null || me.getWorldLocation() == null)
		{
			return null;
		}
		boolean any = has(ids, -1);
		WorldPoint stand = me.getWorldLocation();
		for (int i = 0; i < things; i++)
		{
			if ((gameOnly && (thingAt[i] & GAME) == 0) || !(any || has(ids, thingIds[i])))
			{
				continue;
			}
			int x = x(thingAt[i]);
			int y = y(thingAt[i]);
			int plane = plane(thingAt[i]);
			if (zones != null && !Reckon.inside(zones, x, y, plane))
			{
				continue;
			}
			// The same measure as Quest Helper's: on another floor it counts as far away.
			if (within >= 0 && !(stand.getPlane() == plane && Math.max(Math.abs(stand.getX() - x), Math.abs(stand.getY() - y)) < within))
			{
				continue;
			}
			return true;
		}
		return false;
	}

	@Override
	public Boolean ground(int[] ids, int[] at)
	{
		if (!scan())
		{
			return null;
		}
		for (int i = 0; i < items; i++)
		{
			// In a private copy of an area Quest Helper finds the square by its floor too.
			if (has(ids, itemIds[i]) && (at == null || (x(itemAt[i]) == at[0] && y(itemAt[i]) == at[1] && (!client.isInInstancedRegion() || plane(itemAt[i]) == at[2]))))
			{
				return true;
			}
		}
		return false;
	}

	private Widget part(int group, int child, int inner)
	{
		Widget w = client.getWidget(group, child);
		return w == null || inner == -1 ? w : w.getChild(inner);
	}

	@Override
	public Boolean widgetText(int group, int child, int inner, boolean kids, int[] range, String[] texts)
	{
		Widget w = part(group, child, inner);
		if (w == null || w.isHidden())
		{
			return false;
		}
		String shown = w.getText() == null ? "" : client.macroExpand(w.getText());
		for (String text : texts)
		{
			if ((kids && inside(w, text, range, 0)) || shown.contains(text))
			{
				return true;
			}
		}
		return false;
	}

	private boolean inside(Widget parent, String text, int[] range, int depth)
	{
		Widget[] children = parent.getStaticChildren();
		if (children == null || children.length == 0 || depth > 8)
		{
			return false;
		}
		boolean all = range == null || range.length < 2 || range[0] == -1 || range[1] == -1;
		for (int i = all ? 0 : Math.max(0, range[0]); i < (all ? children.length : Math.min(children.length, range[1])); i++)
		{
			Widget now = children[i];
			if (now == null)
			{
				continue;
			}
			if (now.getNestedChildren() != null)
			{
				if (now.getText() != null && client.macroExpand(now.getText()).contains(text))
				{
					return true;
				}
			}
			else if (inside(now, text, range, depth + 1))
			{
				return true;
			}
		}
		return false;
	}

	@Override
	public int[] widget(int group, int child, int inner)
	{
		Widget w = part(group, child, inner);
		return w == null ? new int[0] : new int[]{w.getModelId(), w.getSpriteId()};
	}

	@Override
	public Boolean instance()
	{
		return client.isInInstancedRegion();
	}

	@Override
	public int freeSlots()
	{
		ItemContainer pack = client.getItemContainer(93);
		return pack == null ? -1 : 28 - pack.count();
	}

	@Override
	public String questState(String id)
	{
		QuestState s = state(id);
		return s == null ? null : s.name();
	}

	@Override
	public Optional<String> kept(String group, String key, boolean forAccount)
	{
		if (settings == null || (forAccount && settings.getRSProfileKey() == null))
		{
			return null;
		}
		return Optional.ofNullable(forAccount ? settings.getRSProfileConfiguration(group, key) : settings.getConfiguration(group, key));
	}
}
