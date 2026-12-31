package com.osrsquestplanner;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;

/**
 * A stand-in for the game that can answer what Quest Helper's conditions ask: a state from helper-model.json, made by
 * runelite/scripts/helper-steps.mjs --model, read the same way as gameOf in runelite/scripts/lib/helper-model.mjs. Without a state it is
 * the plain game of the other tests.
 */
class ModelGame extends TestData.Game
{
	static class State
	{
		Map<Integer, Integer> vb;
		Map<Integer, Integer> vp;
		int[] at;
		Map<Integer, Integer> bag;
		Map<Integer, Integer> worn;
		int[][] npcs;
		int[][] objs;
		int[][] ground;
		String[] texts;
		Map<String, int[]> widgets;
		boolean instance;
		Integer free;
		Map<String, Integer> levels;
		Map<String, String> kept;
	}

	/** The game after one step of ours: the quest's number, the step Quest Helper then shows, and what Reckon must make of it. */
	static class After
	{
		Integer number;
		int step = -1;
		State state;
		int[] proven;
		int[] shown;
		int[] hangs;
		/** Why there is no state: the next step has no sure partner in Quest Helper (unsure), or no state was found (number, unsolved). */
		String why;
	}

	static class Model
	{
		String stamp;
		Map<String, Map<Integer, After>> quests;

		After after(String quest, int step)
		{
			Map<Integer, After> q = quests.get(quest);
			return q == null ? null : q.get(step);
		}
	}

	static final HelperSteps STEPS;
	static final Model MODEL;

	static
	{
		try (Reader steps = new InputStreamReader(HelperSteps.class.getResourceAsStream(HelperSteps.FILE), StandardCharsets.UTF_8);
			Reader model = new InputStreamReader(ModelGame.class.getResourceAsStream("helper-model.json"), StandardCharsets.UTF_8))
		{
			STEPS = HelperSteps.read(TestData.GSON, steps);
			MODEL = TestData.GSON.fromJson(model, Model.class);
		}
		catch (java.io.IOException e)
		{
			throw new IllegalStateException(e);
		}
	}

	State state;

	private static int of(Map<Integer, Integer> m, int[] ids)
	{
		int n = 0;
		for (int id : ids)
		{
			n += m == null ? 0 : m.getOrDefault(id, 0);
		}
		return n;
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
	public int varbit(int id)
	{
		return state != null && state.vb != null && state.vb.containsKey(id) ? state.vb.get(id) : super.varbit(id);
	}

	@Override
	public int varp(int id)
	{
		return state != null && state.vp != null && state.vp.containsKey(id) ? state.vp.get(id) : super.varp(id);
	}

	@Override
	public Spot here()
	{
		return state != null && state.at != null ? new Spot(state.at[0], state.at[1], state.at[2]) : super.here();
	}

	@Override
	public int carried(int[] ids)
	{
		return state == null ? super.carried(ids) : of(state.bag, ids) + of(state.worn, ids);
	}

	@Override
	public int carried(int[] ids, boolean wornOnly, boolean notWorn)
	{
		return state == null ? -1 : (wornOnly ? 0 : of(state.bag, ids)) + (notWorn ? 0 : of(state.worn, ids));
	}

	@Override
	public int level(String skill)
	{
		return state != null && state.levels != null && state.levels.containsKey(skill) ? state.levels.get(skill) : super.level(skill);
	}

	@Override
	public int[] npcs(int id, boolean base, String name, int[][] zones, Integer animation)
	{
		if (state == null)
		{
			return null;
		}
		int found = 0;
		int inside = 0;
		for (int[] n : state.npcs == null ? new int[0][] : state.npcs)
		{
			if (n[0] == id)
			{
				found++;
				inside += zones == null || (Reckon.inside(zones, n[1], n[2], n[3]) && (animation == null || n[4] == animation)) ? 1 : 0;
			}
		}
		return new int[]{found, inside};
	}

	@Override
	public Boolean object(int[] ids, int[][] zones, int within, boolean gameOnly)
	{
		if (state == null || state.at == null)
		{
			return null;
		}
		for (int[] o : state.objs == null ? new int[0][] : state.objs)
		{
			if ((has(ids, -1) || has(ids, o[0])) && o[3] == state.at[2] && (zones == null || Reckon.inside(zones, o[1], o[2], o[3]))
				&& (within < 0 || Math.max(Math.abs(o[1] - state.at[0]), Math.abs(o[2] - state.at[1])) < within))
			{
				return true;
			}
		}
		return false;
	}

	@Override
	public Boolean ground(int[] ids, int[] at)
	{
		if (state == null || state.at == null)
		{
			return null;
		}
		for (int[] o : state.ground == null ? new int[0][] : state.ground)
		{
			if (has(ids, o[0]) && o[3] == state.at[2] && (at == null || (o[1] == at[0] && o[2] == at[1])))
			{
				return true;
			}
		}
		return false;
	}

	@Override
	public Boolean widgetText(int group, int child, int inner, boolean kids, int[] range, String[] texts)
	{
		if (state == null)
		{
			return null;
		}
		String mark = group + ":" + child + ":" + inner + ":" + texts[0];
		for (String t : state.texts == null ? new String[0] : state.texts)
		{
			if (t.equals(mark))
			{
				return true;
			}
		}
		return false;
	}

	@Override
	public int[] widget(int group, int child, int inner)
	{
		if (state == null)
		{
			return null;
		}
		int[] w = state.widgets == null ? null : state.widgets.get(group + ":" + child + ":" + inner);
		return w == null ? new int[0] : w;
	}

	@Override
	public Boolean instance()
	{
		return state == null ? null : state.instance;
	}

	@Override
	public int freeSlots()
	{
		return state == null ? -1 : state.free == null ? 28 : state.free;
	}

	@Override
	public Optional<String> kept(String group, String key, boolean forAccount)
	{
		return state == null ? null : Optional.ofNullable(state.kept == null ? null : state.kept.get(group + "." + key));
	}
}
