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
		Line made = s == null || !s.ours() || !config.inventory() ? null : made(s);
		if (made != null)
		{
			// Something to make: what it is made from and with. For two things used on each other: first the 1, then the 2. Dashed for an example.
			int at = made.making.place(itemId);
			if (at >= 0)
			{
				ItemMark.draw(g, item.getCanvasBounds(), null, made.making.numbered ? String.valueOf(at + 1) : null, config.exactColour(), made.guess);
			}
			return;
		}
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

	/** The thing that is to be made right now, or null. Not while it waits in the bank. */
	static Line made(Shown s)
	{
		Line l = s.goal.get == null ? s.line : s.goal.kind == Goal.Kind.GET ? s.goal.get : null;
		return l == null || l.making == null ? null : l;
	}

	static boolean uses(Guide.Step step, int itemId)
	{
		return step.items.stream().anyMatch(i -> IntStream.of(i.ids).anyMatch(id -> id == itemId));
	}
}
