package com.osrsquestplanner;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;
import net.runelite.client.ui.overlay.components.LineComponent;

/** The lines that the box gets for the teleports: the word beside a ride, and at a bank what to take along. In the colours of the box. */
final class TeleportLines
{
	static final int MOST = 4;
	private static final Color GOOD = new Color(110, 220, 120);
	private static final Color BANK = new Color(240, 220, 100);
	private static final Color BAD = new Color(255, 110, 100);
	private static final Color QUIET = new Color(180, 180, 180);
	private static final Color HEADING = new Color(230, 200, 120);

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
		return LineComponent.builder().left(name).right(!say ? where : where.isEmpty() ? has.word : has.word + ", " + where).rightColor(say ? colour(has.state) : QUIET).build();
	}

	/** At a bank: how many of the teleports up to the next bank are ready, and the later ones that are not. Nothing for null. */
	static List<LayoutableRenderableEntity> along(TeleportItems.Along a)
	{
		if (a == null)
		{
			return Collections.emptyList();
		}
		List<LayoutableRenderableEntity> out = new ArrayList<>();
		out.add(LineComponent.builder().left("Take along:").leftColor(HEADING).right(count(a)).rightColor(a.ready == a.all ? GOOD : BANK).build());
		for (int i = 0; i < Math.min(MOST, a.open.size()); i++)
		{
			TeleportCheck.Result r = a.open.get(i);
			out.add(LineComponent.builder().left(r.use.name).right(r.word).rightColor(colour(r.state)).build());
		}
		if (a.open.size() > MOST)
		{
			out.add(LineComponent.builder().left("and " + (a.open.size() - MOST) + " more").leftColor(QUIET).build());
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
