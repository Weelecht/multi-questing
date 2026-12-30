package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import javax.inject.Inject;
import net.runelite.api.CameraFocusableEntity;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/**
 * The place on the minimap: a dot when it is exact, a ring when it is approximate. And the next steps as numbered signs with the walks between
 * them.
 */
class MinimapOverlay extends Overlay
{
	/** How far from the middle a sign and a line may be, in pixels: a sign has to stay inside the round map. */
	private static final int SIGNS = 62;
	private static final int LINES = 71;
	private static final int TILE = Perspective.LOCAL_TILE_SIZE;
	/** Squares of a walk further apart than this have a teleport, a ship or a ladder between them: no line there. */
	static final int STRIDE = 2;

	private final Client client;
	private final PlannerRoutePlugin plugin;
	private final PlannerRouteConfig config;
	private final Scene scene;
	private final TooltipManager tooltips;
	/** The mark of the current place, made again only when its colour or kind changes: this is drawn in every frame. */
	private BufferedImage dot;
	private Color dotColour;
	private boolean dotExact;

	/** A sign where it is drawn. */
	private static class Placed
	{
		private int x;
		private int y;
		private Ahead.Sign sign;
		private boolean edge;
		private final TreeMap<Integer, Line> steps = new TreeMap<>();
	}

	@Inject
	MinimapOverlay(Client client, PlannerRoutePlugin plugin, PlannerRouteConfig config, Scene scene, TooltipManager tooltips)
	{
		super(plugin);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.scene = scene;
		this.tooltips = tooltips;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		Shown s = plugin.shown();
		if (s == null || !config.minimap())
		{
			return null;
		}
		Ahead ahead = plugin.ahead();
		WorldView view = client.getTopLevelWorldView();
		CameraFocusableEntity focus = client.getCameraFocusEntity();
		LocalPoint middle = focus == null ? null : focus.getCameraFocus();
		// On a ship the middle is in the ship's own coordinates; then only the current step is marked.
		boolean usable = view != null && middle != null && middle.getWorldView() == WorldView.TOPLEVEL && client.getMinimapZoom() > 0;
		Object smooth = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		Stroke stroke = g.getStroke();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		if (usable && !view.isInstance())
		{
			for (int i = ahead.legs.size() - 1; i >= 0; i--)
			{
				walk(g, view, middle, ahead.legs.get(i));
			}
		}
		Spot spot = plugin.marked();
		if (spot != null)
		{
			boolean exact = spot.exact;
			Color colour = exact ? config.exactColour() : config.aboutColour();
			if (dot == null || exact != dotExact || !colour.equals(dotColour))
			{
				dot = WayFinder.dot(colour, exact);
				dotColour = colour;
				dotExact = exact;
			}
			for (LocalPoint p : scene.places())
			{
				Point at = Perspective.localToMinimap(client, p);
				if (at != null)
				{
					g.drawImage(dot, at.getX() - dot.getWidth() / 2, at.getY() - dot.getHeight() / 2, null);
				}
			}
		}
		if (usable)
		{
			List<Placed> placed = place(ahead, view, middle);
			Point mouse = client.isMenuOpen() ? null : client.getMouseCanvasPosition();
			Placed over = null;
			// The next step last, so that it lies on top.
			for (int i = placed.size() - 1; i >= 0; i--)
			{
				Placed p = placed.get(i);
				Rectangle r = p.sign.start != null ? MapLook.start(g, p.x, p.y, false, false) : MapLook.sign(g, p.x, p.y, Ahead.label(p.steps.keySet()), p.sign, p.sign.spot.plane != view.getPlane(), p.edge, false);
				over = mouse != null && r.contains(mouse.getX(), mouse.getY()) ? p : over;
			}
			if (over != null)
			{
				tooltips.add(new Tooltip(over.sign.start != null ? Hint.start(over.sign, plugin.here()) : Hint.of(over.steps, over.sign.spot, plugin.here())));
			}
		}
		g.setStroke(stroke);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, smooth == null ? RenderingHints.VALUE_ANTIALIAS_DEFAULT : smooth);
		return null;
	}

	/** Pixels on the minimap as a length in the game's own small units. */
	private double reach(int pixels)
	{
		return pixels / client.getMinimapZoom() * TILE;
	}

	/** Where each sign goes. One that is off the map stands at its edge, in the direction to go. Signs that would lie on each other become one. */
	private List<Placed> place(Ahead ahead, WorldView view, LocalPoint middle)
	{
		List<Placed> out = new ArrayList<>();
		double most = reach(SIGNS);
		Spot here = plugin.here();
		for (Ahead.Sign s : ahead.signs)
		{
			LocalPoint p = null;
			boolean edge = false;
			if (view.isInstance())
			{
				for (WorldPoint w : WorldPoint.toLocalInstance(view, new WorldPoint(s.spot.x, s.spot.y, s.spot.plane)))
				{
					LocalPoint l = LocalPoint.fromWorld(view, w);
					p = l != null && Math.hypot(l.getX() - middle.getX(), l.getY() - middle.getY()) <= most ? l : p;
				}
			}
			else
			{
				Spot to = here == null ? null : s.spot.toward(here);
				if (to != null)
				{
					double dx = local(to.x, view.getBaseX()) - middle.getX();
					double dy = local(to.y, view.getBaseY()) - middle.getY();
					double far = Math.hypot(dx, dy);
					edge = far > most;
					double f = edge ? most / far : 1;
					p = new LocalPoint(middle.getX() + (int) (dx * f), middle.getY() + (int) (dy * f), view);
				}
			}
			Point at = p == null ? null : Perspective.localToMinimap(client, p, (int) reach(LINES));
			// At the edge of this small map the signs show where to go, and that is not back to the start.
			if (at == null || (edge && s.start != null))
			{
				continue;
			}
			Placed same = null;
			for (Placed o : out)
			{
				same = same == null && s.start == null && o.sign.start == null && Math.abs(o.x - at.getX()) < 12 && Math.abs(o.y - at.getY()) < 11 ? o : same;
			}
			if (same == null)
			{
				same = new Placed();
				same.x = at.getX();
				same.y = at.getY();
				same.sign = s;
				same.edge = edge;
				out.add(same);
			}
			same.steps.putAll(s.steps);
		}
		return out;
	}

	private static double local(int tile, int base)
	{
		return ((double) tile - base) * TILE + TILE / 2.0;
	}

	/** The part of a walk that is on the minimap. */
	private void walk(Graphics2D g, WorldView view, LocalPoint middle, Ahead.Leg leg)
	{
		double most = reach(LINES);
		Path2D line = new Path2D.Double();
		boolean any = false;
		boolean on = false;
		WorldPoint last = null;
		Point lastAt = null;
		for (WorldPoint w : plugin.walk(leg))
		{
			Point at = null;
			if (w.getPlane() == view.getPlane())
			{
				double x = local(w.getX(), view.getBaseX());
				double y = local(w.getY(), view.getBaseY());
				// Checked here first: far away the numbers would be too large for RuneLite's own check.
				if (Math.hypot(x - middle.getX(), y - middle.getY()) < most)
				{
					at = Perspective.localToMinimap(client, new LocalPoint((int) x, (int) y, view), (int) most + 1);
				}
			}
			if (at != null && lastAt != null && Math.max(Math.abs(w.getX() - last.getX()), Math.abs(w.getY() - last.getY())) <= STRIDE)
			{
				if (!on)
				{
					line.moveTo(lastAt.getX(), lastAt.getY());
				}
				line.lineTo(at.getX(), at.getY());
				on = true;
				any = true;
			}
			else
			{
				on = false;
			}
			last = w;
			lastAt = at;
		}
		if (!any)
		{
			return;
		}
		MapLook.line(g, line, leg, false);
	}
}
