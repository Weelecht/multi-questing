package com.osrsquestplanner;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Decides which quest the Quest Helper plugin should show, and whether we or Quest Helper mark the current step. No RuneLite in here.
 *
 * It asks once for each change of quest. The player always wins: who picks or closes a helper by hand is left alone until they choose to go on.
 */
class Conductor
{
	/** How to show the steps of a quest. */
	enum Guiding
	{
		/** Quest Helper when it answers, else our own marks. */
		AUTO,
		/** Never Quest Helper. */
		OWN,
		/** Quest Helper, also when it does not say which quest it shows. */
		ALWAYS
	}

	/** Ticks to wait for Quest Helper's answer. */
	static final int PATIENCE = 5;
	/** Ticks after signing in during which Quest Helper opens and closes helpers by itself. */
	static final int SETTLE = 5;

	private Guiding guiding = Guiding.AUTO;
	private boolean there;
	/** It has answered before, so while we wait for the next answer our own marks need not flash up. */
	private boolean trusted;
	private String selected;
	private String asked;
	private int wait;
	private int settle = SETTLE;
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
			trusted = false;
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
		asked = null;
		settle = SETTLE;
	}

	/** Go on with the route after the player chose something else. */
	void resume()
	{
		paused = false;
		asked = null;
	}

	/** Ask again for the same quest, for example because our own path replaced that of Quest Helper. */
	void again()
	{
		if (!paused)
		{
			selected = null;
			asked = null;
		}
	}

	/**
	 * Once a tick. wanted: Quest Helper's names for the quest of the current line, empty when it has none.
	 * @return the name to ask Quest Helper for, or null
	 */
	String tick(List<String> wanted)
	{
		this.wanted = wanted;
		if (settle > 0)
		{
			settle--;
			return null;
		}
		if (wait > 0)
		{
			wait--;
		}
		if (paused && selected != null && wanted.contains(selected))
		{
			paused = false; // the route has come to the quest that the player is doing
			asked = wanted.get(0);
		}
		if (!there || guiding == Guiding.OWN || paused || wanted.isEmpty() || (selected != null && wanted.contains(selected)) || Objects.equals(asked, wanted.get(0)))
		{
			return null;
		}
		asked = wanted.get(0);
		wait = PATIENCE;
		return asked;
	}

	/**
	 * Quest Helper says which quest it shows; null for none.
	 * finished: the quest it showed before is finished, so it closed by itself
	 */
	void answered(String quest, boolean finished)
	{
		String before = selected;
		selected = quest;
		if (settle > 0 || !there || guiding == Guiding.OWN)
		{
			return;
		}
		if (quest != null && wanted.contains(quest))
		{
			trusted = true;
			paused = false;
			asked = wanted.get(0);
			return;
		}
		if (quest == null)
		{
			if (wanted.isEmpty())
			{
				// Nothing to do with where the route is now, such as at something to get. Ask again when a quest comes up.
				asked = null;
				return;
			}
			// It closed right after we asked: it has nothing to show for this quest. Or the quest is finished. Else the player closed it.
			if (wait == 0 && !finished && before != null)
			{
				paused = true;
				chosen = null;
			}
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

	/** Whether Quest Helper shows the quest of the current line, so that we should mark nothing. */
	boolean guides()
	{
		if (!there || guiding == Guiding.OWN || wanted.isEmpty())
		{
			return false;
		}
		if (selected != null && wanted.contains(selected))
		{
			return true;
		}
		return (guiding == Guiding.ALWAYS || (trusted && wait > 0)) && !paused && Objects.equals(asked, wanted.get(0));
	}

	/** Asked, and no answer in time. */
	boolean silent()
	{
		return there && guiding == Guiding.AUTO && !paused && !wanted.isEmpty() && Objects.equals(asked, wanted.get(0)) && wait == 0 && !guides();
	}

	boolean paused()
	{
		return paused && there && guiding != Guiding.OWN;
	}

	/** Why the route waits: the quest the player chose, or null when they closed Quest Helper. */
	String chosen()
	{
		return chosen;
	}
}
