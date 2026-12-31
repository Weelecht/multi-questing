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

/**
 * Marks in the world: an outline around the person or object, the tile of an exact place, a dashed area for an approximate one.
 * And what Marks found: the door, ladder or the one to travel with that is next on the way, and thin and light grey what the steps after this one are about.
 */
class SceneOverlay extends Overlay
{
	private static final int AREA = 9;
	private static final Stroke DASHED = new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[]{8, 8}, 0);
	/** For what comes later: thin, and nothing filled in. */
	private static final Stroke THIN = new BasicStroke(1);
	private static final Color NO_FILL = new Color(0, 0, 0, 0);
	/** A word about a person stands this far above their head. */
	private static final int ABOVE = 40;

	private final Client client;
	private final PlannerRoutePlugin plugin;
	private final PlannerRouteConfig config;
	private final ModelOutlineRenderer outlines;
	private final Scene scene;
	private final Starts starts;
	private final Marks marks;

	@Inject
	SceneOverlay(Client client, PlannerRoutePlugin plugin, PlannerRouteConfig config, ModelOutlineRenderer outlines, Scene scene, Starts starts, Marks marks)
	{
		super(plugin);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.outlines = outlines;
		this.scene = scene;
		this.starts = starts;
		this.marks = marks;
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
				// Who starts a quest is blue: StartOverlay draws that one.
				if (!starts.marks(n) && there(n))
				{
					outlines.drawOutline(n, 2, exact, 2);
				}
				marked = true;
			}
		}
		if (config.people())
		{
			// Who drops the thing to get. Thin while one of it lies on the floor: that comes first.
			boolean thin = scene.preyThin();
			Color colour = thin ? new Color(exact.getRed(), exact.getGreen(), exact.getBlue(), exact.getAlpha() * 2 / 5) : exact;
			for (NPC n : scene.prey())
			{
				if (!there(n))
				{
					continue;
				}
				outlines.drawOutline(n, thin ? 1 : 2, colour, 2);
				marked |= !thin;
			}
		}
		if (config.objects())
		{
			for (TileObject o : scene.objects())
			{
				if (!starts.marks(o))
				{
					outlines.drawOutline(o, 2, exact, 2);
				}
				marked = true;
			}
		}
		if (config.groundItems())
		{
			Map<LocalPoint, Map<String, Integer>> names = new LinkedHashMap<>();
			for (Scene.Ground i : scene.items())
			{
				outlines.drawOutline(i.layer, i.item, 2, exact, 2);
				// With how many lie there: several heaps of one thing on a tile are counted together.
				names.computeIfAbsent(i.layer.getLocalLocation(), k -> new LinkedHashMap<>()).merge(i.name == null ? "this" : i.name, Math.max(1, i.item.getQuantity()), Bag::plus);
				marked |= i.now;
			}
			names.forEach((p, all) -> tile(g, p, exact, take(all)));
		}
		// The door, ladder or boat that is next on the way is to use now, so it has the same colour.
		for (Marks.Seen m : marks.now())
		{
			// With what to click and what to choose where it is a ride: "Captain Tobias: Musa Point".
			outline(g, m, exact, 2, 2, m.mark.ride != null ? m.mark.ride : m.mark.label);
		}
		// What the steps after this one are about: thin and light grey. Nothing leads to it.
		if (config.coming())
		{
			for (Marks.Seen m : marks.coming())
			{
				// Where a quest starts that is not begun: blue. Where monsters are: red-orange.
				outline(g, m, m.mark.start != null ? config.startColour() : m.mark.warn ? Mark.WARNING : config.comingColour(), 1, 1, m.mark.label);
			}
		}
		Spot spot = plugin.marked();
		if (config.tile() && !marked && spot != null)
		{
			for (LocalPoint p : scene.places())
			{
				if (spot.exact)
				{
					// Where a quest starts: the same tile, in blue and with the quest's name.
					String start = starts.present() ? starts.word() : null;
					tile(g, p, start == null ? exact : config.startColour(), start == null ? "Here" : start);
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

	/** Whether the person or monster is still in the game. One that has just died or left stays in our lists until the next look, and drawing it is an error in the client. */
	static boolean there(NPC n)
	{
		return n.getTransformedComposition() != null;
	}

	/** "Take 3 Bones, Feather": the amount where more than one lies there. */
	static String take(Map<String, Integer> all)
	{
		List<String> said = new ArrayList<>();
		all.forEach((name, n) -> said.add((n > 1 ? n + " " : "") + name));
		return "Take " + String.join(", ", said);
	}

	/** One thing that Marks found. Each kind has its switch, as for the present step. Stairs and ladders say which way: up or down. */
	private void outline(Graphics2D g, Marks.Seen m, Color colour, int width, int feather, String text)
	{
		if (m.person != null && !there(m.person))
		{
			return;
		}
		if (m.person != null && config.people())
		{
			outlines.drawOutline(m.person, width, colour, feather);
			Point at = text == null ? null : m.person.getCanvasTextLocation(g, text, m.person.getLogicalHeight() + ABOVE);
			if (at != null)
			{
				OverlayUtil.renderTextLocation(g, at, text, colour);
			}
		}
		else if (m.object != null && config.objects())
		{
			outlines.drawOutline(m.object, width, colour, feather);
			if (text != null && m.object.getLocalLocation() != null)
			{
				label(g, m.object.getLocalLocation(), colour, text);
			}
		}
		else if (m.item != null && config.groundItems())
		{
			outlines.drawOutline(m.layer, m.item, width, colour, feather);
		}
		else if (m.place != null && config.tile())
		{
			Polygon poly = Perspective.getCanvasTilePoly(client, m.place);
			if (poly != null)
			{
				OverlayUtil.renderPolygon(g, poly, colour, NO_FILL, THIN);
			}
		}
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
