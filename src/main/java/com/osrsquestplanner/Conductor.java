package com.osrsquestplanner;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Decides who guides the player inside a quest, and which quest the Quest Helper plugin should show. No RuneLite in here.
 *
 * Quest Helper guides every quest it has, from the first tick to the last: whether it has answered yet, answers late, closes and opens in
 * between, or never says a word, as the version on the Plugin Hub, where the player opens the quest by hand. Nothing that happens between
 * two steps of a quest changes who guides. Our own steps are for a missing Quest Helper, for what it has no guide for, and for the player
 * who chose them. A request without the right answer is repeated, with growing pauses, for as long as it takes. The player always wins:
 * who picks another quest in Quest Helper is left alone until they choose to go on.
 */
class Conductor
{
	/** Who guides inside a quest. */
	enum Guiding
	{
		/** Quest Helper wherever it has a guide; our own steps are only the fallback. */
		HELPER,
		/** Never Quest Helper. */
		OWN
	}

	/** Why our own steps are shown although Quest Helper should guide. */
	static final String NOT_THERE = "Quest Helper is not installed or is switched off, so these are our own steps.";
	static final String NO_GUIDE = "Quest Helper has no guide for this, so these are our own steps.";

	/** Ticks to wait for Quest Helper's first answer. */
	static final int PATIENCE = 5;
	/** Ticks to wait after each request before asking again; after the last one, see SLOW. */
	static final int[] PAUSES = {PATIENCE, 10, 20, 20};
	/** Ticks without a word, over two requests, after which the player is asked to open the quest by hand. */
	static final int UNHEARD = PAUSES[0] + PAUSES[1];
	/** Ticks between requests after that, for as long as it does not show the quest. Asking costs nothing, also when nobody listens. */
	static final int SLOW = 50;
	/** Ticks after signing in during which Quest Helper opens and closes helpers by itself. */
	static final int SETTLE = 5;
	/** Ticks from when a part of a quest comes on screen during which the player is asked to open the quest by hand, when Quest Helper cannot be told. */
	static final int FRESH = 50;

	private Guiding guiding = Guiding.HELPER;
	private boolean there;
	/** We asked twice and it never said a word: it cannot be told which quest to show. Over as soon as it says anything. */
	private boolean deaf;
	private boolean heard;
	private String selected;
	private String asked;
	/** The quest we asked for last, how often since it last changed, and for how many ticks. */
	private String tried;
	private int tries;
	/** The part of the plan that is on screen, and for how many ticks. */
	private Object part;
	private int since;
	private int wait;
	private int settle = SETTLE;
	/** It showed our quest and closed by itself because the quest is finished: nothing more to ask, the route moves on. */
	private boolean closed;
	/** The quest it showed last, the one it showed when we first asked for ours, and whether it has shown ours since. */
	private String last;
	private String old;
	private boolean got;
	private boolean paused;
	private String chosen;
	private List<String> wanted = Collections.emptyList();

	/** there: whether Quest Helper is installed and switched on. */
	void setup(Guiding guiding, boolean there)
	{
		if (this.guiding != guiding || this.there != there)
		{
			this.guiding = guiding;
			this.there = there;
			paused = false;
			asked = null;
			tried = null;
			heard = false;
			deaf = false;
			closed = false;
			if (!there)
			{
				selected = null;
			}
		}
	}

	/** Signed out or changed to another account: Quest Helper closes its helper then. */
	void restart()
	{
		selected = null;
		last = null;
		asked = null;
		tried = null;
		closed = false;
		settle = SETTLE;
	}

	/** Go on with the route after the player chose something else. */
	void resume()
	{
		paused = false;
		asked = null;
		tries = 0;
	}

	/** Ask again for the same quest, for example because our own path replaced that of Quest Helper. Nothing on screen changes by it. */
	void again()
	{
		if (!paused)
		{
			asked = null;
			tries = 0;
		}
	}

	/**
	 * Where the route stands, without a tick: after a button, and before signing in. Quest Helper is asked at the next tick of the game,
	 * which alone counts the waiting. wanted, part: as for tick.
	 */
	void look(List<String> wanted, Object part)
	{
		this.wanted = wanted;
		if (!Objects.equals(part, this.part))
		{
			this.part = part;
			since = 0;
		}
	}

	/** As below, for a route where every quest is one part. */
	String tick(List<String> wanted)
	{
		return tick(wanted, wanted.isEmpty() ? null : wanted.get(0));
	}

	/**
	 * Once a tick. wanted: Quest Helper's names for the quest of the current line, empty when it has none.
	 * part: stands for the part of a quest that is on screen, null when the current line is something else, such as a journey
	 * @return the name to ask Quest Helper for, or null
	 */
	String tick(List<String> wanted, Object part)
	{
		this.wanted = wanted;
		since = Objects.equals(part, this.part) ? since + 1 : 0;
		this.part = part;
		if (paused && selected != null && wanted.contains(selected))
		{
			paused = false; // the route has come to the quest that the player is doing
			asked = wanted.get(0);
		}
		if (settle > 0)
		{
			settle--;
			return null;
		}
		if (!there || guiding == Guiding.OWN || paused || wanted.isEmpty())
		{
			return null;
		}
		String name = wanted.get(0);
		if (!name.equals(tried))
		{
			tried = name;
			tries = 0;
			closed = false;
			old = last;
			got = false;
			asked = name.equals(asked) ? asked : null;
		}
		if (name.equals(asked))
		{
			if (shows() || closed || (wait > 0 && --wait > 0))
			{
				return null;
			}
			// No answer, or not the right one, in time. One lost request says little: only after two it counts as a Quest Helper that
			// cannot be told, so that the request to open the quest by hand does not flash up for a moment.
			deaf |= !heard && tries >= 2;
		}
		asked = name;
		wait = pause();
		tries++;
		return name;
	}

	private int pause()
	{
		return tries < PAUSES.length ? PAUSES[tries] : SLOW;
	}

	/**
	 * Quest Helper says which quest it shows; null for none.
	 * finished: the quest it showed before is finished, so it closed by itself
	 */
	void answered(String quest, boolean finished)
	{
		String before = selected;
		selected = quest;
		last = quest != null ? quest : last;
		heard = true;
		deaf = false;
		if (settle > 0 || !there || guiding == Guiding.OWN)
		{
			return;
		}
		if (quest != null && wanted.contains(quest))
		{
			paused = false;
			closed = false;
			got = true;
			asked = wanted.get(0);
			tried = asked;
			wait = 0;
			return;
		}
		if (quest == null)
		{
			if (wanted.isEmpty())
			{
				// Nothing to do with where the route is now, such as at something to get. Ask again when a quest comes up.
				asked = null;
			}
			else if (finished && before != null && wanted.contains(before))
			{
				closed = true;
			}
			else if (wait == 0)
			{
				// It closed in the middle of the quest: by itself for a moment, or by the player's hand. The plan stays on screen, and
				// tick() asks again after a pause that grows each time.
				wait = pause();
			}
			return;
		}
		if (!got && quest.equals(old))
		{
			// The quest it had before we asked, opened again, and ours not shown once since: our request was lost, and it opened its old
			// quest by itself. Not a choice of the player. Asked again at once the first time, after that with the growing pauses.
			asked = tries <= 1 ? null : asked;
			return;
		}
		if (!quest.equals(asked))
		{
			paused = true;
			chosen = quest;
		}
	}

	/** The helper that Quest Helper showed last, or null. */
	String selected()
	{
		return selected;
	}

	/** It told us that it shows the quest of the current line. */
	boolean shows()
	{
		return selected != null && wanted.contains(selected);
	}

	/**
	 * Whether Quest Helper guides the quest of the current line, so that we mark nothing in it and show the plan alone. It does whenever
	 * it is there and has a guide for the quest: what it says or does not say in between changes nothing.
	 */
	boolean guides()
	{
		return there && guiding != Guiding.OWN && !wanted.isEmpty() && !paused;
	}

	/** Quest Helper's name for the quest that it guides now, or null. */
	String quest()
	{
		return guides() ? wanted.get(0) : null;
	}

	/**
	 * Quest Helper cannot be told which quest to show, so the player opens it there by hand: the name to open, or null. Only in the first
	 * moments of a part of the plan. After that we cannot know whether it is open, and say nothing that may be wrong.
	 */
	String toOpen()
	{
		return guides() && deaf && !shows() && since < FRESH ? wanted.get(0) : null;
	}

	/** Why our own steps are shown where Quest Helper should guide, in words for the player; null when it guides or is not wanted. */
	String fallback()
	{
		return guiding == Guiding.OWN || paused ? null : !there ? NOT_THERE : wanted.isEmpty() ? NO_GUIDE : null;
	}

	boolean paused()
	{
		return paused && there && guiding != Guiding.OWN;
	}

	/** Why the route waits: the quest the player chose. */
	String chosen()
	{
		return chosen;
	}
}
