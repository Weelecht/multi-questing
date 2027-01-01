package com.osrsquestplanner;

import static com.osrsquestplanner.Colours.*;

import java.awt.Color;
import java.util.*;
import java.util.stream.Collectors;
import net.runelite.client.util.ColorUtil;

/** What to do at a sign on the map, in a few words: the main action or the item, what to have for it, and how to get there. */
class Hint
{
	private static final int LONGEST = 50;
	private static final int MOST_STEPS = 5;
	private static final int MOST_ITEMS = 3;

	private Hint()
	{
	}

	/** steps: the number of each step at this sign, and the step. to: its place. here: where the player is, or null. */
	static String of(Map<Integer, Line> steps, Spot to, Spot here)
	{
		List<String> out = new ArrayList<>();
		steps.entrySet().stream().limit(MOST_STEPS).forEach(e ->
		{
			Line l = e.getValue();
			String words = Shown.cut(Next.action(l), LONGEST);
			out.add(colour(e.getKey() + ". ", GOOD) + (Next.dangerous(l) ? colour(plain(words), LATE) : plain(words)));
			// With several steps here it is about what to do; the items come with each step.
			List<Guide.Item> bring = l.step == null ? new ArrayList<>() : l.step.items.stream().filter(i -> !i.here).collect(Collectors.toList());
			if (steps.size() == 1 && !bring.isEmpty())
			{
				out.add(colour("Bring: " + plain(bring.stream().limit(MOST_ITEMS).map(i -> (i.quantity > 1 ? i.quantity + " " : "") + i.name).collect(Collectors.joining(", ")))
					+ (bring.size() > MOST_ITEMS ? " and " + (bring.size() - MOST_ITEMS) + " more" : ""), BANK));
			}
		});
		if (steps.size() > MOST_STEPS)
		{
			out.add(colour("and " + (steps.size() - MOST_STEPS) + " more", QUIET));
		}
		String way = to.from(here);
		if (way != null)
		{
			out.add(colour((to.exact ? "" : "About here. ") + way, QUIET));
		}
		return String.join("</br>", out);
	}

	/** What to read at the flag where the route starts. */
	static String start(Ahead.Sign s, Spot here)
	{
		String way = s.spot.from(here);
		return colour(plain(s.start), GOOD) + (way == null ? "" : "</br>" + colour(way, QUIET));
	}

	private static String colour(String s, Color c)
	{
		return ColorUtil.wrapWithColorTag(s, c);
	}

	/** Nothing in a guide's text may pass for a colour or a new line. */
	private static String plain(String s)
	{
		return s.replaceAll("[<>]", "");
	}
}
