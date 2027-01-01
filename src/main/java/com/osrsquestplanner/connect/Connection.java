package com.osrsquestplanner.connect;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.*;

/**
 * A link to one other plugin, by RuneLite's messages between plugins only. Nothing here needs the other plugin: without it there is
 * nobody to talk to, and nothing is sent. A new connection is a new class beside this one, with its own switch in the settings.
 */
@RequiredArgsConstructor
public abstract class Connection
{
	/** What we call ourselves in messages. */
	public static final String US = "Multi questing";

	private final EventBus eventBus;
	private final PluginManager plugins;
	private final String namespace;
	private final String name;

	/** Whether the other plugin is installed and switched on. */
	public boolean there()
	{
		for (Plugin p : plugins.getPlugins())
		{
			if (name.equals(p.getName()) && plugins.isPluginActive(p))
			{
				return true;
			}
		}
		return false;
	}

	void send(String message, Map<String, Object> data)
	{
		if (there())
		{
			eventBus.post(new PluginMessage(namespace, message, data));
		}
	}
}
