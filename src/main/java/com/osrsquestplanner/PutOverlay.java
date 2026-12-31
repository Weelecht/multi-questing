package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

/**
 * With the bank or a deposit box open: an orange frame around each thing in the pack that the route does not need before the next bank,
 * with the amount when only a part of a stack goes. Never around something that is needed before then, that the plan wants worn, or
 * that the route does not know (unless the player asks for that: then paler). Paint only: nothing is moved or clicked.
 */
@Singleton
class PutOverlay extends WidgetItemOverlay
{
	static final Color COLOUR = new Color(255, 152, 31);
	static final Color PALE = new Color(190, 160, 130);

	private final Holdings holdings;

	@Inject
	PutOverlay(Holdings holdings)
	{
		this.holdings = holdings;
		showOnInterfaces(InterfaceID.BANKSIDE, InterfaceID.BANK_DEPOSITBOX);
	}

	@Override
	public void renderItemOverlay(Graphics2D g, int itemId, WidgetItem item)
	{
		Widget w = item.getWidget();
		Holdings.Mark m = holdings.mark(w == null ? -1 : w.getIndex(), itemId);
		if (m == null || item.getCanvasBounds() == null)
		{
			return;
		}
		// The amount stands inside the place, at its foot: the places of the pack lie close together.
		Rectangle at = item.getCanvasBounds();
		ItemMark.draw(g, at, new Rectangle(at.x - 2, at.y - 2, at.width + 4, at.height + 4), m.label(), m.pale ? PALE : COLOUR, m.part || m.pale);
	}
}
