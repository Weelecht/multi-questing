package com.osrsquestplanner;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Keybind;
import net.runelite.client.config.Range;

@ConfigGroup(PlannerRouteConfig.GROUP)
public interface PlannerRouteConfig extends Config
{
	String GROUP = "plannerroute";

	enum Guiding
	{
		AUTO("Quest Helper if it answers", Conductor.Guiding.AUTO),
		OWN("Our own marks", Conductor.Guiding.OWN),
		ALWAYS("Always Quest Helper", Conductor.Guiding.ALWAYS);

		private final String words;
		final Conductor.Guiding rule;

		Guiding(String words, Conductor.Guiding rule)
		{
			this.words = words;
			this.rule = rule;
		}

		@Override
		public String toString()
		{
			return words;
		}
	}

	@ConfigSection(name = "What to show", description = "Switch each kind of marking on or off", position = 0)
	String show = "show";

	@ConfigSection(name = "Other plugins", description = "Plugins that this one works with, if you have them", position = 1)
	String others = "others";

	@ConfigSection(name = "Colours", description = "Colours of the markings", position = 2)
	String colours = "colours";

	@ConfigItem(keyName = "advance", name = "Move on by itself", description = "Go to the next step when this one is done: by the quest's progress, by the step that Quest Helper shows,<br>or because you talked to the person, reached the place, or got or used the item", position = 0)
	default boolean advance()
	{
		return true;
	}

	@ConfigItem(keyName = "guiding", name = "Quest steps", description = "Who marks people, places and answers during a quest.<br>Quest Helper if it answers: it needs a version that listens to other plugins", position = 1, section = others)
	default Guiding guiding()
	{
		return Guiding.AUTO;
	}

	@ConfigItem(keyName = "nextKey", name = "Key for Done and Next", description = "The same as the Done or Next button in the side panel", position = 2)
	default Keybind nextKey()
	{
		return Keybind.NOT_SET;
	}

	@ConfigItem(keyName = "overlay", name = "Step on screen", description = "A small box with the current step", position = 1, section = show)
	default boolean overlay()
	{
		return true;
	}

	@ConfigItem(keyName = "people", name = "People", description = "Outline the person of this step", position = 2, section = show)
	default boolean people()
	{
		return true;
	}

	@ConfigItem(keyName = "objects", name = "Objects", description = "Outline the object of this step", position = 3, section = show)
	default boolean objects()
	{
		return true;
	}

	@ConfigItem(keyName = "groundItems", name = "Items on the ground", description = "Mark the item to pick up", position = 4, section = show)
	default boolean groundItems()
	{
		return true;
	}

	@ConfigItem(keyName = "tile", name = "Place", description = "Mark the tile of this step, or the area when the place is approximate", position = 5, section = show)
	default boolean tile()
	{
		return true;
	}

	@ConfigItem(keyName = "minimap", name = "Minimap", description = "Mark the place on the minimap", position = 6, section = show)
	default boolean minimap()
	{
		return true;
	}

	int MOST_AHEAD = 20;

	@Range(max = MOST_AHEAD)
	@ConfigItem(keyName = "ahead", name = "Next steps on the maps", description = "How many of the steps after this one to show as numbers on the minimap and the world map, with the way between them.<br>0 shows none. The way between them needs Shortest Path, and its switch below", position = 7, section = show)
	default int ahead()
	{
		return 5;
	}

	@ConfigItem(keyName = "worldMap", name = "World map", description = "Mark the place on the world map", position = 8, section = show)
	default boolean worldMap()
	{
		return true;
	}

	@ConfigItem(keyName = "arrow", name = "Arrow", description = "The game's yellow arrow on an exact place, when there is no path", position = 9, section = show)
	default boolean arrow()
	{
		return true;
	}

	@ConfigItem(keyName = "path", name = "Path from Shortest Path", description = "Ask the Shortest Path plugin for a path, if you have it", position = 2, section = others)
	default boolean path()
	{
		return true;
	}

	@ConfigItem(keyName = "answers", name = "Answers", description = "Mark the answer to choose in a conversation", position = 10, section = show)
	default boolean answers()
	{
		return true;
	}

	@ConfigItem(keyName = "inventory", name = "Items you carry", description = "Mark the items this step uses", position = 11, section = show)
	default boolean inventory()
	{
		return true;
	}

	@Alpha
	@ConfigItem(keyName = "exactColour", name = "Exact", description = "Colour for people, objects and exact places", position = 12, section = colours)
	default Color exactColour()
	{
		return new Color(64, 224, 128);
	}

	@Alpha
	@ConfigItem(keyName = "aboutColour", name = "Approximate", description = "Colour for a place that is only about right", position = 13, section = colours)
	default Color aboutColour()
	{
		return new Color(255, 160, 40);
	}
}
