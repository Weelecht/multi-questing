package com.osrsquestplanner.connect;

import java.util.Map;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;

/**
 * A link to one other plugin, by RuneLite's messages between plugins only. Nothing here needs the other plugin: without it there is
 * nobody to talk to, and nothing is sent. A new connection is a new class beside this one, with its own switch in the settings.
 */
public abstract class Connection
{
	/** What we call ourselves in messages. */
	public static final String US = "Multi questing";

	private final EventBus eventBus;
	private final PluginManager plugins;
	private final String namespace;
	private final String name;

	/** name: the other plugin's name in RuneLite's list; namespace: the one it uses for its messages. */
	Connection(EventBus eventBus, PluginManager plugins, String namespace, String name)
	{
		this.eventBus = eventBus;
		this.plugins = plugins;
		this.namespace = namespace;
		this.name = name;
	}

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
