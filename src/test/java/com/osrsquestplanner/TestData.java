package com.osrsquestplanner;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** The real quest steps of the plugin, and small routes through them. */
class TestData
{
	static final Gson GSON = new Gson();
	static final Guide GUIDE = guide();

	private static Guide guide()
	{
		try (InputStream in = PlannerRoutePlugin.class.getResourceAsStream(Guide.FILE))
		{
			return Guide.read(GSON, new InputStreamReader(in, StandardCharsets.UTF_8));
		}
		catch (IOException e)
		{
			throw new IllegalStateException(e);
		}
	}

	/** visits: a quest and its steps, such as {"Rune Mysteries", "1"}; each its own stop, on foot. */
	static String text(String[]... visits)
	{
		StringBuilder b = new StringBuilder("{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":[");
		for (int i = 0; i < visits.length; i++)
		{
			b.append(i == 0 ? "" : ",").append("{\"n\":").append(i + 1).append(",\"place\":\"Place ").append(i + 1).append("\",\"at\":[3200,3200,0],\"visits\":[{\"quest\":\"")
				.append(visits[i][0]).append("\",\"steps\":\"").append(visits[i][1]).append("\"}]}");
		}
		return b.append("]}").toString();
	}

	static String[] visit(String quest, String steps)
	{
		return new String[]{quest, steps};
	}

	static Route route(String[]... visits)
	{
		return Route.of(RouteFile.parse(GSON, text(visits)), GUIDE);
	}

	/** Every step of every quest: far longer than any real route. */
	static String everything()
	{
		return text(GUIDE.quests().stream().map(q -> visit(q.name.replace("\"", ""), "1-" + q.steps())).collect(Collectors.toList()).toArray(new String[0][]));
	}

	/** A game that shows what the test says. */
	static class Game implements Facts
	{
		final Map<Integer, Integer> numbers = new HashMap<>();
		final Map<String, Integer> levels = new HashMap<>();
		final Map<Integer, Integer> bag = new HashMap<>();
		final Set<String> finished = new HashSet<>();
		Spot here;

		@Override
		public int varbit(int id)
		{
			return numbers.getOrDefault(-id, 0);
		}

		@Override
		public int varp(int id)
		{
			return numbers.getOrDefault(id, 0);
		}

		@Override
		public boolean finished(String id)
		{
			return finished.contains(id);
		}

		@Override
		public int carried(int[] ids)
		{
			int n = 0;
			for (int id : ids)
			{
				n += bag.getOrDefault(id, 0);
			}
			return n;
		}

		/** Null: not opened yet. */
		Map<Integer, Integer> bank;

		@Override
		public int owned(int[] ids)
		{
			int n = carried(ids);
			for (int id : ids)
			{
				n += bank == null ? 0 : bank.getOrDefault(id, 0);
			}
			return n;
		}

		@Override
		public boolean bankSeen()
		{
			return bank != null;
		}

		@Override
		public int level(String skill)
		{
			return levels.getOrDefault(skill, 1);
		}

		@Override
		public Spot here()
		{
			return here;
		}
	}
}
