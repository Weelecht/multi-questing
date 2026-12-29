package com.osrsquestplanner;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/** A frame around the answer to choose. The answers themselves stay as the game shows them. */
class AnswersOverlay extends Overlay
{
	private final Client client;
	private final PlannerRoutePlugin plugin;
	private final PlannerRouteConfig config;
	private Line line;
	private Answers answers;

	@Inject
	AnswersOverlay(Client client, PlannerRoutePlugin plugin, PlannerRouteConfig config)
	{
		super(plugin);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		Shown s = plugin.shown();
		if (s == null || s.answers.isEmpty() || !s.ours() || !config.answers())
		{
			return null;
		}
		if (line != s.line)
		{
			line = s.line;
			answers = new Answers(s.answers);
		}
		Widget menu = client.getWidget(InterfaceID.Chatmenu.OPTIONS);
		Widget[] rows = menu == null || menu.isHidden() ? null : menu.getChildren();
		if (rows == null)
		{
			answers.closed();
			return null;
		}
		List<String> options = new ArrayList<>();
		for (Widget w : rows)
		{
			options.add(w == null || w.getText() == null ? "" : w.getText());
		}
		int i = answers.find(options);
		if (i >= 0)
		{
			Rectangle r = rows[i].getBounds();
			Color c = config.exactColour();
			g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 50));
			g.fillRect(r.x, r.y, r.width, r.height);
			g.setColor(c);
			g.setStroke(new BasicStroke(1));
			g.drawRect(r.x, r.y, r.width - 1, r.height - 1);
		}
		return null;
	}
}
