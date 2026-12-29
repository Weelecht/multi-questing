package com.osrsquestplanner;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

/** Starts a developer RuneLite with this plugin: "gradlew run". */
public class RunClient
{
	@SuppressWarnings("unchecked")
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(PlannerRoutePlugin.class);
		RuneLite.main(args);
	}
}
