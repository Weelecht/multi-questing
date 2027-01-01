package com.osrsquestplanner;

import net.runelite.api.Client;
import net.runelite.api.widgets.Widget;

/** The game's own windows. Only looked at. */
final class Windows
{
	private Windows()
	{
	}

	/** This window or part of one while it shows, or null. */
	static Widget open(Client client, int id)
	{
		Widget w = client.getWidget(id);
		return w == null || w.isHidden() ? null : w;
	}
}
