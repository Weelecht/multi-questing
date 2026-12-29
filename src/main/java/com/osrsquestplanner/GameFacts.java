package com.osrsquestplanner;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/** What the game shows during one game tick. Use it on the client thread and make a new one for the next tick. */
class GameFacts implements Facts
{
	private final Client client;
	private final Bag bag;
	private final Map<String, QuestState> states = new HashMap<>();
	private final Spot here;

	GameFacts(Client client, Bag bag)
	{
		this.client = client;
		this.bag = bag;
		here = locate(client);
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
}
