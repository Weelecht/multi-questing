package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * How to make a thing, in plain words: which item to use on which, on what thing, or which menu option to choose. Where nobody knows the
 * order of the actions, only what is needed: an order is never made up. No RuneLite in here.
 */
final class Making
{
	enum Kind
	{
		/** "Use the Weeds on the Pot": two things in the inventory, or one of them on a thing that stands there. */
		USE,
		/** A click on a person's menu option, such as Talk-to. */
		OPTION,
		/** Only what it takes: more than two things, a spell, or nothing known. */
		NEED
	}

	final Kind kind;
	/** The words say what to do: no second line that names a menu option. */
	final boolean full;
	/** The sentence for the box and the list. */
	final String text;
	/** What to outline in the inventory. For two things used on each other: first this, then that. */
	final List<Line.Use> order;
	/** The order counts: the outlines get a 1 and a 2. */
	final boolean numbered;

	private Making(Kind kind, boolean full, String text, List<Line.Use> order, boolean numbered)
	{
		this.kind = kind;
		this.full = full;
		this.text = text;
		this.order = Collections.unmodifiableList(order);
		this.numbered = numbered;
	}

	/**
	 * uses: the materials and the tools, as the route or the recipe names them. from: the place to make it at, or empty for something
	 * made in the hand. station: what stands there, or null when the plugin does not know it. guess: one way of several, an example.
	 */
	static Making of(String item, int quantity, List<Line.Use> uses, String from, Guide.Shop station, boolean guess)
	{
		List<Line.Use> materials = uses.stream().filter(u -> !u.tool).collect(Collectors.toList());
		List<Line.Use> tools = uses.stream().filter(u -> u.tool).collect(Collectors.toList());
		String what = what(item, quantity);
		boolean named = from != null && !from.isEmpty();
		boolean person = station != null && station.objects.length == 0;
		boolean thing = station != null && station.objects.length > 0;
		String place = !named ? null : thing ? "the " + plain(from) : plain(from);
		String option = station == null || station.option == null || station.option.isEmpty() ? null : station.option;
		// A spell takes runes, and which spell it is the recipe does not say.
		boolean spell = materials.stream().anyMatch(u -> u.name.toLowerCase(Locale.ENGLISH).endsWith(" rune"));
		Kind kind;
		String text;
		List<Line.Use> order = new ArrayList<>(uses);
		boolean numbered = false;
		if (thing && materials.size() == 1 && !spell)
		{
			// One thing on a wheel, a range or a furnace.
			kind = Kind.USE;
			text = "Use the " + materials.get(0).name + " on " + place + " to make " + what + "." + also(tools);
			order = new ArrayList<>(materials);
		}
		else if (person && option != null)
		{
			kind = Kind.OPTION;
			text = (person && option.toLowerCase(Locale.ENGLISH).startsWith("talk") ? "Talk to " + place : "Choose " + option + " on " + place) + " to make " + what + "." + need(uses);
		}
		else if (named)
		{
			// Several things at a furnace or an altar: its menu option is not always the one that makes this, so none is named.
			// A place the plugin knows nothing about is named as the route has it.
			kind = Kind.NEED;
			text = "Make " + what + (person ? " with " : thing ? " at " : " at: ") + place + "." + need(uses);
		}
		else if (!spell && materials.size() == 2 && tools.isEmpty())
		{
			kind = Kind.USE;
			text = "Use the " + materials.get(0).name + " on the " + materials.get(1).name + " to make " + what + ".";
			numbered = true;
		}
		else if (!spell && materials.size() == 1 && tools.size() == 1)
		{
			kind = Kind.USE;
			text = "Use the " + tools.get(0).name + " on the " + materials.get(0).name + " to make " + what + ".";
			order = new ArrayList<>(tools);
			order.addAll(materials);
			numbered = true;
		}
		else
		{
			// One thing alone, three or more, or a spell: which is used on which, and in what order, nobody told us. Nothing is made up.
			kind = Kind.NEED;
			text = "Make " + what + "." + need(uses);
		}
		// One way of several stays an example.
		return new Making(kind, kind != Kind.NEED || !uses.isEmpty(), guess ? "For example: " + text.substring(0, 1).toLowerCase(Locale.ENGLISH) + text.substring(1) : text, order, numbered);
	}

	/** Which place in the order an item of the inventory has, from 0; -1 when it is none of them. */
	int place(int itemId)
	{
		for (int i = 0; i < order.size(); i++)
		{
			for (int id : order.get(i).ids)
			{
				if (id == itemId)
				{
					return i;
				}
			}
		}
		return -1;
	}

	private static String also(List<Line.Use> tools)
	{
		return tools.isEmpty() ? "" : " You also need the " + list(tools) + ".";
	}

	private static String need(List<Line.Use> uses)
	{
		return uses.isEmpty() ? "" : " You need: " + list(uses) + ".";
	}

	/** "A", "A and B", "A, B and C". */
	private static String list(List<Line.Use> uses)
	{
		List<String> names = uses.stream().map(u -> (u.quantity > 1 ? u.quantity + " " : "") + u.name).collect(Collectors.toList());
		int n = names.size();
		return n == 1 ? names.get(0) : String.join(", ", names.subList(0, n - 1)) + " and " + names.get(n - 1);
	}

	/** "a Pot of weeds", "an Arrow shaft", "4 Bow string"; no article for what is many or cannot be counted. */
	static String what(String item, int quantity)
	{
		if (quantity > 1)
		{
			return quantity + " " + item;
		}
		// "Pot of weeds" is a pot, "Guam potion (unf)" a potion.
		String low = item.toLowerCase(Locale.ENGLISH).replaceAll(" \\([^()]*\\)$", "").replaceAll(" of .*$", "");
		if (low.isEmpty())
		{
			return item;
		}
		String last = low.substring(low.lastIndexOf(' ') + 1);
		if (last.endsWith("s") || MASS.contains(last))
		{
			return item;
		}
		return ("aeiou".indexOf(low.charAt(0)) >= 0 ? "an " : "a ") + item;
	}

	private static final List<String> MASS = java.util.Arrays.asList("leather", "glass", "paste", "clay", "flour", "dough", "water", "milk", "tar", "meat", "beef", "chicken", "wool", "sand", "ash", "essence", "ore", "dye", "oil", "charcoal", "coal", "dust", "bonemeal", "thread", "silk", "cheese", "butter", "cream", "bread", "flax", "hair", "fur", "armour", "mail", "chainmail", "food", "compost", "paper", "papyrus", "cloth", "wax", "sulphur", "salt", "sugar", "bait");

	/** A place without what the wiki adds to tell pages apart: "Furnace (Elemental Workshop)" is the Furnace. */
	static String plain(String name)
	{
		return name.replaceAll(" \\([^()]*\\)$", "");
	}
}
