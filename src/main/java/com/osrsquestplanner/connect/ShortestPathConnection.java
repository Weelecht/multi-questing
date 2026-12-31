package com.osrsquestplanner.connect;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.PluginManager;

/**
 * Asks the Shortest Path plugin to draw a path from the player to a place, or to work one out between two places without drawing it.
 * A question can leave out a kind of teleport. Shortest Path has one set of settings for everything, and reads it when it starts on questions
 * while idle. So questions that leave out the same go together, and the others wait. All on the client thread.
 *
 * The same message can say how the path looks: its colour, and that it is a line. Shortest Path keeps that beside the player's own
 * settings, in memory only, until the path is cleared: nothing of the player's is changed or saved.
 */
@Singleton
public class ShortestPathConnection extends Connection
{
	private static final String NAMESPACE = "shortestpath";
	/** Before our own ids: other plugins ask questions too, and everyone hears every answer. */
	private static final String MINE = "planner-route:";
	/** Settings stay as they were sent until others are sent. Shortest Path does not know this one, so with it alone all are the player's own. */
	private static final String NOTHING = "plannerRoute";
	/** Ticks to wait for an answer that does not come. */
	private static final int PATIENCE = 25;
	/** Ticks that a path on screen may take. */
	private static final int DRAWING = 3;
	/** Ticks between two times that our path is drawn again because somebody else's came over it: the two never take turns faster. */
	private static final int AGAIN = 5;

	/** The answer to a question. */
	public static class Walk
	{
		public final String id;
		/** Empty when it cannot be reached. */
		public final List<WorldPoint> squares;
		/** False when the search failed: then there may well be a way. */
		public final boolean answered;
		/** In Shortest Path's words. */
		public final String reason;
		/** As far as it gets, also when that is not all the way. */
		public final List<WorldPoint> path;
		/** The transports on it: a map for each. */
		public final List<?> transports;
		/** The nearest it gets, or null. */
		public final WorldPoint closest;
		/** In ticks. */
		public final int cost;

		private Walk(String id, Map<String, Object> data)
		{
			this.id = id;
			Object way = data.get("path");
			path = way instanceof List ? ((List<?>) way).stream().filter(WorldPoint.class::isInstance).map(WorldPoint.class::cast).collect(Collectors.toList()) : Collections.emptyList();
			squares = Boolean.TRUE.equals(data.get("reached")) ? path : Collections.emptyList();
			transports = data.get("transports") instanceof List ? (List<?>) data.get("transports") : Collections.emptyList();
			closest = data.get("closest") instanceof WorldPoint ? (WorldPoint) data.get("closest") : null;
			cost = data.get("cost") instanceof Integer ? Math.max(0, (Integer) data.get("cost")) : 0;
			reason = String.valueOf(data.get("reason"));
			answered = !squares.isEmpty() || "SEARCH_EXHAUSTED".equals(reason) || "CUTOFF_REACHED".equals(reason) || "TARGET_REACHED".equals(reason) || "INVALID".equals(reason);
		}
	}

	private static class Question
	{
		private final String id;
		private final WorldPoint from;
		private final WorldPoint to;
		private final Set<String> off;

		private Question(String id, WorldPoint from, WorldPoint to, Set<String> off)
		{
			this.id = id;
			this.from = from;
			this.to = to;
			this.off = off;
		}
	}

	private final Map<String, Queue<Walk>> answers = new HashMap<>();
	private final Map<String, Question> waiting = new LinkedHashMap<>();
	/** Asked and not answered yet, by the name we gave this time. */
	private final Map<String, Question> flying = new LinkedHashMap<>();
	private int serial;
	private int now;
	private int askedAt;
	private boolean ours;
	/** What the path on screen leaves out, what the questions under way leave out, and what we sent last. */
	private Set<String> shown = Collections.emptySet();
	private Set<String> asking = Collections.emptySet();
	private Set<String> sent = Collections.emptySet();
	/** Until when a path on screen may still be worked out: until then our settings are not read. */
	private int drawing;
	private boolean spoiled;
	/** How our path is to look, in Shortest Path's own words for its settings. Empty for the look that the player chose there. */
	private Map<String, Object> look = Collections.emptyMap();
	/** The look that Shortest Path has from us now. */
	private Map<String, Object> sentLook = Collections.emptyMap();
	/** The path on screen is Quest Helper's own, for the quest that the plan is on: it looks like ours. */
	private boolean theirs;
	/** A message of our own is on its way. Everyone hears every message, and so do we. */
	private boolean sending;
	/** Somebody else put a path over ours or took ours away, and when ours was last drawn again for that. */
	private boolean foreign;
	private int againAt = -AGAIN;

	@Inject
	ShortestPathConnection(EventBus eventBus, PluginManager plugins)
	{
		super(eventBus, plugins, NAMESPACE, "Shortest Path");
	}

	/**
	 * @param id   starts with who asks and a colon, see {@link #next}
	 * @param from null for where the player is. Shortest Path knows that best, also on a boat or in a house
	 * @param off  settings of Shortest Path to switch off for this question
	 */
	public void ask(String id, WorldPoint from, WorldPoint to, Set<String> off)
	{
		flying.values().removeIf(q -> q.id.equals(id));
		waiting.remove(id);
		waiting.put(id, new Question(id, from, to, off));
		go();
	}

	/** Forget the questions of one who asks. */
	public void drop(String who)
	{
		flying.values().removeIf(q -> q.id.startsWith(who));
		waiting.values().removeIf(q -> q.id.startsWith(who));
		answers.remove(who);
	}

	/**
	 * How the path looks that we ask for: this colour, as a line, in the world, on the minimap and on the world map. Null for the look
	 * that the player chose in Shortest Path. theirs: the path on screen is one that Quest Helper asks for while the plan is on that
	 * quest, and looks the same. Said to Shortest Path with the path, never written into its settings.
	 */
	public void look(Color colour, boolean theirs)
	{
		Map<String, Object> wish = new HashMap<>();
		if (colour != null)
		{
			wish.put("colourPath", colour);
			wish.put("pathStyle", "Lines");
		}
		look = wish;
		this.theirs = theirs;
		// With the settings that are there now: only the look changes, and only when it is another one.
		settings(sent);
	}

	private Map<String, Object> lookNow()
	{
		return ours || theirs ? look : Collections.emptyMap();
	}

	@Override
	void send(String message, Map<String, Object> data)
	{
		sending = true;
		try
		{
			super.send(message, data);
		}
		finally
		{
			sending = false;
		}
	}

	/** Send what can be sent now. */
	public void go()
	{
		if (!flying.isEmpty() && !asking.equals(shown) && waiting.values().stream().anyMatch(q -> q.off.equals(shown)))
		{
			// The way of the player comes next: nothing more before it.
			return;
		}
		if (flying.isEmpty())
		{
			if (waiting.isEmpty())
			{
				settings(shown);
				return;
			}
			if (waiting.values().stream().anyMatch(q -> q.off.equals(shown)))
			{
				asking = shown;
			}
			else if (now < drawing)
			{
				return;
			}
			else
			{
				asking = waiting.values().iterator().next().off;
			}
			settings(asking);
			askedAt = now;
		}
		for (Question q : new ArrayList<>(waiting.values()))
		{
			if (!q.off.equals(asking))
			{
				continue;
			}
			waiting.remove(q.id);
			String name = MINE + q.id + "#" + ++serial;
			flying.put(name, q);
			Map<String, Object> data = new HashMap<>();
			data.put("id", name);
			if (q.from != null)
			{
				data.put("start", q.from);
			}
			data.put("target", q.to);
			send("query", data);
		}
	}

	private void settings(Set<String> off)
	{
		Map<String, Object> how = lookNow();
		if (!off.equals(sent) || !how.equals(sentLook))
		{
			// Only settings: the path on screen stays as it is.
			Map<String, Object> data = new HashMap<>();
			data.put("config", config(off, how));
			send("path", data);
			sent = off;
			sentLook = how;
		}
	}

	private static Map<String, Object> config(Set<String> off, Map<String, Object> how)
	{
		Map<String, Object> config = new HashMap<>(how);
		config.put(NOTHING, true);
		off.forEach(o -> config.put(o, false));
		return config;
	}

	public void tick()
	{
		now++;
		if (!flying.isEmpty() && now - askedAt > PATIENCE)
		{
			flying.clear();
		}
		go();
	}

	/** @return whether it was an answer to us */
	public boolean hear(PluginMessage m)
	{
		if (!sending && NAMESPACE.equals(m.getNamespace()))
		{
			boolean cleared = "clear".equals(m.getName());
			if (cleared)
			{
				// Somebody else, such as Quest Helper, took the path away, and with it all that we had asked of the settings. Said again when due.
				sent = Collections.emptySet();
				sentLook = Collections.emptyMap();
			}
			// While our own path is on screen, the plan leads. Quest Helper may still have a quest open that the plan has left, and set
			// to draw its own way it puts that over ours, or takes ours away when it closes. Then ours is drawn again: see spoiled().
			foreign |= ours && (cleared || ("path".equals(m.getName()) && m.getData() != null && m.getData().get("target") != null));
		}
		Object id = !NAMESPACE.equals(m.getNamespace()) || !"result".equals(m.getName()) || m.getData() == null ? null : m.getData().get("id");
		if (!(id instanceof String) || !((String) id).startsWith(MINE))
		{
			return false;
		}
		Question q = flying.remove(id);
		if (q == null)
		{
			// Of a question that was dropped, or asked again.
			return true;
		}
		if ("CANCELLED".equals(m.getData().get("reason")))
		{
			// This says nothing about the way: a new path came on screen, not one of ours.
			spoiled |= ours && !asking.equals(shown);
			drawing = now + DRAWING;
			waiting.putIfAbsent(q.id, q);
			go();
			return true;
		}
		// Questions are answered after the path on screen.
		drawing = now;
		answers.computeIfAbsent(q.id.substring(0, q.id.indexOf(':') + 1), x -> new ArrayDeque<>()).add(new Walk(q.id, m.getData()));
		return true;
	}

	/** The next answer to the one who asks, or null when there is none now. */
	public Walk next(String who)
	{
		Queue<Walk> mine = answers.get(who);
		return mine == null ? null : mine.poll();
	}

	/**
	 * Whether the path on screen is not ours any more although we asked for one: it was worked out again just while a teleport was left
	 * out for a question, or somebody else put theirs over it or cleared it. Says so once, and for somebody else's path not more often
	 * than every few ticks, so that two plugins never take turns.
	 */
	public boolean spoiled()
	{
		boolean was = spoiled;
		spoiled = false;
		if (foreign && ours && now - againAt >= AGAIN)
		{
			foreign = false;
			againAt = now;
			was = true;
		}
		return was;
	}

	/** Forget all questions, and leave Shortest Path with the player's own settings. */
	public void stop()
	{
		waiting.clear();
		flying.clear();
		answers.clear();
		shown = Collections.emptySet();
		theirs = false;
		settings(shown);
	}

	/** off: settings of Shortest Path to switch off for this path. */
	public void path(WorldPoint target, Set<String> off)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("target", target);
		// Ours from here on, so with our look.
		Map<String, Object> how = look;
		if (!off.isEmpty() || !sent.isEmpty() || !how.isEmpty() || !sentLook.isEmpty())
		{
			data.put("config", config(off, how));
		}
		// It cancels all questions. Those are asked again after it.
		Map<String, Question> again = new LinkedHashMap<>();
		flying.values().forEach(q -> again.put(q.id, q));
		waiting.forEach(again::put);
		waiting.clear();
		waiting.putAll(again);
		flying.clear();
		shown = new HashSet<>(off);
		sent = shown;
		sentLook = how;
		drawing = now + DRAWING;
		spoiled = false;
		foreign = false;
		ours = true;
		send("path", data);
	}

	/** Take away the path, if we asked for one. @return whether there was one */
	public boolean clear()
	{
		if (!ours)
		{
			return false;
		}
		ours = false;
		foreign = false;
		shown = Collections.emptySet();
		sent = shown;
		sentLook = Collections.emptyMap();
		send("clear", new HashMap<>());
		return true;
	}
}
