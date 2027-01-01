package com.osrsquestplanner;

import net.runelite.api.Client;
import net.runelite.client.ui.overlay.*;

/** Something that we draw over the game at a place of our own choice, not in a box. Only paint. */
abstract class Drawing extends Overlay
{
	final Client client;
	final PlannerRoutePlugin plugin;
	final PlannerRouteConfig config;

	Drawing(Client client, PlannerRoutePlugin plugin, PlannerRouteConfig config, OverlayLayer layer)
	{
		super(plugin);
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(layer);
	}
}
