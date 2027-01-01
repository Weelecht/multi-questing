package com.osrsquestplanner;

import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.overlay.*;

/** A frame around the answer to choose. The answers themselves stay as the game shows them. */
class AnswersOverlay extends Drawing
{
	private Line line;
	private Answers answers;

	@Inject
	AnswersOverlay(Client client, PlannerRoutePlugin plugin, PlannerRouteConfig config)
	{
		super(client, plugin, config, OverlayLayer.ABOVE_WIDGETS);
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
		Widget menu = Windows.open(client, InterfaceID.Chatmenu.OPTIONS);
		Widget[] rows = menu == null ? null : menu.getChildren();
		if (rows == null)
		{
			answers.closed();
			return null;
		}
		List<String> options = Arrays.stream(rows).map(w -> w == null || w.getText() == null ? "" : w.getText()).collect(Collectors.toList());
		int i = answers.find(options);
		if (i >= 0)
		{
			ItemMark.frame(g, rows[i].getBounds(), config.exactColour(), 50);
		}
		return null;
	}
}
