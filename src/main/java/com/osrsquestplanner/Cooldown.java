package com.osrsquestplanner;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/** The two free teleports that have to wait after each use. The game keeps the minute of the last one, for all places of a kind together. */
enum Cooldown
{
	HOME("Home teleport", "Home Teleport", 892, 30, "useTeleportationSpellsHome"),
	MINIGAME("Minigame teleport", "Minigame Teleport", 888, 20, "useTeleportationMinigames");

	static final Set<Cooldown> ALL = Collections.unmodifiableSet(EnumSet.allOf(Cooldown.class));

	final String label;
	/** How Shortest Path's name for such a teleport reads. */
	private final String words;
	/** The game's number that holds the last use, in minutes since 1970. */
	final int varp;
	final int minutes;
	/** Shortest Path's setting for it. */
	private final String setting;

	Cooldown(String label, String words, int varp, int minutes, String setting)
	{
		this.setting = setting;
		this.label = label;
		this.words = words;
		this.varp = varp;
		this.minutes = minutes;
	}

	/** The one that this teleport belongs to, or null when it does not have to wait. */
	static Cooldown of(String teleport)
	{
		for (Cooldown c : values())
		{
			if (teleport.contains(c.words))
			{
				return c;
			}
		}
		return null;
	}

	/** For Shortest Path: what to switch off to do without these. */
	static Set<String> settings(Collection<Cooldown> without)
	{
		return without.stream().map(c -> c.setting).collect(Collectors.toSet());
	}

	/** Minutes until it can be used, 0 when it can now. Counted like Shortest Path does, so that the two never disagree. */
	int left(int last, long now)
	{
		return last <= 0 ? 0 : (int) Math.max(0, Math.min(minutes, last + minutes + 1 - now));
	}
}
