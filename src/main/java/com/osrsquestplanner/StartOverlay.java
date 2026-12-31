package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;

/**
 * The blue mark where a quest of the plan starts, with a small word such as "Start: Rune Mysteries". Also while Quest Helper marks the
 * same person: this overlay is drawn before Quest Helper's, and wider, so that its outline lies inside ours and both can be read.
 */
class StartOverlay extends Overlay
{
	/** As wide as the present target, and a little more so that it stands out. */
	static final int WIDTH = 3;
	/** So much wider than Quest Helper's own outline. */
	static final int AROUND = 3;
	private static final int ABOVE = 40;

	private final Client client;
	private final PlannerRoutePlugin plugin;
	private final PlannerRouteConfig config;
	private final ModelOutlineRenderer outlines;
	private final Starts starts;

	@Inject
	StartOverlay(Client client, PlannerRoutePlugin plugin, PlannerRouteConfig config, ModelOutlineRenderer outlines, Starts starts)
	{
		super(plugin);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.outlines = outlines;
		this.starts = starts;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		// Of the marks in the world the one with the lowest priority is drawn first. Quest Helper's has the usual one, so it comes after this.
		setPriority(Overlay.PRIORITY_LOW);
	}

	/** How wide our outline is: around Quest Helper's when it draws one there (theirs, or -1). */
	static int width(int theirs)
	{
		return theirs < 0 ? WIDTH : theirs + AROUND;
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		String word = starts.word();
		if (word == null || plugin.shown() == null)
		{
			return null;
		}
		Color blue = config.startColour();
		int theirs = starts.theirs();
		int width = width(theirs);
		// Beside another outline a soft edge would blur into it.
		int feather = theirs < 0 ? 2 : 0;
		g.setFont(FontManager.getRunescapeSmallFont());
		boolean said = false;
		if (config.people())
		{
			for (NPC n : starts.people())
			{
				if (!SceneOverlay.there(n))
				{
					continue;
				}
				outlines.drawOutline(n, width, blue, feather);
				if (!said)
				{
					say(g, n.getCanvasTextLocation(g, word, n.getLogicalHeight() + ABOVE), word, blue);
				}
				said = true;
			}
		}
		if (config.objects())
		{
			for (TileObject o : starts.objects())
			{
				outlines.drawOutline(o, width, blue, feather);
				if (!said)
				{
					say(g, Perspective.getCanvasTextLocation(client, g, o.getLocalLocation(), word, ABOVE), word, blue);
				}
				said = true;
			}
		}
		// The tile of the present step is SceneOverlay's to draw, in this colour.
		if (config.tile() && !said && !starts.present())
		{
			for (LocalPoint p : starts.places())
			{
				Polygon poly = Perspective.getCanvasTilePoly(client, p);
				if (poly != null)
				{
					OverlayUtil.renderPolygon(g, poly, blue);
				}
				say(g, Perspective.getCanvasTextLocation(client, g, p, word, 0), word, blue);
			}
		}
		return null;
	}

	private static void say(Graphics2D g, Point at, String word, Color colour)
	{
		if (at != null)
		{
			OverlayUtil.renderTextLocation(g, at, word, colour);
		}
	}
}
