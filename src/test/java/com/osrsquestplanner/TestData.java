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
			Guide g = Guide.read(GSON, new InputStreamReader(in, StandardCharsets.UTF_8));
			try (InputStream more = PlannerRoutePlugin.class.getResourceAsStream(Guide.MONSTERS))
			{
				if (more != null)
				{
					g.readMonsters(GSON, new InputStreamReader(more, StandardCharsets.UTF_8));
				}
			}
			return g;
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

	/**
	 * The words of the box for this, one line of the box on each line, as StepOverlay draws them. Without the transport part, which is
	 * about the way and not about the step. PluginTest checks that the box really says this.
	 */
	static String box(Shown s, boolean bankSeen)
	{
		if (s == null)
		{
			return "";
		}
		java.util.List<String> out = new java.util.ArrayList<>();
		out.add(s.number + ": " + s.title);
		out.add("of " + s.stops);
		out.add(s.place);
		if (s.toSwitch.said != null)
		{
			out.add(s.toSwitch.said);
		}
		if (s.close != null)
		{
			out.add(Shown.CLOSE + s.close);
			out.add(Shown.CLOSE_HOW);
		}
		if (s.lead.paused)
		{
			out.add(Shown.PAUSED);
			out.add(Shown.GO_ON);
		}
		else if (s.lead.chosen != null && s.toSwitch.quest != null)
		{
			out.add(Shown.LOOKS + s.lead.chosen + ".");
			out.add(Shown.RETURN);
		}
		if (s.until != null)
		{
			if (s.lead.open != null)
			{
				out.add(Shown.OPEN + s.lead.open);
				out.add(s.openHow());
			}
			else if (s.lead.quest != null && s.lead.chosen == null)
			{
				out.add(Shown.HELPER + s.lead.quest);
			}
			out.add("Until: " + Shown.cut(s.until, StepOverlay.LONGEST_UNTIL));
			if (s.lead.probablyOver)
			{
				out.add(StepOverlay.PROBABLY);
			}
		}
		else
		{
			out.add(Shown.cut(s.text, StepOverlay.LONGEST_TEXT));
			if (s.helperLine() != null)
			{
				out.add(s.helperLine());
				if (s.lead.open != null)
				{
					out.add(s.openHow());
				}
			}
			else if (s.ours() && s.lead.quest != null && s.line.diary)
			{
				out.add("Also in Quest Helper, under " + s.lead.quest + ". It may show another task first.");
			}
			if (s.inBank())
			{
				out.add("You have this in your bank. No need to get it.");
			}
		}
		s.gathered.forEach(c -> out.add(c.words()));
		// What the coming lines need that is not with the player: see Needs.
		BankLines.box(s).forEach(x -> out.add(x.text));
		ItemLines.box(s).forEach(x -> out.add(x.text));
		if (!s.foes.isEmpty() || s.fight)
		{
			out.add(s.foes.isEmpty() ? (s.until != null ? "A fight in this part." : "This step is a fight.") : s.until != null ? "Monsters in this part" : "Monsters");
			s.foes.stream().limit(StepOverlay.MOST_FOES).forEach(f -> out.add(f.name + (f.must ? "" : " (no need to kill)") + (f.level > 0 ? " level " + f.level : "")));
			if (s.foes.size() > StepOverlay.MOST_FOES)
			{
				out.add("and " + (s.foes.size() - StepOverlay.MOST_FOES) + " more, see the side panel");
			}
		}
		if (s.check != null)
		{
			out.add("Check first " + s.check);
		}
		if (s.about != null && !s.lead.helper && s.until == null)
		{
			out.add(s.about);
		}
		if (s.way != null && !s.lead.helper && s.until == null)
		{
			out.add(s.way);
		}
		if (!s.needs.isEmpty())
		{
			out.add(s.itemsHeading());
			s.needs.stream().limit(StepOverlay.MOST_ITEMS).forEach(n -> out.add(n.label() + " " + n.state(bankSeen)));
			if (s.needs.size() > StepOverlay.MOST_ITEMS)
			{
				out.add("and " + (s.needs.size() - StepOverlay.MOST_ITEMS) + " more, see the side panel");
			}
		}
		int answers = s.lead.helper || s.until != null ? 0 : s.answers.size();
		s.answers.stream().limit(Math.min(StepOverlay.MOST_ANSWERS, answers)).forEach(a -> out.add("Answer " + a));
		if (answers > StepOverlay.MOST_ANSWERS)
		{
			out.add("and more answers, see the side panel");
		}
		Next n = s.next;
		if (n != null && n.danger)
		{
			out.add(n.fight ? "Next: a fight" : "Next: monsters around");
			if (n.way != null)
			{
				out.add(n.way + ", then:");
			}
			if (!n.action.isEmpty())
			{
				out.add(n.action);
			}
			if (n.foes != null)
			{
				out.add(n.foes);
			}
		}
		else if (n != null)
		{
			out.add("Next: " + n.action);
		}
		if (n != null && n.items() != null)
		{
			out.add((n.stop ? "Bring next: " : "Needs: ") + n.items());
		}
		return String.join("\n", out);
	}

	/** A game that shows what the test says. */
	static class Game implements Facts
	{
		final Map<Integer, Integer> numbers = new HashMap<>();
		final Map<String, Integer> levels = new HashMap<>();
		final Map<Integer, Integer> bag = new HashMap<>();
		final Set<String> finished = new HashSet<>();
		/** Quests that the game lists as begun. Everything else that is not finished counts as not begun. */
		final Set<String> started = new HashSet<>();
		/** Diary tasks that the game marks as done, and tiers whose reward is collected. */
		final Set<String> diaries = new HashSet<>();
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
		public boolean started(String id)
		{
			return started.contains(id) && !finished.contains(id);
		}

		@Override
		public boolean untouched(String id)
		{
			return !started.contains(id) && !finished.contains(id);
		}

		@Override
		public boolean diary(String id)
		{
			return diaries.contains(id);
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

		/** What of the bag is worn or held in the hand. */
		final Set<Integer> worn = new HashSet<>();

		@Override
		public int worn(int[] ids)
		{
			int n = 0;
			for (int id : ids)
			{
				n += worn.contains(id) ? bag.getOrDefault(id, 0) : 0;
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
