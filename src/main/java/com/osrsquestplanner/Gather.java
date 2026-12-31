package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Steps whose only work is to collect a known number of a thing, such as the three goblin mails of Goblin Diplomacy. Such a step is
 * behind the player when so many are carried or worn, wherever they came from: found in the quest, brought along, or taken out of the
 * bank. What the quest turns the thing into counts as one of it, so dyeing a mail does not undo the count; of each form only as many
 * as the quest wants. In the bank they are not gathered yet, but the box says that they are there and need not be searched for again.
 *
 * This is the one place where things carried prove a step (see QuestProgress). It is safe only because each entry is written by hand
 * with the numbers of the game during which nothing of the thing is handed in or used up (Guide.Gathered.when): outside of those the
 * count says nothing, and it never says anything about another step. No RuneLite in here.
 */
final class Gather
{
	/** One thing to gather, as the game shows it now. */
	static final class Count
	{
		final String name;
		final int quantity;
		/** How many are carried or worn, never more than are wanted of each form. */
		final int carried;
		/** The same with what is in the bank as it was last seen, and as notes. */
		final int owned;

		Count(String name, int quantity, int carried, int owned)
		{
			this.name = name;
			this.quantity = quantity;
			this.carried = carried;
			this.owned = Math.max(carried, owned);
		}

		boolean done()
		{
			return carried >= quantity;
		}

		/** Enough, but not all with the player. */
		boolean inBank()
		{
			return !done() && owned >= quantity;
		}

		/** "Goblin mail: 2 of 3", and where the rest is when the player has it elsewhere. */
		String words()
		{
			String said = name + ": " + Math.min(carried, quantity) + " of " + quantity;
			if (inBank())
			{
				return said + " with you, the rest is in your bank. Take it out: no need to get it again.";
			}
			return owned > carried && !done() ? said + " with you, " + (owned - carried) + " more in your bank" : said;
		}
	}

	private Gather()
	{
	}

	private static List<Guide.Gathered> of(Guide.Step s)
	{
		return s == null || s.gather == null ? Collections.<Guide.Gathered>emptyList() : s.gather;
	}

	/** Whether this step only gathers something. */
	static boolean tells(Guide.Step s)
	{
		return !of(s).isEmpty();
	}

	/** Whether the numbers of the game say that this entry counts now: nothing of the thing is handed in or used up yet. */
	static boolean applies(Guide.Gathered g, Facts facts)
	{
		for (Guide.Test t : g.when)
		{
			if (!QuestProgress.holds(t, facts))
			{
				return false;
			}
		}
		return true;
	}

	/** How many there are, counting what the thing was turned into. have: how many of these items the player has, where it matters. */
	static int count(Guide.Gathered g, ToIntFunction<int[]> have)
	{
		int n = have.applyAsInt(g.ids);
		for (Guide.Form f : g.forms)
		{
			n = Bag.plus(n, Math.min(f.most, have.applyAsInt(f.ids)));
		}
		return n;
	}

	/**
	 * Whether everything that this step gathers is carried or worn. Of several entries for one step, those count whose numbers hold now;
	 * when none does, the step is not shown to be over.
	 */
	static boolean done(Guide.Step s, Facts facts)
	{
		boolean any = false;
		for (Guide.Gathered g : of(s))
		{
			if (!applies(g, facts))
			{
				continue;
			}
			if (count(g, facts::carried) < g.quantity)
			{
				return false;
			}
			any = true;
		}
		return any;
	}

	/**
	 * What the lines from 'from' to before 'end' gather, each thing once, for the box: also for steps that are ticked, so that a mail
	 * dropped later is seen to be missing. Nothing where no entry counts now.
	 */
	static List<Count> counts(Route route, int from, int end, Facts facts)
	{
		List<Count> out = new ArrayList<>();
		List<String> seen = new ArrayList<>();
		for (int i = Math.max(0, from); i < Math.min(end, route.lines.size()); i++)
		{
			Line l = route.lines.get(i);
			if (l.kind != Line.Kind.STEP)
			{
				continue;
			}
			for (Guide.Gathered g : of(l.step))
			{
				if (seen.contains(g.name) || !applies(g, facts))
				{
					continue;
				}
				seen.add(g.name);
				out.add(new Count(g.name, g.quantity, count(g, facts::carried), facts.bankSeen() ? count(g, facts::owned) : 0));
			}
		}
		return out;
	}
}
