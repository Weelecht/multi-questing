package com.osrsquestplanner;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Works out which step Quest Helper shows, from what the game shows and Quest Helper's own conditions (HelperSteps). The same rules as
 * runelite/scripts/lib/conditions.mjs; the tests hold both to one set of cases. No RuneLite in here. What each kind of condition means is
 * taken from Quest Helper's requirement classes ((c) 2020 Zoinkwiz, BSD 2-Clause, see licence-quest-helper.txt), written again here with
 * a third answer, "not known".
 *
 * A condition that the game does not show has no answer, and then every step it could lead to is a possible one: never a guess.
 * strict: only what proves something counts. An item that is not carried proves nothing, since it may be in the bank, used up or handed in.
 */
final class Reckon
{
	static final int T = 1;
	static final int F = 0;
	static final int U = -1;
	private static final byte NOT_YET = 2;

	private final HelperSteps.Quest q;
	private final Facts game;
	private final boolean strict;
	private final byte[] memo;

	private Reckon(HelperSteps.Quest q, Facts game, boolean strict)
	{
		this.q = q;
		this.game = game;
		this.strict = strict;
		memo = new byte[q.conds.length];
		java.util.Arrays.fill(memo, NOT_YET);
	}

	/**
	 * The steps Quest Helper can be showing at this number of the quest (null: a helper without a number): one when everything it looks at
	 * can be read, several when not. Null when it shows nothing at this number. Its rule: the first condition that holds, in order, else
	 * the step without a condition.
	 */
	static Set<Integer> showing(HelperSteps.Quest q, Integer number, Facts game, boolean strict)
	{
		Integer top = number == null ? null : q.tops.get(String.valueOf(number));
		if (top == null)
		{
			top = q.tops.get("");
		}
		if (top == null)
		{
			return null;
		}
		Set<Integer> out = new LinkedHashSet<>();
		new Reckon(q, game, strict).walk(top, 0, out);
		return out;
	}

	/**
	 * The steps that Quest Helper would show if something that is not carried were there after all (in the bank, used up, handed in), or
	 * that hang on another thing only strict reading doubts. When the step Quest Helper shows is known, these are the steps it could just
	 * as well be at: what it shows proves no more than they do.
	 */
	static Set<Integer> hanging(HelperSteps.Quest q, Integer number, Facts game)
	{
		Integer top = number == null ? null : q.tops.get(String.valueOf(number));
		if (top == null)
		{
			top = q.tops.get("");
		}
		Set<Integer> out = new LinkedHashSet<>();
		if (top != null)
		{
			hang(q, new Reckon(q, game, true), new Reckon(q, game, false), top, 0, false, out);
		}
		return out;
	}

	private static void hang(HelperSteps.Quest q, Reckon sure, Reckon loose, int step, int depth, boolean doubt, Set<Integer> out)
	{
		int[][] pick = q.picks == null ? null : q.picks.get(step);
		if (pick == null)
		{
			if (doubt)
			{
				out.add(step);
			}
			return;
		}
		if (depth > 40 || q.loose(step))
		{
			// Rules we cannot follow may look at what is carried as well: every step under such a step is one it could as well be at.
			q.leaves(step, out);
			return;
		}
		int rest = -1;
		for (int[] p : pick)
		{
			if (p[0] == -1)
			{
				rest = p[1];
				continue;
			}
			int strict = sure.holds(p[0]);
			if (strict == F)
			{
				continue;
			}
			if (strict == T)
			{
				hang(q, sure, loose, p[1], depth + 1, doubt, out);
				return;
			}
			boolean hangs = sure.touched(p[0]);
			int lenient = loose.holds(p[0]);
			// A way that such a thing could open, and going on is what such a thing could open.
			hang(q, sure, loose, p[1], depth + 1, doubt || (hangs && lenient != T), out);
			doubt |= hangs && lenient != F;
		}
		if (rest != -1)
		{
			hang(q, sure, loose, rest, depth + 1, doubt, out);
		}
	}

	private void walk(int step, int depth, Set<Integer> out)
	{
		int[][] pick = q.picks == null ? null : q.picks.get(step);
		if (pick == null)
		{
			out.add(step);
			return;
		}
		// A step that chooses by rules of its own, or a ring of steps: every step under it stays possible.
		if (depth > 40 || q.loose(step))
		{
			q.leaves(step, out);
			return;
		}
		int rest = -1;
		for (int[] p : pick)
		{
			if (p[0] == -1)
			{
				rest = p[1];
				continue;
			}
			int v = holds(p[0]);
			if (v == F)
			{
				continue;
			}
			walk(p[1], depth + 1, out);
			if (v == T)
			{
				return;
			}
		}
		if (rest != -1)
		{
			walk(rest, depth + 1, out);
		}
	}

	private int holds(int i)
	{
		if (i == -1)
		{
			return T; // Quest Helper counts a missing condition as one that holds
		}
		if (i < 0 || i >= q.conds.length || q.conds[i] == null || q.conds[i].t == null)
		{
			return U;
		}
		if (memo[i] != NOT_YET)
		{
			return memo[i];
		}
		memo[i] = U;
		int v = work(q.conds[i]);
		memo[i] = (byte) v;
		return v;
	}

	/**
	 * Whether a condition that has no answer when read strictly lacks it because of something that only strict reading doubts: a thing
	 * that is not carried, or people in view where Quest Helper keeps a switch of its own. For the strict reading only.
	 */
	private boolean touched(int i)
	{
		if (i == -1 || holds(i) != U || i >= q.conds.length || q.conds[i] == null || q.conds[i].t == null)
		{
			return false;
		}
		HelperSteps.Cond c = q.conds[i];
		if (c.t.equals("item"))
		{
			return game.carried(c.ids, false, false) >= 0 || (c.or != null && touched(c.or));
		}
		if (c.t.equals("npc"))
		{
			return c.z == null && game.npcs(c.id, false, null, null, null) != null;
		}
		for (int k = 0; c.of != null && k < c.of.length; k++)
		{
			if (touched(c.of[k]))
			{
				return true;
			}
		}
		return false;
	}

	private static int known(boolean b)
	{
		return b ? T : F;
	}

	private static int known(Boolean b)
	{
		return b == null ? U : b ? T : F;
	}

	private static int not(int v)
	{
		return v == U ? U : v == T ? F : T;
	}

	private static boolean op(String op, int a, int b)
	{
		switch (op == null ? "" : op)
		{
			case "GREATER":
				return a > b;
			case "LESS":
				return a < b;
			case "LESS_EQUAL":
				return a <= b;
			case "EQUAL":
				return a == b;
			case "GREATER_EQUAL":
				return a >= b;
			case "NOT_EQUAL":
				return a != b;
			default:
				throw new IllegalArgumentException(op);
		}
	}

	private int all(int[] of)
	{
		int out = T;
		for (int k : of)
		{
			int v = holds(k);
			if (v == F)
			{
				return F;
			}
			if (v == U)
			{
				out = U;
			}
		}
		return out;
	}

	private int any(int[] of)
	{
		int out = F;
		for (int k : of)
		{
			int v = holds(k);
			if (v == T)
			{
				return T;
			}
			if (v == U)
			{
				out = U;
			}
		}
		return out;
	}

	private int work(HelperSteps.Cond c)
	{
		try
		{
			int v = plain(c);
			// It may have held before, and Quest Helper remembers that.
			return c.once && v != T ? U : v;
		}
		catch (RuntimeException e)
		{
			return U; // a condition written in a way this version does not know
		}
	}

	private int number(String kind, int id)
	{
		return "VARBIT".equals(kind) ? game.varbit(id) : game.varp(id);
	}

	private int plain(HelperSteps.Cond c)
	{
		switch (c.t)
		{
			case "vb":
			case "vp":
			{
				int v = c.t.equals("vb") ? game.varbit(c.id) : game.varp(c.id);
				if (c.bit != null)
				{
					return known((((v >>> c.bit) & 1) == 1) == c.on);
				}
				int shown = c.shr != null ? v >> c.shr : v;
				for (int x : c.vs)
				{
					if (op(c.op, shown, x))
					{
						return T;
					}
				}
				return F;
			}
			case "vcmp":
				return known(op(c.op, number(c.ak, c.id), number(c.bk, c.bi)));
			case "zone":
			{
				Spot here = game.here();
				if (here == null)
				{
					return U;
				}
				return known(inside(c.z, here.x, here.y, here.plane) == c.in);
			}
			case "and":
				return all(c.of);
			case "or":
				return any(c.of);
			case "nor":
				return not(any(c.of));
			case "nand":
				return not(all(c.of));
			case "count":
			{
				int sure = 0;
				int maybe = 0;
				for (int k : c.of)
				{
					int v = holds(k);
					sure += v == T ? 1 : 0;
					maybe += v == U ? 1 : 0;
				}
				boolean low = op(c.op, sure, c.n);
				for (int n = sure + 1; n <= sure + maybe; n++)
				{
					if (op(c.op, n, c.n) != low)
					{
						return U;
					}
				}
				return known(low);
			}
			case "item":
			{
				if (c.n <= 0)
				{
					return T;
				}
				int more = c.or != null ? holds(c.or) : F;
				if (more == T)
				{
					return T;
				}
				boolean split = c.wornQ != null && c.worn;
				int worn = split ? game.carried(c.ids, true, false) : 0;
				int n = game.carried(c.ids, c.worn && c.wornQ == null, c.notWorn);
				if (n < 0 || worn < 0)
				{
					return U;
				}
				if (n >= c.n && !(split && worn < Math.min(c.wornQ, c.n)))
				{
					return T;
				}
				if (strict || more == U)
				{
					return U;
				}
				if (!c.bank)
				{
					return F;
				}
				// Quest Helper also looks in its own memory of the bank. Ours is close to it, no more: good enough to follow it, not to prove anything.
				int b = game.banked(c.ids);
				return b < 0 ? U : n + b >= c.n ? T : F;
			}
			case "npc":
			{
				int[] n = game.npcs(c.id, false, null, c.z, c.z != null ? c.anim : null);
				if (n == null)
				{
					return U;
				}
				if (c.z != null)
				{
					return known(n[1] > 0);
				}
				// Without a place Quest Helper keeps a switch that goes off when any one of them leaves: with one in view it is on, nearly always.
				return n[0] == 0 ? F : strict ? U : T;
			}
			case "npcr":
			{
				int[] n = game.npcs(c.id, true, c.name, c.z, null);
				if (n == null)
				{
					return U;
				}
				if (n[0] == 0)
				{
					return F;
				}
				if (c.z == null)
				{
					return T;
				}
				// Several of them: Quest Helper goes by the first it finds.
				return n[1] == n[0] ? known(!c.notIn) : n[1] == 0 ? known(c.notIn) : U;
			}
			case "obj":
				return known(game.object(c.ids, c.z, c.n, c.gameOnly));
			case "ground":
				return known(game.ground(c.ids, c.at));
			case "wtext":
				return known(game.widgetText(c.g, c.c, c.cc == null ? -1 : c.cc, c.kids, c.range, c.text));
			case "wthere":
			case "wmodel":
			case "wsprite":
			{
				int[] w = game.widget(c.g, c.c, c.cc == null ? -1 : c.cc);
				if (w == null)
				{
					return U;
				}
				return known(w.length >= 2 && (c.t.equals("wthere") || (c.t.equals("wmodel") ? w[0] : w[1]) == c.id));
			}
			case "instance":
				return known(game.instance());
			case "free":
			{
				int n = game.freeSlots();
				return n < 0 ? U : known(n >= c.n);
			}
			case "skill":
			{
				int n = game.level(c.name);
				return n <= 0 ? U : n >= c.n ? T : c.boost ? U : F;
			}
			case "quest":
			{
				String s = game.questState(c.name);
				return s == null ? U : known(s.equals(c.is) || ("IN_PROGRESS".equals(c.is) && "FINISHED".equals(s)));
			}
			case "kept":
			{
				// Quest Helper writes the value down when one of its inner conditions holds, and reads it back here.
				Optional<String> kept = game.kept(c.group, c.key, !c.plain);
				if (kept == null)
				{
					return U;
				}
				String v = kept.orElse(c.first);
				for (int k = 0; c.of != null && k < c.of.length; k++)
				{
					int h = holds(c.of[k]);
					if (h == T)
					{
						v = c.whenIs[k];
					}
					else if (h == U && !Objects.equals(v, c.whenIs[k]))
					{
						return U;
					}
				}
				return known(Objects.equals(v, c.is));
			}
			default:
				return U;
		}
	}

	static boolean inside(int[][] zones, int x, int y, int plane)
	{
		for (int[] z : zones)
		{
			if (x >= z[0] && x <= z[3] && y >= z[1] && y <= z[4] && plane >= z[2] && plane <= z[5])
			{
				return true;
			}
		}
		return false;
	}
}
