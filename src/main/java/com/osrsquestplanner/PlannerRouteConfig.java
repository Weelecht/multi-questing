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

	/** AUTO keeps its name: it is what RuneLite saved for everybody who had the plugin before Quest Helper became the guide. */
	enum Guiding
	{
		AUTO("Quest Helper", Conductor.Guiding.HELPER),
		OWN("Our own steps", Conductor.Guiding.OWN);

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

	@ConfigSection(name = "What to show", description = "Switch each kind of marking on or off. People, objects, places and answers inside a quest are only marked when Quest Helper does not guide it", position = 0)
	String show = "show";

	@ConfigSection(name = "Quest Helper and Shortest Path", description = "The plugins that this one works with: Quest Helper guides each quest, Shortest Path draws the way", position = 1)
	String others = "others";

	@ConfigSection(name = "Colours", description = "Colours of the markings", position = 2)
	String colours = "colours";

	@ConfigItem(keyName = "advance", name = "Move on by itself", description = "Go to the next step when this one is done: by the quest's progress, by the step that Quest Helper shows,<br>or because you talked to the person, reached the place, or got or used the item", position = 0)
	default boolean advance()
	{
		return true;
	}

	@ConfigItem(keyName = "guiding", name = "Guide inside a quest", description = "Who guides you inside a quest.<br>Quest Helper: it shows the people, places, items and answers. This plugin shows which quest to open there, how far to do it, what to bring and what comes next.<br>Our own steps: this plugin marks the steps itself. It also does that when Quest Helper is not there", position = 1, section = others)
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

	@ConfigItem(keyName = "folded", name = "Step on screen in one line", description = "The box shows only the quest and its buttons. The same as the - and + in the box", position = 1, section = show)
	default boolean folded()
	{
		return false;
	}

	@ConfigItem(keyName = "foldKey", name = "Key to fold the box", description = "Makes the box on screen one line, and opens it again", position = 3)
	default Keybind foldKey()
	{
		return Keybind.NOT_SET;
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

	@ConfigItem(keyName = "helperPage", name = "Open Quest Helper's page", description = "When the route comes to a quest, show Quest Helper's own page of that quest in the side bar.<br>Once for each part of the route, and never during a fight.<br>This needs a Quest Helper that listens to this plugin. The one on the Plugin Hub does not yet: there the Switch button copies the quest's name for its search box", position = 3, section = others)
	default boolean helperPage()
	{
		return true;
	}

	@ConfigItem(keyName = "flashSwitch", name = "Flash Switch and Stuck", description = "Let the button pulse slowly while Quest Helper is not on the quest of the route (Switch), or when the plan is probably not where you are (Stuck?). Never during a fight", position = 4, section = others)
	default boolean flashSwitch()
	{
		return true;
	}

	@ConfigItem(keyName = "pathLook", name = "Our path as a line", description = "Draw the path that this plugin asks for as a line in the colour 'Path' below, in the world, on the minimap and on the world map.<br>Also the path that Quest Helper asks for while the plan is on that quest. Nothing in Shortest Path's own settings is changed:<br>switched off, the path looks the way you chose there", position = 5, section = others)
	default boolean pathLook()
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

	@ConfigItem(keyName = "shop", name = "Shop items", description = "In a shop, outline the items that the route wants bought, with how many more.<br>A list beside the window says when the shop has too few, or your coins are", position = 12, section = show)
	default boolean shop()
	{
		return true;
	}

	@ConfigItem(keyName = "coins", name = "Coins to take", description = "Say in the box about how many coins the coming purchases, fares and fees take, up to the next bank.<br>With the bank open the coins are marked there until you carry enough.", position = 16, section = show)
	default boolean coins()
	{
		return true;
	}

	@ConfigItem(keyName = "bankItems", name = "Items to take", description = "Say in the box ahead of time which items of the coming steps are not with you, up to the next bank.<br>With the bank open they are marked there until you carry them.", position = 17, section = show)
	default boolean bankItems()
	{
		return true;
	}

	@ConfigItem(keyName = "takeTab", name = "Only what to take in the bank", description = "When you open the bank and the route has something to take out, show only those things.<br>It uses RuneLite's Bank Tags plugin, saves nothing there, and goes once you have everything. It never replaces a tab that is open already.<br>The button beside the bank does the same by hand, also with this switched off", position = 17, section = show)
	default boolean takeTab()
	{
		return true;
	}

	@ConfigItem(keyName = "putAway", name = "Items to put away", description = "With the bank or a deposit box open, frame in orange what you carry that the route does not need before the next bank, with a short list beside it.<br>The Items part of the side panel says for each thing when it is next needed, and how many places to keep free", position = 18, section = show)
	default boolean putAway()
	{
		return true;
	}

	@ConfigItem(keyName = "putAwayOwn", name = "Also items not in the route", description = "Frame in a paler colour what the route never names: your own things. Off: they are left alone", position = 19, section = show)
	default boolean putAwayOwn()
	{
		return false;
	}

	@ConfigItem(keyName = "teleportItems", name = "Teleport items", description = "Say for each teleport whether its runes or item are with you, and mark in the bank what the next teleports still need", position = 13, section = show)
	default boolean teleportItems()
	{
		return true;
	}

	@ConfigItem(keyName = "coming", name = "Coming targets", description = "A thin light grey outline around the people, objects, items, doors, stairs, ladders and boats of the steps after this one, when they are near you.<br>So you see where the route goes on. Nothing leads to them: no path and no arrow. Blue where a quest starts, red-orange where monsters are.<br>The door, ladder or the one to travel with that is next on your way has the colour of the present step, also with this switched off", position = 18, section = show)
	default boolean coming()
	{
		return true;
	}

	@Range(min = 5, max = 60)
	@ConfigItem(keyName = "comingReach", name = "How far", description = "A coming target is outlined when it is this many tiles from you, or closer. Also the one to travel with on the present journey", position = 19, section = show)
	default int comingReach()
	{
		return 28;
	}

	@Range(max = Coming.MOST_STEPS)
	@ConfigItem(keyName = "comingSteps", name = "Coming steps", description = "How many of the steps after this one to look at for coming targets. At most 8 outlines show at a time", position = 20, section = show)
	default int comingSteps()
	{
		return 5;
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

	@ConfigItem(keyName = "pathColour", name = "Path", description = "Colour of the path, when 'Our path as a line' is on", position = 14, section = colours)
	default Color pathColour()
	{
		return new Color(255, 140, 0);
	}

	@Alpha
	@ConfigItem(keyName = "startColour", name = "Quest start", description = "Colour for the person, object or place where a quest of the plan starts, until the game lists the quest as started", position = 15, section = colours)
	default Color startColour()
	{
		return new Color(64, 104, 255);
	}

	@Alpha
	@ConfigItem(keyName = "comingColour", name = "Coming", description = "Colour for the coming targets: what the steps after this one are about", position = 16, section = colours)
	default Color comingColour()
	{
		return new Color(205, 205, 205);
	}
}
