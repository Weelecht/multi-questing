package com.osrsquestplanner;

import com.osrsquestplanner.connect.ShortestPathConnection;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Collection;
import java.util.Set;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;

/** The way to the current step: a path from the Shortest Path plugin if it is there, else the game's arrow, and a mark on the world map. */
@Slf4j
class WayFinder
{
	private final Client client;
	private final ShortestPathConnection shortestPath;
	private final WorldMapPointManager worldMap;
	private final PlannerRouteConfig config;

	/** Only what we put there ourselves is taken away again. */
	private boolean arrow;
	private WorldMapPoint mark;
	/** Where to draw a path to, as soon as it is known which teleports to leave out. */
	private Spot waiting;
	/** Where the path on screen goes, or null. */
	private Spot drawn;
	private String why = "";

	@Inject
	WayFinder(Client client, ShortestPathConnection shortestPath, WorldMapPointManager worldMap, PlannerRouteConfig config)
	{
		this.client = client;
		this.shortestPath = shortestPath;
		this.worldMap = worldMap;
		this.config = config;
	}

	/** @return whether there was a path of ours */
	boolean clear()
	{
		return clear(null);
	}

	/** keep: a path to this place stays as it is, so that it does not blink. Null for none. */
	boolean clear(Spot keep)
	{
		boolean had = false;
		if (keep == null || !keep.same(waiting != null ? waiting : drawn))
		{
			waiting = null;
			drawn = null;
			had = shortestPath.clear();
		}
		if (arrow)
		{
			client.clearHintArrow();
			arrow = false;
		}
		if (mark != null)
		{
			worldMap.remove(mark);
			mark = null;
		}
		return had;
	}

	/** The path comes with draw. */
	void show(Spot spot, String label)
	{
		clear();
		if (spot == null)
		{
			return;
		}
		WorldPoint target = new WorldPoint(spot.x, spot.y, spot.plane);
		if (config.worldMap())
		{
			mark = WorldMapPoint.builder().worldPoint(target).image(dot(spot.exact ? config.exactColour() : config.aboutColour(), spot.exact)).snapToEdge(true).jumpOnClick(true)
				.name("Multi questing").tooltip((spot.exact ? "" : "About here: ") + label).build();
			worldMap.add(mark);
		}
		if (config.path() && shortestPath.there())
		{
			waiting = spot;
			why = "";
		}
		else if (config.arrow() && spot.exact)
		{
			point(target);
			tell(spot, arrow ? "the game's arrow" : "no arrow, the place is not in this area");
		}
		else
		{
			tell(spot, "no path and no arrow");
		}
	}

	/** Only the path, for a step that Quest Helper marks without drawing the way to it. */
	void path(Spot spot)
	{
		if (config.path() && shortestPath.there() && !spot.same(waiting != null ? waiting : drawn))
		{
			waiting = spot;
			why = ", because Quest Helper draws none";
		}
	}

	/** Ask for the path that waits, if there is one. without: the free teleports that it should not use. */
	void draw(Set<Cooldown> without)
	{
		Spot spot = waiting;
		if (spot != null)
		{
			waiting = null;
			drawn = spot;
			shortestPath.path(new WorldPoint(spot.x, spot.y, spot.plane), Cooldown.settings(without));
			tell(spot, "path asked from Shortest Path" + why);
		}
	}

	private static void tell(Spot spot, String how)
	{
		log.debug("Way to {} place {},{},{}: {}", spot.exact ? "exact" : "approximate", spot.x, spot.y, spot.plane, how);
	}

	private void point(WorldPoint target)
	{
		if (client.getTopLevelWorldView() != null && client.getTopLevelWorldView().isInstance())
		{
			Collection<WorldPoint> copies = WorldPoint.toLocalInstance(client.getTopLevelWorldView(), target);
			LocalPoint p = copies.isEmpty() ? null : LocalPoint.fromWorld(client.getTopLevelWorldView(), copies.iterator().next());
			if (p != null)
			{
				client.setHintArrow(p);
				arrow = true;
			}
			return;
		}
		client.setHintArrow(target);
		arrow = true;
	}

	/** Exact: a filled dot. Approximate: an open ring. */
	static BufferedImage dot(Color colour, boolean exact)
	{
		BufferedImage i = new BufferedImage(18, 18, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = i.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(Color.BLACK);
		g.setStroke(new BasicStroke(exact ? 3 : 5));
		g.drawOval(3, 3, 11, 11);
		g.setColor(colour);
		if (exact)
		{
			g.fillOval(3, 3, 12, 12);
		}
		else
		{
			g.setStroke(new BasicStroke(3));
			g.drawOval(3, 3, 11, 11);
		}
		g.dispose();
		return i;
	}
}
