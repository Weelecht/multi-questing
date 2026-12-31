package com.osrsquestplanner;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How many places of the pack each quest takes and gives back, step by step, and which things are tools that several quests use.
 * From room.json, which runelite/scripts/plugin-room.mjs writes from the planner's table (data/quest-room.json): the same numbers that
 * the planner orders the quests with. Nothing in it is invented: where the amount or what happens to a thing is not said, the entry is
 * marked as a lower bound. Without the file everything still works: then no place is known to be needed, and nothing is a tool.
 */
final class RoomTable
{
	static final String FILE = "room.json";
	static final String FORMAT = "osrs-quest-planner-room";
	static final RoomTable NONE = new RoomTable();

	/** Something that a step hands out, has picked up or made (places above 0), or that is used up or handed in there (below 0). */
	static final class Event
	{
		final int places;
		final String item;
		final int[] ids;
		/** The amount or what happens to it is not said: a lower bound. */
		final boolean least;
		/** One place however many. */
		final boolean stack;

		Event(int places, String item, int[] ids, boolean least, boolean stack)
		{
			this.places = places;
			this.item = item;
			this.ids = ids;
			this.least = least;
			this.stack = stack;
		}
	}

	static final class Quest
	{
		/** What the wiki's guide asks for in so many words: { first step, last step, places, 1 when a lower bound }. */
		final List<int[]> asks = new ArrayList<>();
		boolean least;
		final Map<Integer, List<Event>> steps = new HashMap<>();
	}

	private final Map<String, Quest> quests = new HashMap<>();
	/** From the number of an item to the kind of tool it is. */
	private final Map<Integer, String> tools = new HashMap<>();
	private final Map<Integer, String> toolNames = new HashMap<>();

	private RoomTable()
	{
	}

	/** The table that comes with the plugin, or an empty one. */
	static RoomTable load(Gson gson)
	{
		try (InputStream in = RoomTable.class.getResourceAsStream(FILE))
		{
			if (in == null)
			{
				return NONE;
			}
			try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				return read(gson, r);
			}
		}
		catch (Exception e)
		{
			return NONE;
		}
	}

	/** A table that cannot be read is an empty one: the rest of the plugin does not depend on it. */
	static RoomTable read(Gson gson, Reader in)
	{
		RoomTable t = new RoomTable();
		try
		{
			JsonObject all = gson.fromJson(in, JsonObject.class);
			if (all == null || !all.has("format") || !FORMAT.equals(all.get("format").getAsString()))
			{
				return NONE;
			}
			if (all.has("tools"))
			{
				for (JsonElement e : all.getAsJsonArray("tools"))
				{
					JsonObject o = e.getAsJsonObject();
					String kind = o.has("kind") ? o.get("kind").getAsString() : "tool";
					for (int id : ints(o.getAsJsonArray("ids")))
					{
						t.tools.putIfAbsent(id, kind);
						if (o.has("item"))
						{
							t.toolNames.putIfAbsent(id, o.get("item").getAsString());
						}
					}
				}
			}
			if (all.has("quests"))
			{
				for (Map.Entry<String, JsonElement> q : all.getAsJsonObject("quests").entrySet())
				{
					JsonObject o = q.getValue().getAsJsonObject();
					Quest quest = new Quest();
					if (o.has("asks"))
					{
						for (JsonElement e : o.getAsJsonArray("asks"))
						{
							int[] a = ints(e.getAsJsonArray());
							if (a.length >= 3)
							{
								quest.asks.add(new int[]{a[0], a[1], a[2], a.length > 3 ? a[3] : 0});
							}
						}
					}
					quest.least = o.has("least") && o.get("least").getAsBoolean();
					if (o.has("steps"))
					{
						for (Map.Entry<String, JsonElement> s : o.getAsJsonObject("steps").entrySet())
						{
							List<Event> events = new ArrayList<>();
							for (JsonElement e : s.getValue().getAsJsonArray())
							{
								JsonArray a = e.getAsJsonArray();
								events.add(new Event(a.get(0).getAsInt(), a.get(1).getAsString(), ints(a.get(2).getAsJsonArray()), a.size() > 3 && a.get(3).getAsInt() != 0, a.size() > 4 && a.get(4).getAsInt() != 0));
							}
							quest.steps.put(Integer.parseInt(s.getKey()), events);
						}
					}
					t.quests.put(q.getKey(), quest);
				}
			}
		}
		catch (RuntimeException e)
		{
			return NONE;
		}
		return t;
	}

	private static int[] ints(JsonArray a)
	{
		int[] out = new int[a == null ? 0 : a.size()];
		for (int i = 0; i < out.length; i++)
		{
			out[i] = a.get(i).getAsInt();
		}
		return out;
	}

	Quest quest(String name)
	{
		return quests.get(name);
	}

	List<Event> events(String quest, int step)
	{
		Quest q = quests.get(quest);
		List<Event> e = q == null ? null : q.steps.get(step);
		return e == null ? Collections.emptyList() : e;
	}

	/** The kind of tool this item is ("hammer", "worn", "tool"), or null when it is none. */
	String tool(int id)
	{
		return tools.get(id);
	}

	/** What the table calls a tool of this number ("Pickaxe" for any pickaxe), or null. */
	String toolName(int id)
	{
		return toolNames.get(id);
	}

	int size()
	{
		return quests.size();
	}
}
