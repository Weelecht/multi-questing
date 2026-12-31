package com.osrsquestplanner;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.EnumID;
import net.runelite.api.GameState;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.WorldType;
import net.runelite.api.WorldView;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.util.Text;

/**
 * What the quest planner needs to know about a character, as one line of text for the clipboard. The player asks for it with a button; it goes
 * nowhere else. The format is in docs/account-export.md of the planner. Use it on the client thread.
 */
class AccountExport
{
	private static final String FORMAT = "osrs-quest-planner/account";
	private static final int VERSION = 1;
	private static final String FILE = "diary-values.json";
	/** By the number that the game has for it. */
	private static final String[] TYPES = {"NORMAL", "IRONMAN", "ULTIMATE_IRONMAN", "HARDCORE_IRONMAN", "GROUP_IRONMAN", "HARDCORE_GROUP_IRONMAN", "UNRANKED_GROUP_IRONMAN"};
	/** These worlds have their own characters and banks. Members, free and PvP worlds share one. */
	private static final WorldType[] APART = {WorldType.HARDCORE_MAIN, WorldType.SEASONAL, WorldType.DEADMAN, WorldType.NOSAVE_MODE, WorldType.BETA_WORLD, WorldType.QUEST_SPEEDRUNNING, WorldType.PVP_ARENA, WorldType.TOURNAMENT_WORLD, WorldType.FRESH_START_WORLD};
	/** The game fills in quests and items just after the login. */
	private static final int SETTLED = 3;
	/** From here on in Fairytale II the fairies let you use their rings. */
	private static final int FAIRY_RINGS = 40;
	private static final int COLLECTED = 2;
	/** The rooms that player-owned houses are copied from: the map squares that RuneLite's Discord plugin has for them (7534 to 8303). */
	private static final int HOUSE_WEST = 29 * 64;
	private static final int HOUSE_EAST = 33 * 64;
	private static final int HOUSE_SOUTH = 110 * 64;
	private static final int HOUSE_NORTH = 112 * 64;

	/** Whether this is the part of the map that the player's own house is made from. */
	static boolean house(int x, int y)
	{
		return x >= HOUSE_WEST && x < HOUSE_EAST && y >= HOUSE_SOUTH && y < HOUSE_NORTH;
	}
	private static final char HARD_SPACE = 160;
	private static final int[] POUCH_RUNES = {VarbitID.RUNE_POUCH_TYPE_1, VarbitID.RUNE_POUCH_TYPE_2, VarbitID.RUNE_POUCH_TYPE_3, VarbitID.RUNE_POUCH_TYPE_4, VarbitID.RUNE_POUCH_TYPE_5, VarbitID.RUNE_POUCH_TYPE_6};
	private static final int[] POUCH_AMOUNTS = {VarbitID.RUNE_POUCH_QUANTITY_1, VarbitID.RUNE_POUCH_QUANTITY_2, VarbitID.RUNE_POUCH_QUANTITY_3, VarbitID.RUNE_POUCH_QUANTITY_4, VarbitID.RUNE_POUCH_QUANTITY_5, VarbitID.RUNE_POUCH_QUANTITY_6};

	/** Where the game keeps the diaries. */
	private static class Diaries
	{
		private Map<String, JsonElement> tasks;
		private Map<String, Integer> claimed;
	}

	/** The text, and how much is in it: only these numbers go to the log. */
	static class Copy
	{
		final String text;
		final int quests;
		final int skills;
		final int diaryTasks;
		/** -1 without a bank. */
		final int bank;

		private Copy(String text, int quests, int skills, int diaryTasks, int bank)
		{
			this.text = text;
			this.quests = quests;
			this.skills = skills;
			this.diaryTasks = diaryTasks;
			this.bank = bank;
		}
	}

	private final Client client;
	private final Gson gson;
	private Diaries diaries;

	@Inject
	private AccountExport(Client client, Gson gson)
	{
		this.client = client;
		this.gson = gson;
	}

	/** What the player has to do before the account can be read, or null when it can be. ticks: how long the player is in the game. */
	String wait(int ticks)
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return "Log in to the game first, then press Copy my account again.";
		}
		Player me = client.getLocalPlayer();
		// Every character has some Hitpoints experience.
		if (ticks < SETTLED || me == null || me.getName() == null || me.getName().isEmpty() || client.getSkillExperience(Skill.HITPOINTS) <= 0)
		{
			return "The game is still loading your character. Press Copy my account again in a few seconds.";
		}
		return null;
	}

	/** Which character and which kind of world this is: a bank belongs to one of these. Only to compare: never shown, and saved only as a check number. */
	String owner()
	{
		StringBuilder b = new StringBuilder().append(client.getAccountHash());
		for (WorldType t : APART)
		{
			b.append(client.getWorldType().contains(t) ? " 1" : " 0");
		}
		return b.toString();
	}

	/**
	 * bank: what was in it when the player last opened it, with normal items only, or null.
	 * items: turns the content of a container into normal items and amounts.
	 * places: by quest in progress { every step before this one is done, how many steps the quest has here }, see Behind.places.
	 */
	Copy make(Guide guide, Map<Integer, Integer> bank, Instant bankAt, Function<ItemContainer, Map<Integer, Integer>> items, Map<String, int[]> places, Instant now)
	{
		JsonObject out = new JsonObject();
		out.addProperty("format", FORMAT);
		out.addProperty("version", VERSION);
		out.addProperty("exportedAt", now.toString());
		out.add("account", account());
		out.add("position", position());
		JsonObject skills = new JsonObject();
		for (Skill s : Skill.values())
		{
			JsonObject one = new JsonObject();
			one.addProperty("level", client.getRealSkillLevel(s));
			one.addProperty("xp", client.getSkillExperience(s));
			skills.add(s.name(), one);
		}
		out.add("skills", skills);
		out.addProperty("questPoints", varp(VarPlayerID.QP));
		JsonObject quests = quests();
		out.add("quests", quests);
		out.add("questProgress", progress(guide, quests));
		out.add("questSigns", signs(guide, quests));
		JsonObject at = new JsonObject();
		places.forEach((id, p) ->
		{
			JsonArray two = new JsonArray();
			two.add(p[0]);
			two.add(p[1]);
			at.add(id, two);
		});
		out.add("questPlaces", at);
		JsonObject tasks = new JsonObject();
		JsonObject claimed = new JsonObject();
		diaries(tasks, claimed);
		JsonObject both = new JsonObject();
		both.add("tasks", tasks);
		both.add("claimed", claimed);
		out.add("diaries", both);

		JsonObject things = new JsonObject();
		if (bank == null)
		{
			things.add("bank", JsonNull.INSTANCE);
		}
		else
		{
			JsonObject b = new JsonObject();
			b.addProperty("seenAt", bankAt.toString());
			b.add("items", list(bank));
			things.add("bank", b);
		}
		things.add("inventory", container(InventoryID.INV, items));
		things.add("equipment", container(InventoryID.WORN, items));
		JsonObject other = new JsonObject();
		Map<Integer, Integer> pouch = runePouch();
		if (!pouch.isEmpty())
		{
			other.add("Rune pouch", list(pouch));
		}
		things.add("other", other);
		out.add("items", things);

		JsonObject vars = new JsonObject();
		vars.addProperty("fairyRings", varbit(VarbitID.FAIRY2_QUEENCURE_QUEST) >= FAIRY_RINGS);
		vars.addProperty("combatAchievementsEasy", varbit(VarbitID.CA_TIER_STATUS_EASY) == COLLECTED);
		out.add("vars", vars);
		// toString and not Gson: Gson leaves out what is null, and here null has a meaning.
		return new Copy(out.toString(), quests.size(), skills.size(), tasks.size(), bank == null ? -1 : bank.size());
	}

	/** Where the character stands on the normal map, also inside a private copy of an area. Null when it cannot be told. */
	private JsonElement position()
	{
		Spot at = GameFacts.locate(client);
		if (at == null)
		{
			return JsonNull.INSTANCE;
		}
		WorldView own = client.getLocalPlayer().getWorldView();
		boolean aboard = own != null && !own.isTopLevel();
		// Every house is a copy of the same rooms, far from where its portal is.
		boolean house = house(at.x, at.y);
		JsonObject p = new JsonObject();
		p.addProperty("x", at.x);
		p.addProperty("y", at.y);
		p.addProperty("plane", at.plane);
		p.addProperty("exact", !aboard && !house);
		return p;
	}

	private JsonObject account()
	{
		JsonObject a = new JsonObject();
		a.addProperty("name", Text.removeTags(client.getLocalPlayer().getName()).replace(HARD_SPACE, ' ').trim());
		int type = varbit(VarbitID.IRONMAN);
		a.addProperty("type", type >= 0 && type < TYPES.length ? TYPES[type] : null);
		a.addProperty("members", client.getWorldType().contains(WorldType.MEMBERS) || varp(VarPlayerID.ACCOUNT_CREDIT) > 0);
		JsonArray world = new JsonArray();
		client.getWorldType().stream().sorted().forEach(t -> world.add(t.name()));
		a.add("worldTypes", world);
		a.addProperty("hardcoreWorld", client.getWorldType().contains(WorldType.HARDCORE_MAIN));
		return a;
	}

	private JsonObject quests()
	{
		JsonObject out = new JsonObject();
		for (Quest q : Quest.values())
		{
			try
			{
				out.addProperty(q.name(), q.getState(client).name());
			}
			catch (RuntimeException e)
			{
				// Not in this version of the game: left out, which means not known.
			}
		}
		return out;
	}

	private JsonObject progress(Guide guide, JsonObject quests)
	{
		JsonObject out = new JsonObject();
		for (Guide.Quest q : guide.quests())
		{
			if (q.id != null && quests.has(q.id) && QuestState.IN_PROGRESS.name().equals(quests.get(q.id).getAsString()) && (q.varbit != null || q.varp != null))
			{
				out.addProperty(q.id, q.varbit != null ? varbit(q.varbit) : varp(q.varp));
			}
		}
		return out;
	}

	/**
	 * For quests in progress: the further numbers that tell where the player is inside a stage of the quest's own number (the tests in
	 * guide.json, see QuestProgress). As "varbit" and "varp", each a list of id and value.
	 */
	private JsonObject signs(Guide guide, JsonObject quests)
	{
		Map<Integer, Integer> varbits = new TreeMap<>();
		Map<Integer, Integer> varps = new TreeMap<>();
		for (Guide.Quest q : guide.quests())
		{
			if (q.id == null || !quests.has(q.id) || !QuestState.IN_PROGRESS.name().equals(quests.get(q.id).getAsString()))
			{
				continue;
			}
			for (Guide.Step s : q.all())
			{
				for (java.util.List<Guide.Test> all : QuestProgress.proofs(s))
				{
					for (Guide.Test t : all == null ? java.util.Collections.<Guide.Test>emptyList() : all)
					{
						if (t != null && t.b != null)
						{
							varbits.put(t.b, varbit(t.b));
						}
						else if (t != null && t.p != null)
						{
							varps.put(t.p, varp(t.p));
						}
					}
				}
			}
		}
		JsonObject out = new JsonObject();
		JsonObject b = new JsonObject();
		JsonObject p = new JsonObject();
		varbits.forEach((id, value) -> b.addProperty(String.valueOf(id), value));
		varps.forEach((id, value) -> p.addProperty(String.valueOf(id), value));
		out.add("varbit", b);
		out.add("varp", p);
		return out;
	}

	private void diaries(JsonObject tasks, JsonObject claimed)
	{
		Diaries d = read();
		d.tasks.forEach((id, where) ->
		{
			tasks.addProperty(id, marked(where));
		});
		d.claimed.forEach((tier, id) -> claimed.addProperty(tier, varbit(id) == 1));
	}

	/** One task: a bit of a varp, or a varbit that counts. A task that counts is done only when the game's number is past the count. */
	private boolean marked(JsonElement where)
	{
		if (where.isJsonArray())
		{
			return (varp(where.getAsJsonArray().get(0).getAsInt()) >>> where.getAsJsonArray().get(1).getAsInt() & 1) == 1;
		}
		return varbit(where.getAsJsonObject().get("varbit").getAsInt()) > where.getAsJsonObject().get("over").getAsInt();
	}

	/** Where the game keeps the mark of this diary task, or of the reward of this tier: a varbit as minus its id, a varp as its id, 0 for a name that is not in the list. */
	int diaryNumber(String id)
	{
		Diaries d = read();
		JsonElement where = d.tasks == null ? null : d.tasks.get(id);
		if (where != null)
		{
			return where.isJsonArray() ? where.getAsJsonArray().get(0).getAsInt() : -where.getAsJsonObject().get("varbit").getAsInt();
		}
		Integer reward = d.claimed == null ? null : d.claimed.get(id);
		return reward == null ? 0 : -reward;
	}

	/**
	 * While a route is followed: whether the game marks this diary task as done, or, for the name of a tier, its reward as collected.
	 * False for a name that is not in the plugin's list. Client thread.
	 */
	boolean diary(String id)
	{
		Diaries d = read();
		JsonElement where = d.tasks == null ? null : d.tasks.get(id);
		if (where != null)
		{
			return marked(where);
		}
		Integer reward = d.claimed == null ? null : d.claimed.get(id);
		return reward != null && varbit(reward) == 1;
	}

	private Diaries read()
	{
		if (diaries == null)
		{
			try (InputStream in = AccountExport.class.getResourceAsStream(FILE))
			{
				if (in == null)
				{
					throw new IllegalStateException("A file is missing from the plugin. Build the plugin again.");
				}
				diaries = gson.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Diaries.class);
			}
			catch (IOException | JsonParseException e)
			{
				throw new IllegalStateException("A file in the plugin is damaged. Build the plugin again.", e);
			}
		}
		return diaries;
	}

	/** The runes that the pouch holds, wherever the pouch is. */
	private Map<Integer, Integer> runePouch()
	{
		Map<Integer, Integer> out = new TreeMap<>();
		EnumComposition runes = client.getEnum(EnumID.RUNEPOUCH_RUNE);
		for (int i = 0; runes != null && i < POUCH_RUNES.length; i++)
		{
			int kind = varbit(POUCH_RUNES[i]);
			int id = kind > 0 ? runes.getIntValue(kind) : 0;
			int amount = varbit(POUCH_AMOUNTS[i]);
			if (id > 0 && amount > 0)
			{
				out.merge(id, amount, Bag::plus);
			}
		}
		return out;
	}

	/** null when the game has not sent it. */
	private JsonElement container(int id, Function<ItemContainer, Map<Integer, Integer>> items)
	{
		ItemContainer c = client.getItemContainer(id);
		return c == null ? JsonNull.INSTANCE : list(items.apply(c));
	}

	private static JsonArray list(Map<Integer, Integer> items)
	{
		JsonArray out = new JsonArray();
		new TreeMap<>(items).forEach((id, amount) ->
		{
			JsonArray one = new JsonArray();
			one.add(id);
			one.add(amount);
			out.add(one);
		});
		return out;
	}

	private int varbit(int id)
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

	private int varp(int id)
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
}
