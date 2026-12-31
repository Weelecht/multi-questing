package com.osrsquestplanner;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import lombok.extern.slf4j.Slf4j;

/**
 * Which task of an achievement diary Quest Helper shows. Its helper for a diary goes through the tasks in a fixed order of its own and
 * leads to the first one that the game does not mark as done, whatever the player came for. With that order and the game's marks we
 * know which task that is, and so whether Quest Helper can lead to the task that the route is at.
 *
 * The order is in diary-order.json, read from the source of Quest Helper (BSD 2-Clause, see licence-quest-helper.txt) by
 * runelite/scripts/quest-helper.mjs --diaries.
 */
@Slf4j
final class DiaryOrder
{
	static final String FILE = "diary-order.json";

	/** What the plan knows of the diaries. */
	interface Marks
	{
		/** The task that this line of the route is, by its id such as "KE1". Null when that is not known. */
		String task(Line l);

		/** Whether the game marks this task as done. */
		boolean done(String task, Facts facts);
	}

	/** Nothing is known. Then no task is taken for the one that Quest Helper shows, and every task of a diary stays ours. */
	static final Marks UNKNOWN = new Marks()
	{
		@Override
		public String task(Line l)
		{
			return null;
		}

		@Override
		public boolean done(String task, Facts facts)
		{
			return false;
		}
	};

	/** What the plan reads: the task of a line as the route names it, and the game's own mark for a task. */
	static final Marks GAME = new Marks()
	{
		@Override
		public String task(Line l)
		{
			return l.task;
		}

		@Override
		public boolean done(String task, Facts facts)
		{
			return facts.diary(task);
		}
	};

	static final DiaryOrder NONE = new DiaryOrder();

	/** The tasks of each diary in Quest Helper's order: "Karamja Easy" to "KE4", "KE1" and so on. */
	private Map<String, List<String>> tiers = Collections.emptyMap();
	private transient Map<String, String> tierOf = Collections.emptyMap();

	private DiaryOrder()
	{
	}

	/** @throws IllegalStateException when the text is not such a list */
	static DiaryOrder read(Gson gson, Reader in)
	{
		DiaryOrder d;
		try
		{
			d = gson.fromJson(in, DiaryOrder.class);
		}
		catch (JsonParseException e)
		{
			throw new IllegalStateException("The order of the diary tasks cannot be read.", e);
		}
		if (d == null || d.tiers == null)
		{
			throw new IllegalStateException("The order of the diary tasks is empty.");
		}
		d.tierOf = new HashMap<>();
		d.tiers.forEach((tier, tasks) -> tasks.forEach(t -> d.tierOf.put(t, tier)));
		return d;
	}

	/** The list inside the plugin. Without it nothing is known, and every task of a diary stays ours. */
	static DiaryOrder load(Gson gson)
	{
		try (InputStream in = DiaryOrder.class.getResourceAsStream(FILE))
		{
			if (in != null)
			{
				return read(gson, new InputStreamReader(in, StandardCharsets.UTF_8));
			}
			log.warn("{} is missing from the plugin: the tasks of a diary keep our own marks", FILE);
		}
		catch (IOException | IllegalStateException e)
		{
			log.warn("could not read {}: the tasks of a diary keep our own marks", FILE, e);
		}
		return NONE;
	}

	/** The diary of a task, such as "Karamja Easy", or null for a task that is not in the list. */
	String tier(String task)
	{
		return task == null ? null : tierOf.get(task);
	}

	/** The tasks of a diary in Quest Helper's order; empty for a name that is not in the list. */
	List<String> tasks(String tier)
	{
		return tiers.getOrDefault(tier, Collections.emptyList());
	}

	/**
	 * The task that Quest Helper shows when the diary of this task is open there: the first in its order that is not done. Null when all
	 * of them are done, or for a task that is not in the list.
	 */
	String shown(String task, Predicate<String> done)
	{
		for (String t : tasks(tier(task)))
		{
			if (!done.test(t))
			{
				return t;
			}
		}
		return null;
	}
}
