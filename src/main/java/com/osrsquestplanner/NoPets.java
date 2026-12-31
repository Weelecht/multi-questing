package com.osrsquestplanner;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;

/** Where a quest refuses a pet, such as a cat: no-pets.json, made by runelite/scripts/plugin-guide.mjs. It is only said to a player who has one with them. */
class NoPets
{
	static final String FILE = "no-pets.json";
	/** So many steps ahead in this part of a quest: soon enough to go to a bank, and no long nagging for who raises a kitten. */
	private static final int AHEAD = 8;

	private static class Row
	{
		String quest;
		int from;
		int to;
		/** Refused in the pack as well. */
		boolean pack;
		String words;
	}

	private List<Row> rows = java.util.Collections.emptyList();
	private List<String> follows = java.util.Collections.emptyList();

	static NoPets read(Gson gson)
	{
		try (InputStream in = NoPets.class.getResourceAsStream(FILE))
		{
			return gson.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), NoPets.class);
		}
		catch (IOException e)
		{
			throw new IllegalStateException(e);
		}
	}

	/** Whether one of these names is a pet that can follow somebody. */
	boolean any(Collection<String> items)
	{
		return items.stream().anyMatch(follows::contains);
	}

	/** What to say now, or null. behind: a pet follows the player; pack: one is in the pack. */
	String say(Tracker t, boolean behind, boolean pack)
	{
		int at = t.targetAt();
		if ((!behind && !pack) || at >= t.route.lines.size() || t.route.lines.get(at).kind != Line.Kind.STEP)
		{
			return null;
		}
		int end = Math.min(t.route.endOfRun(at), at + AHEAD);
		for (int i = at; i < end; i++)
		{
			Line l = t.route.lines.get(i);
			for (Row r : rows)
			{
				if (l.step != null && l.quest != null && r.quest.equals(l.quest.name) && l.step.n >= r.from && l.step.n <= r.to && (behind || r.pack))
				{
					return r.words;
				}
			}
		}
		return null;
	}
}
