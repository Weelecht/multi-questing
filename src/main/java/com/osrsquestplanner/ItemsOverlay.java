package com.osrsquestplanner;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.stream.IntStream;
import javax.inject.Inject;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

/** A frame around the items in the inventory that this step uses. */
class ItemsOverlay extends WidgetItemOverlay
{
	private final PlannerRoutePlugin plugin;
	private final PlannerRouteConfig config;

	@Inject
	ItemsOverlay(PlannerRoutePlugin plugin, PlannerRouteConfig config)
	{
		this.plugin = plugin;
		this.config = config;
		showOnInterfaces(InterfaceID.INVENTORY, InterfaceID.BANKSIDE);
	}

	@Override
	public void renderItemOverlay(Graphics2D g, int itemId, WidgetItem item)
	{
		Shown s = plugin.shown();
		if (s == null || s.line.step == null || !s.ours() || !config.inventory() || s.line.fight() || !uses(s.line.step, itemId))
		{
			return;
		}
		Rectangle r = item.getCanvasBounds();
		Color c = config.exactColour();
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 40));
		g.fillRect(r.x, r.y, r.width, r.height);
		g.setColor(c);
		g.setStroke(new BasicStroke(1));
		g.drawRect(r.x, r.y, r.width - 1, r.height - 1);
	}

	static boolean uses(Guide.Step step, int itemId)
	{
		return step.items.stream().anyMatch(i -> IntStream.of(i.ids).anyMatch(id -> id == itemId));
	}
}
