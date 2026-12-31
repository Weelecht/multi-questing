package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.List;

/**
 * What the box says about the pack: at most two lines, and only at a bank or when the room runs out. Nothing that the bank step, the
 * list of the step's items or "Take before you go" says already: the full list is in the Items part of the side panel.
 */
final class ItemLines
{
	private ItemLines()
	{
	}

	static List<Needs.Say> box(Shown s)
	{
		return s == null ? new ArrayList<>() : box(s.stock, s.line != null && s.line.kind == Line.Kind.BANK && !s.ahead.put.isEmpty());
	}

	/** planPuts: the bank step in the box names what to put away itself. */
	static List<Needs.Say> box(Stock s, boolean planPuts)
	{
		List<Needs.Say> out = new ArrayList<>();
		if (s == null)
		{
			return out;
		}
		Room room = s.room;
		if (!s.atBank)
		{
			if (room.tight() != null)
			{
				List<Stock.Row> can = s.puts();
				out.add(new Needs.Say(room.tight() + (can.isEmpty() ? "" : " Can go there: " + names(can) + "."), Needs.Tone.LATE));
			}
			return out;
		}
		// First what would otherwise stay in the bank: nothing else on the screen names it.
		String take = s.takeLine(Needs.NAMED);
		if (take != null)
		{
			out.add(new Needs.Say(take + ".", Needs.Tone.TAKE));
		}
		if (room.onceWords() != null)
		{
			out.add(new Needs.Say(room.onceWords(), Needs.Tone.QUIET));
		}
		if (room.split() != null)
		{
			out.add(new Needs.Say(room.split(), Needs.Tone.LATE));
		}
		else if (room.keep() != null && room.free >= 0 && out.size() < 2)
		{
			boolean enough = room.after() >= room.peak;
			boolean now = room.free - room.in >= room.peak;
			// Nothing when there is room enough: that asks for nothing.
			if (!now)
			{
				out.add(new Needs.Say(room.keep() + (enough ? ": enough once the orange items are in the bank." : "."), Needs.Tone.TAKE));
			}
		}
		if (room.foodWords() != null && out.size() < 2)
		{
			out.add(new Needs.Say(room.foodWords(), Needs.Tone.TAKE));
		}
		String put = planPuts ? null : s.putLine(Needs.NAMED);
		if (put != null && out.size() < 2)
		{
			out.add(new Needs.Say(put + ".", Needs.Tone.QUIET));
		}
		return out;
	}

	private static String names(List<Stock.Row> rows)
	{
		List<String> names = new ArrayList<>();
		rows.forEach(r -> names.add(r.name));
		return Needs.some(names, false);
	}
}
