package com.osrsquestplanner;

import static com.osrsquestplanner.Colours.*;

import java.awt.Color;
import java.util.List;
import net.runelite.client.ui.overlay.components.PanelComponent;

/** The sentences of Needs as lines of the box, in the colours of the box: what to take before leaving, what is not with the player. */
final class BankLines
{
	private BankLines()
	{
	}

	static void add(PanelComponent to, List<Needs.Say> says)
	{
		for (Needs.Say s : says)
		{
			Row.add(to, s.text, colour(s.tone));
		}
	}

	/**
	 * The sentences for the box. Not what the box says in another place: the things that its own list of the step's items names, and the
	 * dramen or lunar staff while the reminder for it shows.
	 */
	static List<Needs.Say> box(Shown s)
	{
		return s.ahead.says(s.atBank, false, r -> (r.line >= s.listFrom && r.line < s.listTo) || (s.staff != null && Needs.overlap(r.ids, Staff.IDS)));
	}

	/** Whether the list of a bank visit names the staff as something to take out: then the reminder for it would say the same a second time. */
	static boolean listsStaff(Shown s)
	{
		return s.line.isBank() && s.ahead.toTake(true).stream().anyMatch(r -> Needs.overlap(r.ids, Staff.IDS));
	}

	static Color colour(Needs.Tone t)
	{
		switch (t)
		{
			case TAKE:
				return BANK;
			case LATE:
				return LATE;
			case MISSING:
				return BAD;
			default:
				return QUIET;
		}
	}
}
