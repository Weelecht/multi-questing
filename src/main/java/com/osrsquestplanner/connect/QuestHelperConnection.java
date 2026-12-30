package com.osrsquestplanner.connect;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.PluginManager;

/**
 * Asks Quest Helper to show a quest, and hears which one it shows. The messages are those of its pull requests 2756 ("start") and 2846
 * ("selected"). Quest Helper on the Plugin Hub has neither yet (both were still open on 30 December 2026), so there nobody answers: the
 * player opens the quest in Quest Helper by hand, and the plugin says which one. The bridge in our developer client answers for it
 * (runelite/client).
 */
@Singleton
public class QuestHelperConnection extends Connection
{
	private static final String NAMESPACE = "questhelper";
	/** From the bridge alone: the words of the step that Quest Helper shows now. */
	public static final String STEP_NAMESPACE = "plannerroute";
	public static final String STEP = "questHelperStep";

	private final ConfigManager settings;
	private final Queue<Optional<String>> selected = new ConcurrentLinkedQueue<>();
	private volatile String step;

	@Inject
	QuestHelperConnection(EventBus eventBus, PluginManager plugins, ConfigManager settings)
	{
		super(eventBus, plugins, NAMESPACE, "Quest Helper");
		this.settings = settings;
	}

	public void show(String quest)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("quest", quest);
		data.put("source", US);
		send("start", data);
	}

	public void hear(PluginMessage m)
	{
		if (m.getData() == null)
		{
			return;
		}
		if (NAMESPACE.equals(m.getNamespace()) && "selected".equals(m.getName()))
		{
			selected.add(Optional.ofNullable(words(m, "quest")));
			step = null;
		}
		else if (STEP_NAMESPACE.equals(m.getNamespace()) && STEP.equals(m.getName()))
		{
			step = words(m, "text");
		}
	}

	private static String words(PluginMessage m, String key)
	{
		Object o = m.getData().get(key);
		return o instanceof String ? (String) o : null;
	}

	/** The next thing it said about the quest it shows: a name, or empty for none. Null when it said nothing more. */
	public Optional<String> next()
	{
		return selected.poll();
	}

	/** The words of the step it shows, or null when we do not know. */
	public String step()
	{
		return step;
	}

	public void forget()
	{
		selected.clear();
		step = null;
	}

	/** Whether it draws its own path with Shortest Path. Only read, never changed. */
	public boolean drawsPaths()
	{
		return "true".equals(settings.getConfiguration(NAMESPACE, "useShortestPath"));
	}
}
