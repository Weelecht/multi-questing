package com.osrsquestplanner;

import java.awt.Color;
import java.util.List;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;

/** The sentences of Needs as lines of the box, in the colours of the box: what to take before leaving, what is not with the player. */
final class BankLines
{
	private static final Color TAKE = new Color(240, 220, 100);
	private static final Color LATE = new Color(255, 150, 40);
	private static final Color MISSING = new Color(255, 110, 100);
	private static final Color QUIET = new Color(180, 180, 180);

	private BankLines()
	{
	}

	static void add(PanelComponent to, List<Needs.Say> says)
	{
		for (Needs.Say s : says)
		{
			to.getChildren().add(LineComponent.builder().left(s.text).leftColor(colour(s.tone)).build());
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
		return s.line.kind == Line.Kind.BANK && s.ahead.toTake(true).stream().anyMatch(r -> Needs.overlap(r.ids, Staff.IDS));
	}

	static Color colour(Needs.Tone t)
	{
		switch (t)
		{
			case TAKE:
				return TAKE;
			case LATE:
				return LATE;
			case MISSING:
				return MISSING;
			default:
				return QUIET;
		}
	}
}
