package com.osrsquestplanner;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Stroke;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;

/** Marks in the world: an outline around the person or object, the tile of an exact place, a dashed area for an approximate one. */
class SceneOverlay extends Overlay
{
	private static final int AREA = 9;
	private static final Stroke DASHED = new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[]{8, 8}, 0);

	private final Client client;
	private final PlannerRoutePlugin plugin;
	private final PlannerRouteConfig config;
	private final ModelOutlineRenderer outlines;
	private final Scene scene;

	@Inject
	SceneOverlay(Client client, PlannerRoutePlugin plugin, PlannerRouteConfig config, ModelOutlineRenderer outlines, Scene scene)
	{
		super(plugin);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.outlines = outlines;
		this.scene = scene;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		Shown s = plugin.shown();
		if (s == null)
		{
			return null;
		}
		Color exact = config.exactColour();
		boolean marked = false;
		if (config.people())
		{
			for (NPC n : scene.people())
			{
				outlines.drawOutline(n, 2, exact, 2);
				marked = true;
			}
		}
		if (config.objects())
		{
			for (TileObject o : scene.objects())
			{
				outlines.drawOutline(o, 2, exact, 2);
				marked = true;
			}
		}
		if (config.groundItems())
		{
			Map<LocalPoint, List<String>> names = new LinkedHashMap<>();
			for (Scene.Ground i : scene.items())
			{
				outlines.drawOutline(i.layer, i.item, 2, exact, 2);
				List<String> here = names.computeIfAbsent(i.layer.getLocalLocation(), k -> new ArrayList<>());
				String name = i.name == null ? "this" : i.name;
				if (!here.contains(name))
				{
					here.add(name);
				}
				marked |= i.now;
			}
			names.forEach((p, all) -> tile(g, p, exact, "Take " + String.join(", ", all)));
		}
		Spot spot = plugin.marked();
		if (config.tile() && !marked && spot != null)
		{
			for (LocalPoint p : scene.places())
			{
				if (spot.exact)
				{
					tile(g, p, exact, "Here");
				}
				else
				{
					Polygon area = Perspective.getCanvasTileAreaPoly(client, p, AREA);
					if (area != null)
					{
						OverlayUtil.renderPolygon(g, area, config.aboutColour(), new Color(0, 0, 0, 0), DASHED);
					}
					label(g, p, config.aboutColour(), "About here");
				}
			}
		}
		return null;
	}

	private void tile(Graphics2D g, LocalPoint p, Color colour, String text)
	{
		Polygon poly = Perspective.getCanvasTilePoly(client, p);
		if (poly != null)
		{
			OverlayUtil.renderPolygon(g, poly, colour);
		}
		label(g, p, colour, text);
	}

	private void label(Graphics2D g, LocalPoint p, Color colour, String text)
	{
		Point at = Perspective.getCanvasTextLocation(client, g, p, text, 0);
		if (at != null)
		{
			OverlayUtil.renderTextLocation(g, at, text, colour);
		}
	}
}
