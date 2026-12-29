package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the answer of this step among the options on the screen. It compares the words, not the number: with another quest open the game may
 * show more options, and then the number from the guide is wrong.
 */
class Answers
{
	private static final Pattern NUMBERED = Pattern.compile("^\\d\\.\\s+(.*)$");

	private final List<String> wanted = new ArrayList<>();
	private List<String> menu = Collections.emptyList();
	private int next;
	private int chosen = -1;

	Answers(List<String> chat)
	{
		for (String c : chat)
		{
			Matcher m = NUMBERED.matcher(c);
			String t = plain(m.matches() ? m.group(1) : c);
			if (!t.isEmpty())
			{
				wanted.add(t);
			}
		}
	}

	private static String plain(String s)
	{
		return s.replaceAll("<[^>]*>", "").toLowerCase(Locale.ENGLISH).replaceAll("[^a-z0-9]", "");
	}

	/** The conversation or its menu is gone: the same menu may come back for the next answer. */
	void closed()
	{
		menu = Collections.emptyList();
		chosen = -1;
	}

	/** Which of the options to mark, or -1. With several answers of the list in one menu it is the first that has not had its turn. */
	int find(List<String> options)
	{
		if (options.equals(menu))
		{
			return chosen;
		}
		menu = new ArrayList<>(options);
		chosen = -1;
		int best = Integer.MAX_VALUE;
		int first = Integer.MAX_VALUE;
		int bestAt = -1;
		int firstAt = -1;
		for (int o = 0; o < options.size(); o++)
		{
			String t = plain(options.get(o));
			for (int w = 0; w < wanted.size(); w++)
			{
				if (!wanted.get(w).equals(t))
				{
					continue;
				}
				if (w >= next && w < best)
				{
					best = w;
					bestAt = o;
				}
				if (w < first)
				{
					first = w;
					firstAt = o;
				}
			}
		}
		chosen = bestAt >= 0 ? bestAt : firstAt;
		if (chosen >= 0)
		{
			next = (bestAt >= 0 ? best : first) + 1;
		}
		return chosen;
	}
}
