package com.osrsquestplanner;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.event.MouseEvent;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.worldmap.WorldMap;
import net.runelite.api.worldmap.WorldMapData;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseListener;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/** The next steps on the game's big map: numbered signs and the walks between them, like the web page's map. Point at a sign to read what it is, click it to move the map there. */
class WorldMapSteps extends Overlay
{
	/** Signs stay this far inside the edge of the map. */
	private static final int EDGE = 14;
	/** A sign that was drawn longer ago than this is not on screen any more: the map was closed. */
	private static final long FRESH = 200_000_000L;

	private final Client client;
	private final PlannerRoutePlugin plugin;
	private final PlannerRouteConfig config;
	private final ClientThread clientThread;
	private final TooltipManager tooltips;
	/** The sign under the mouse, or null. */
	private volatile Target target;

	private static class Target
	{
		private final Rectangle on;
		private final WorldPoint to;
		private final long drawn = System.nanoTime();

		private Target(Rectangle on, WorldPoint to)
		{
			this.on = on;
			this.to = to;
		}
	}

	/** Moves only the map on screen, as the game's own search does. Every other click goes on to the game. */
	final MouseListener mouse = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			Target t = target;
			if (t != null && e.getButton() == MouseEvent.BUTTON1 && t.on.contains(e.getPoint()) && System.nanoTime() - t.drawn < FRESH)
			{
				e.consume();
				clientThread.invoke(() ->
				{
					WorldMap map = client.getWorldMap();
					if (map != null)
					{
						map.setWorldMapPositionTarget(t.to);
					}
				});
			}
			return e;
		}
	};

	/** Which part of the world is on screen, and how large. The same sums as RuneLite's own WorldMapOverlay, but not rounded to whole pixels. */
	private static class View
	{
		private final Rectangle on;
		private final double left;
		private final double bottom;
		private final double zoom;
		private final WorldMapData data;

		private View(Rectangle on, WorldMap map)
		{
			this.on = on;
			zoom = map.getWorldMapZoom();
			data = map.getWorldMapData();
			Point middle = map.getWorldMapPosition();
			left = middle.getX() - (int) Math.ceil(on.width / zoom) / 2;
			bottom = middle.getY() - (int) Math.ceil(on.height / zoom) / 2;
		}

		private double x(int tile)
		{
			return on.x + (tile - left + 0.5) * zoom;
		}

		private double y(int tile)
		{
			return on.y + on.height - (tile - bottom + 0.5) * zoom;
		}
	}

	private static class Placed
	{
		private int x;
		private int y;
		private Ahead.Sign sign;
		/** Where on this map it stands: the way in for a place underground. */
		private WorldPoint at;
		private boolean edge;
		private final TreeMap<Integer, Line> steps = new TreeMap<>();
	}

	@Inject
	WorldMapSteps(Client client, PlannerRoutePlugin plugin, PlannerRouteConfig config, ClientThread clientThread, TooltipManager tooltips)
	{
		super(plugin);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.clientThread = clientThread;
		this.tooltips = tooltips;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.MANUAL);
		drawAfterInterface(InterfaceID.WORLDMAP);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		target = null;
		Ahead ahead = plugin.ahead();
		Widget box = client.getWidget(InterfaceID.Worldmap.MAP_CONTAINER);
		WorldMap map = client.getWorldMap();
		if (!config.worldMap() || ahead.signs.isEmpty() || box == null || map == null || map.getWorldMapData() == null || map.getWorldMapPosition() == null || map.getWorldMapZoom() <= 0)
		{
			return null;
		}
		View view = new View(box.getBounds(), map);
		Shape clip = g.getClip();
		Stroke stroke = g.getStroke();
		Object smooth = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		Area open = open(view.on);
		g.setClip(open);
		for (int i = ahead.legs.size() - 1; i >= 0; i--)
		{
			walk(g, view, ahead.legs.get(i));
		}
		Point mouse = client.getMouseCanvasPosition();
		boolean inside = mouse != null && !client.isMenuOpen() && open.contains(mouse.getX(), mouse.getY());
		Placed over = null;
		Rectangle size = null;
		List<Placed> placed = place(ahead, view);
		// The next step last, so that it lies on top.
		for (int i = placed.size() - 1; i >= 0; i--)
		{
			Placed p = placed.get(i);
			Rectangle r = p.sign.start != null ? MapLook.start(g, p.x, p.y, p.edge, true) : MapLook.sign(g, p.x, p.y, Ahead.label(p.steps.keySet()), p.sign, false, p.edge, true);
			if (inside && r.contains(mouse.getX(), mouse.getY()))
			{
				over = p;
				size = r;
			}
		}
		if (over != null)
		{
			tooltips.add(new Tooltip(over.sign.start != null ? Hint.start(over.sign, plugin.here()) : Hint.of(over.steps, over.sign.spot, plugin.here())));
			target = new Target(size, over.at);
		}
		g.setClip(clip);
		g.setStroke(stroke);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, smooth == null ? RenderingHints.VALUE_ANTIALIAS_DEFAULT : smooth);
		return null;
	}

	/** The map without the small overview and the list of maps, when those are open on top of it. */
	private Area open(Rectangle on)
	{
		Area out = new Area(on);
		for (int id : new int[]{InterfaceID.Worldmap.OVERVIEW_CONTAINER, InterfaceID.Worldmap.MAPLIST_BOX_GRAPHIC0})
		{
			Widget w = client.getWidget(id);
			if (w != null && !w.isHidden() && w.getBounds() != null)
			{
				out.subtract(new Area(w.getBounds()));
			}
		}
		return out;
	}

	/** Where each sign goes. A place underground that is not on the open map gets its way in. One outside the screen stands at the edge, in its direction. */
	private static List<Placed> place(Ahead ahead, View view)
	{
		List<Placed> out = new ArrayList<>();
		double halfWidth = view.on.width / 2.0 - EDGE;
		double halfHeight = view.on.height / 2.0 - EDGE;
		for (Ahead.Sign s : ahead.signs)
		{
			int[] at = view.data.surfaceContainsPosition(s.spot.x, s.spot.y) ? new int[]{s.spot.x, s.spot.y} : s.spot.top;
			if (at == null || !view.data.surfaceContainsPosition(at[0], at[1]) || halfWidth <= 0 || halfHeight <= 0)
			{
				continue;
			}
			double dx = view.x(at[0]) - view.on.getCenterX();
			double dy = view.y(at[1]) - view.on.getCenterY();
			double over = Math.max(Math.abs(dx) / halfWidth, Math.abs(dy) / halfHeight);
			boolean edge = over > 1;
			int x = (int) Math.round(view.on.getCenterX() + dx / Math.max(1, over));
			int y = (int) Math.round(view.on.getCenterY() + dy / Math.max(1, over));
			if (edge && s.start != null)
			{
				x = (int) Math.max(view.on.x + MapLook.START_HALF, Math.min(view.on.getMaxX() - MapLook.START_HALF, x));
			}
			Placed same = null;
			for (Placed o : out)
			{
				same = same == null && s.start == null && o.sign.start == null && Math.abs(o.x - x) < 17 && Math.abs(o.y - y) < 15 ? o : same;
			}
			if (same == null)
			{
				same = new Placed();
				same.x = x;
				same.y = y;
				same.sign = s;
				same.at = new WorldPoint(at[0], at[1], 0);
				same.edge = edge;
				out.add(same);
			}
			same.steps.putAll(s.steps);
		}
		return out;
	}

	private static void walk(Graphics2D g, View view, List<WorldPoint> squares, Ahead.Leg leg)
	{
		Path2D line = new Path2D.Double();
		List<double[]> drawn = new ArrayList<>();
		WorldPoint last = null;
		double[] lastAt = null;
		boolean on = false;
		for (WorldPoint w : squares)
		{
			double[] at = {view.x(w.getX()), view.y(w.getY())};
			// A little outside as well, so that the line runs on to the edge.
			boolean seen = at[0] > view.on.x - 20 && at[0] < view.on.getMaxX() + 20 && at[1] > view.on.y - 20 && at[1] < view.on.getMaxY() + 20
				&& view.data.surfaceContainsPosition(w.getX(), w.getY());
			if (seen && lastAt != null && Math.max(Math.abs(w.getX() - last.getX()), Math.abs(w.getY() - last.getY())) <= MinimapOverlay.STRIDE)
			{
				if (!on)
				{
					line.moveTo(lastAt[0], lastAt[1]);
				}
				line.lineTo(at[0], at[1]);
				drawn.add(new double[]{at[0], at[1], at[0] - lastAt[0], at[1] - lastAt[1]});
				on = true;
			}
			else
			{
				on = false;
			}
			last = w;
			lastAt = seen ? at : null;
		}
		if (drawn.isEmpty())
		{
			return;
		}
		MapLook.line(g, line, leg, true);
		Rectangle size = line.getBounds();
		if (Math.max(size.width, size.height) > 40)
		{
			double[] mid = drawn.get(drawn.size() / 2);
			MapLook.head(g, mid[0], mid[1], mid[2], mid[3], leg);
		}
	}

	private void walk(Graphics2D g, View view, Ahead.Leg leg)
	{
		walk(g, view, plugin.walk(leg), leg);
	}
}
