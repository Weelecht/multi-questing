package com.osrsquestplanner;

import static com.osrsquestplanner.Colours.*;

import java.awt.Color;
import java.util.*;
import net.runelite.client.ui.overlay.components.*;

/** The lines that the box gets for the teleports: the word beside a ride, and at a bank what to take along. In the colours of the box. */
final class TeleportLines
{
	static final int MOST = 4;

	private TeleportLines()
	{
	}

	/**
	 * One line of the transport part. where: where to get on, or empty. has: how the teleport stands, or null for a ride that is none:
	 * then the line is as it always was. Where to get on stays when nothing is wrong.
	 */
	static LineComponent ride(String name, String where, TeleportCheck.Result has)
	{
		boolean say = has != null && (where.isEmpty() || has.state != TeleportCheck.State.READY);
		return Row.line(name, Color.WHITE, !say ? where : where.isEmpty() ? has.word : has.word + ", " + where, say ? colour(has.state) : QUIET);
	}

	/** At a bank: how many of the teleports up to the next bank are ready, and the later ones that are not. Nothing for null. */
	static List<LayoutableRenderableEntity> along(TeleportItems.Along a)
	{
		if (a == null)
		{
			return List.of();
		}
		List<LayoutableRenderableEntity> out = new ArrayList<>();
		out.add(Row.line("Take along:", HEADING, count(a), a.ready == a.all ? GOOD : BANK));
		for (int i = 0; i < Math.min(MOST, a.open.size()); i++)
		{
			TeleportCheck.Result r = a.open.get(i);
			out.add(Row.line(r.use.name, Color.WHITE, r.word, colour(r.state)));
		}
		if (a.open.size() > MOST)
		{
			out.add(Row.line("and " + (a.open.size() - MOST) + " more", QUIET));
		}
		return out;
	}

	static String count(TeleportItems.Along a)
	{
		return a.ready + " of " + a.all + (a.all == 1 ? " teleport ready" : " teleports ready");
	}

	static Color colour(TeleportCheck.State s)
	{
		switch (s)
		{
			case READY:
				return GOOD;
			case WIELD:
			case BANK:
				return BANK;
			case MISSING:
			case BLOCKED:
				return BAD;
			default:
				return QUIET;
		}
	}
}
