package com.osrsquestplanner;

import java.util.List;

/**
 * The planner's bank visits as lines of the route: each one a step of its own at its place in the order, with the bank as the place to go to.
 * So the arrow, the maps and the path lead there before the lines that need the things. What is still to take is worked out by Needs.
 */
final class BankStep
{
	static final String TITLE = "Bank";
	/** The heading of the list in the box and the side panel. */
	static final String TAKE = "Take out:";

	private BankStep()
	{
	}

	/**
	 * Puts the bank visits of one stop among its lines. lines: every line so far, ending with those of this stop. from: the first line of this
	 * stop. Called once for each stop, after its own lines are made.
	 */
	static void add(List<Line> lines, int from, int s, RouteFile.Stop stop, Guide guide)
	{
		for (BankVisit b : stop.banks)
		{
			for (BankVisit.Item i : b.take)
			{
				i.ids = guide.itemIds(i.item);
			}
			for (BankVisit.Item i : b.put)
			{
				i.ids = guide.itemIds(i.item);
			}
			for (BankVisit.Item i : b.keep)
			{
				i.ids = guide.itemIds(i.item);
			}
			Line l = new Line(Line.Kind.BANK, s, -1, TITLE, text(b), b.spot(), "bank|" + stop.place + "|" + b.name + "|" + b.when);
			l.bank = b;
			lines.add(index(lines, from, b), l);
		}
	}

	/** Where in the stop the visit comes. A visit that names something the stop does not have comes before the first step. */
	private static int index(List<Line> lines, int from, BankVisit b)
	{
		int end = lines.size();
		switch (b.when)
		{
			case BankVisit.AFTER:
				return end;
			case BankVisit.PICKUPS:
				for (int i = from; i < end; i++)
				{
					Line l = lines.get(i);
					if (l.kind == Line.Kind.PICKUP && l.item != null && l.item.equalsIgnoreCase(b.after))
					{
						return i + 1;
					}
				}
				return steps(lines, from);
			case BankVisit.STEPS:
				return steps(lines, from);
			case BankVisit.BETWEEN:
				if (b.visit == null)
				{
					return steps(lines, from);
				}
				int first = -1;
				for (int i = from; i < end; i++)
				{
					Line l = lines.get(i);
					if (l.visit < b.visit)
					{
						continue;
					}
					first = first < 0 ? i : first;
					if (l.visit == b.visit && b.step != null && l.step != null && l.step.n == b.step)
					{
						return i;
					}
				}
				return first < 0 ? end : first;
			default:
				// On the way in: after the journey, and after a visit that was put there before this one.
				int i = from;
				while (i < end && (lines.get(i).kind == Line.Kind.TRAVEL || (lines.get(i).kind == Line.Kind.BANK && BankVisit.WAY.equals(lines.get(i).bank.when))))
				{
					i++;
				}
				return i;
		}
	}

	/** The first line of the first visit: where the pickups end. */
	private static int steps(List<Line> lines, int from)
	{
		for (int i = from; i < lines.size(); i++)
		{
			if (lines.get(i).visit >= 0)
			{
				return i;
			}
		}
		return lines.size();
	}

	/** "Bank at Falador east", or the name of a deposit box, chest or other place as it is. */
	static String place(BankVisit b)
	{
		String n = b.name;
		String lower = n.toLowerCase(java.util.Locale.ENGLISH);
		return lower.endsWith(" bank") ? "Bank at " + n.substring(0, n.length() - 5) : lower.contains("bank") || lower.contains("deposit") ? n : "Bank at " + n;
	}

	/** The line as the plan has it, for the list of the route: how many things to take and to put away. */
	static String text(BankVisit b)
	{
		return sentence(b, b.take.size(), b.take.size(), b.put.size());
	}

	/** take: how many things are still to take out of all of them; put: how many to put away. */
	static String sentence(BankVisit b, int take, int all, int put)
	{
		StringBuilder t = new StringBuilder(place(b)).append(": ");
		if (take > 0)
		{
			t.append("take ").append(take).append(take < all ? " more" : "").append(take == 1 ? " item" : " items");
		}
		else if (all > 0)
		{
			t.append(all == 1 ? "the item to take is with you" : "all " + all + " items to take are with you");
		}
		if (put > 0)
		{
			t.append(take > 0 || all > 0 ? ", " : "").append("put away ").append(put).append(take == 0 && all == 0 ? (put == 1 ? " item" : " items") : "");
		}
		if (take == 0 && all == 0 && put == 0)
		{
			t.append(b.box ? "nothing to put away" : "nothing to take");
		}
		t.append('.');
		if (b.by != null)
		{
			t.append(" Go there with ").append(b.by).append('.');
		}
		if (b.back != null)
		{
			t.append(" Then back with ").append(b.back).append('.');
		}
		if (b.note != null)
		{
			t.append(' ').append(b.note).append(b.note.endsWith(".") ? "" : ".");
		}
		return t.toString();
	}

	/** What does not fit in one go, or null. */
	static String rounds(BankVisit b)
	{
		if (b.trips < 2)
		{
			return null;
		}
		StringBuilder t = new StringBuilder("It does not all fit: go ").append(b.trips).append(" times.");
		int named = 0;
		for (BankVisit.Round r : b.rounds)
		{
			if (r.each > 0 && named < Needs.NAMED)
			{
				t.append(named == 0 ? " Each time: " : ", ").append(r.each).append(" of ").append(r.quantity).append(' ').append(r.item);
				named++;
			}
		}
		return t.append(named > 0 ? "." : "").toString();
	}
}
