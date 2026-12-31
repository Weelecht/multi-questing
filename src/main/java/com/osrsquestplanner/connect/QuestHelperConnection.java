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
	/** In our "start" message, for the bridge alone: show Quest Helper's own page of the quest as well. */
	public static final String PAGE = "page";
	/** In our "start" message, for the bridge alone: draw your own path to the step again, if you draw one. Ours had taken its place. */
	public static final String PATH = "path";

	private final ConfigManager settings;
	private final Queue<Optional<String>> selected = new ConcurrentLinkedQueue<>();
	private volatile String step;
	/** From the bridge alone: which step that is. { its place among the helper's steps, how many steps the helper has, a mark of their order }, with the helper's name. */
	private volatile int[] place;
	private volatile String placeOf;

	@Inject
	QuestHelperConnection(EventBus eventBus, PluginManager plugins, ConfigManager settings)
	{
		super(eventBus, plugins, NAMESPACE, "Quest Helper");
		this.settings = settings;
	}

	public void show(String quest)
	{
		show(quest, false);
	}

	/**
	 * page: bring up Quest Helper's own page of the quest in the side bar as well. That is our own word in the message, which only the
	 * bridge in our developer client knows: Quest Helper's pull request has no such thing, and whoever does not know it lets it pass.
	 */
	public void show(String quest, boolean page)
	{
		show(quest, page, false);
	}

	/** path: Quest Helper draws its own path to the step again, if the player set it to draw one. Also our own word, for the bridge alone. */
	public void show(String quest, boolean page, boolean path)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("quest", quest);
		data.put("source", US);
		if (page)
		{
			data.put(PAGE, true);
		}
		if (path)
		{
			data.put(PATH, true);
		}
		send("start", data);
	}

	/**
	 * Close this quest, if it is the one that is open: the plan does something that is not for Quest Helper now. A message of our own,
	 * which only the bridge in our developer client knows. Quest Helper's pull requests have no such thing, so the one on the Plugin
	 * Hub lets it pass, and the box asks the player to close the quest there by hand.
	 */
	public void stop(String quest)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("quest", quest);
		data.put("source", US);
		send("stop", data);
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
			place = null;
		}
		else if (STEP_NAMESPACE.equals(m.getNamespace()) && STEP.equals(m.getName()))
		{
			step = words(m, "text");
			Object n = m.getData().get("n");
			Object of = m.getData().get("of");
			Object sum = m.getData().get("sum");
			placeOf = words(m, "quest");
			place = n instanceof Integer && of instanceof Integer && sum instanceof Integer && placeOf != null ? new int[]{(Integer) n, (Integer) of, (Integer) sum} : null;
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

	/**
	 * Which of the helper's steps it shows, counted the way our own list of its steps counts them, or -1 when nobody says so or the helper
	 * in the game is built differently from that list. names: what Quest Helper calls the quest; walk: how many steps our list has and the
	 * mark of their order.
	 */
	public int place(java.util.List<String> names, int[] walk)
	{
		int[] p = place;
		String of = placeOf;
		return p != null && of != null && names != null && names.contains(of) && walk != null && walk.length == 2 && p[1] == walk[0] && p[2] == walk[1] && p[0] >= 0 && p[0] < p[1] ? p[0] : -1;
	}

	public void forget()
	{
		selected.clear();
		step = null;
		place = null;
	}

	/** How thick it draws the outline around its target: 4 unless the player chose otherwise. Only read, never changed. */
	public int outline()
	{
		String s = settings.getConfiguration(NAMESPACE, "outlineThickness");
		try
		{
			return s == null ? 4 : Math.max(0, Math.min(50, Integer.parseInt(s.trim())));
		}
		catch (NumberFormatException e)
		{
			return 4;
		}
	}

	/** Whether it draws its own path with Shortest Path. Only read, never changed. */
	public boolean drawsPaths()
	{
		return "true".equals(settings.getConfiguration(NAMESPACE, "useShortestPath"));
	}
}
