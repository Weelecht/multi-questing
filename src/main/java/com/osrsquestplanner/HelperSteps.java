package com.osrsquestplanner;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.Reader;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * How Quest Helper picks the step it shows, and where each of its steps lies among ours (helper-steps.json, made by
 * runelite/scripts/helper-steps.mjs). The conditions and the order of the steps are from Quest Helper, (c) 2020 Zoinkwiz, BSD 2-Clause:
 * see licence-quest-helper.txt beside the file. Without the file the plugin works as before.
 */
class HelperSteps
{
	static final String FILE = "helper-steps.json";
	static final String FORMAT = "osrs-quest-planner-helper-steps";
	static final int VERSION = 1;
	/** How sure the first or last step of a place is: a sure partner of that step of ours, or only between sure partners. */
	static final int CERTAIN = 2;
	static final int RANGE = 1;

	String format;
	int version;
	String commit;
	String helperVersion;
	/** The quest steps it was made for: Guide.stamp. */
	String stamp;
	Map<String, Quest> quests;

	static class Quest
	{
		/** How many steps the helper has and a mark of their order: the developer client's word counts only for a helper built the same. */
		int[] walk;
		/** The step it starts from at each number of the quest; "" for a helper without a number. */
		Map<String, Integer> tops;
		/** For a step that chooses: { condition, step } in the order it tries them; condition -1: when nothing else holds. */
		Map<Integer, int[][]> picks;
		/** Steps that choose by rules we cannot follow: any step under them may be the one on screen. */
		int[] loose;
		/** A step inside a step that shows several things in turn: it stands for that step. */
		Map<Integer, Integer> inner;
		Cond[] conds;
		/** "number:step" -> { first step of ours, last, how sure the first is, how sure the last is }. */
		Map<String, int[]> place;

		boolean loose(int step)
		{
			if (loose != null)
			{
				for (int l : loose)
				{
					if (l == step)
					{
						return true;
					}
				}
			}
			return false;
		}

		/** Every step under this one that only shows something. */
		void leaves(int step, Set<Integer> out)
		{
			leaves(step, out, new HashSet<>());
		}

		private void leaves(int step, Set<Integer> out, Set<Integer> seen)
		{
			if (!seen.add(step))
			{
				return;
			}
			int[][] pick = picks == null ? null : picks.get(step);
			if (pick == null)
			{
				out.add(step);
				return;
			}
			for (int[] p : pick)
			{
				leaves(p[1], out, seen);
			}
		}

		/** The key of 'place' for the number the quest has now. */
		String key(Integer number)
		{
			return number != null && tops.containsKey(String.valueOf(number)) ? String.valueOf(number) : "";
		}

		/** The first step of ours the player can be at when Quest Helper shows this step, or 0 when that is not as sure as asked. */
		int first(String key, int step, int sure)
		{
			int[] p = place == null ? null : place.get(key + ":" + step);
			return p != null && p.length >= 4 && p[2] >= sure ? p[0] : 0;
		}

		private Boolean ordered;

		/** Whether Quest Helper has its steps in the order of ours, nearly always: of the steps with a sure partner at most one pair in ten the other way round. */
		boolean ordered()
		{
			if (ordered == null)
			{
				Map<Integer, Integer> sure = new java.util.TreeMap<>();
				if (place != null)
				{
					place.forEach((k, p) ->
					{
						if (p != null && p.length >= 4 && p[2] == CERTAIN && p[3] == CERTAIN && p[0] == p[1])
						{
							sure.put(Integer.parseInt(k.substring(k.indexOf(':') + 1)), p[0]);
						}
					});
				}
				Integer[] ours = sure.values().toArray(new Integer[0]);
				int good = 0;
				int bad = 0;
				for (int i = 0; i < ours.length; i++)
				{
					for (int j = i + 1; j < ours.length; j++)
					{
						good += ours[j] > ours[i] ? 1 : 0;
						bad += ours[j] < ours[i] ? 1 : 0;
					}
				}
				ordered = good > 0 && bad * 9 <= good;
			}
			return ordered;
		}

		/**
		 * Quest Helper showed the step that is ours at was, and now shows this other one: the step of ours the player is at least at, or 0
		 * when that does not say. Good enough to move on inside a part of a quest, not to end it.
		 */
		int left(String key, int was, int wasTheirs, int step)
		{
			int[] p = place == null || !ordered() ? null : place.get(key + ":" + step);
			if (p == null || p.length < 4)
			{
				return 0;
			}
			if (p[2] >= RANGE)
			{
				return p[0] > was ? p[0] : 0;
			}
			return p[3] >= RANGE && p[1] > was && step > wasTheirs ? was + 1 : 0;
		}

		/** The one step of ours that this step of Quest Helper stands for, or 0. */
		int only(String key, int step)
		{
			int[] p = place == null ? null : place.get(key + ":" + step);
			return p != null && p.length >= 4 && p[2] == CERTAIN && p[3] == CERTAIN && p[0] == p[1] ? p[0] : 0;
		}
	}

	/** One condition. Which fields count depends on t, as in forPlugin of runelite/scripts/helper-steps.mjs. */
	static class Cond
	{
		String t;
		int id;
		Integer bit;
		boolean on;
		String op;
		int[] vs;
		Integer shr;
		String ak;
		String bk;
		int bi;
		boolean in;
		int[][] z;
		int[] of;
		boolean once;
		int n;
		int[] ids;
		boolean worn;
		boolean notWorn;
		Integer wornQ;
		boolean bank;
		Integer or;
		Integer anim;
		String name;
		boolean notIn;
		boolean gameOnly;
		int[] at;
		int g;
		int c;
		Integer cc;
		boolean kids;
		int[] range;
		String[] text;
		String group;
		String key;
		String is;
		String first;
		boolean plain;
		String[] whenIs;
		boolean boost;
	}

	/** Null when the file cannot be used: then nothing is worked out, and nothing else changes. */
	static HelperSteps read(Gson gson, Reader in)
	{
		try
		{
			HelperSteps s = gson.fromJson(in, HelperSteps.class);
			return s != null && FORMAT.equals(s.format) && s.version == VERSION && s.quests != null ? s : null;
		}
		catch (JsonParseException e)
		{
			return null;
		}
	}

	Quest quest(String name)
	{
		Quest q = quests.get(name);
		return q == null || q.tops == null || q.conds == null ? null : q;
	}
}
