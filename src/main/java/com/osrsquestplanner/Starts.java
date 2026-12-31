package com.osrsquestplanner;

import java.util.Collections;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.TileObject;
import net.runelite.api.coords.LocalPoint;

/**
 * Who or what starts the quest that the plan is about to begin, as found around the player: see QuestStart. Looked up once a game tick,
 * on the client thread; StartOverlay draws it in blue, and SceneOverlay leaves those to it.
 */
@Singleton // the plugin looks, and the overlays draw what it found
class Starts
{
	/** A finder of its own, so that the marks of the present step stay as they are. It hears of no items on the ground: a quest does not start with one. */
	private final Scene finder;
	private volatile String word;
	private volatile List<NPC> people = Collections.emptyList();
	private volatile List<TileObject> objects = Collections.emptyList();
	private volatile List<LocalPoint> places = Collections.emptyList();
	private volatile boolean exact;
	private volatile int theirs = -1;
	private volatile boolean present;

	@Inject
	Starts(Client client)
	{
		finder = new Scene(client);
	}

	/**
	 * line: the step that starts a quest, or null for none.
	 * theirs: how thick Quest Helper draws its own outline while it marks the same target, or -1 while it marks nothing there.
	 * present: this is the step that our own marks are for right now, so its tile is the one that SceneOverlay draws.
	 */
	void look(Line line, int theirs, boolean present)
	{
		if (line == null)
		{
			clear();
			return;
		}
		// Where our own step names nobody, the person or object of Quest Helper's first step for the quest.
		Line shown = QuestStart.shown(line);
		finder.look(shown, Collections.emptyList());
		people = finder.people();
		objects = finder.objects();
		places = finder.places();
		exact = shown == line && line.spot != null && line.spot.exact;
		this.theirs = theirs;
		this.present = present;
		word = QuestStart.word(line);
	}

	void clear()
	{
		word = null;
		people = Collections.emptyList();
		objects = Collections.emptyList();
		places = Collections.emptyList();
		finder.clear();
	}

	/** "Start: Rune Mysteries", or null while no quest of the plan is about to start here. */
	String word()
	{
		return word;
	}

	List<NPC> people()
	{
		return people;
	}

	List<TileObject> objects()
	{
		return objects;
	}

	/** The tile where it starts, when that is known exactly; else none. */
	List<LocalPoint> places()
	{
		return exact ? places : Collections.emptyList();
	}

	/** Quest Helper's outline is this thick and lies inside ours; -1 when it draws none there. */
	int theirs()
	{
		return theirs;
	}

	/** The start is the step that our own marks are for right now. */
	boolean present()
	{
		return word != null && present;
	}

	/** Whether this person or object is marked as the start of a quest: then it is blue, and not marked a second time. */
	boolean marks(Object thing)
	{
		return word != null && (people.contains(thing) || objects.contains(thing));
	}
}
