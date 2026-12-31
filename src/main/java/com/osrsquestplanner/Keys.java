package com.osrsquestplanner;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The words that matter most in a step, in a colour of their own: who to talk to and where. No RuneLite in here. */
final class Keys
{
	private static final String NAME = "[A-Z][\\w'-]*(?:\\.(?= [A-Z]))?";
	/** A name after the word that leads to it: "Talk to Dishop Dennis", "in the Farming Guild", "Enter the Crabclaw Caves". */
	private static final Pattern KEY = Pattern.compile("(?:^|(?<=[\\s(]))(?:to|with|in|at|near|inside|outside|of|from|into|by|[Ee]nter|[Aa]sk|[Tt]ell|[Kk]ill|[Vv]isit|[Ll]eave)\\s+(?:the\\s+|a\\s+|an\\s+)?(" + NAME + "(?:\\s+(?:(?:of|the|quo|von|de)\\s+(?:the\\s+)?)?" + NAME + ")*)");

	private Keys()
	{
	}

	/** For each letter of the text whether it belongs to a name that stands out. npc: a name to look for as well, or null. quest: a name that does not count, or null: "A Tail of Two Cats". */
	static boolean[] of(String text, String npc, String quest)
	{
		boolean[] key = new boolean[text.length()];
		for (Matcher m = KEY.matcher(text); m.find(); )
		{
			java.util.Arrays.fill(key, m.start(1), m.end(1), true);
		}
		for (int i = npc == null || npc.length() < 3 ? -1 : text.indexOf(npc); i >= 0; i = text.indexOf(npc, i + npc.length()))
		{
			java.util.Arrays.fill(key, i, i + npc.length(), true);
		}
		for (int i = quest == null || quest.isEmpty() ? -1 : text.indexOf(quest); i >= 0; i = text.indexOf(quest, i + quest.length()))
		{
			java.util.Arrays.fill(key, i, i + quest.length(), false);
		}
		return key;
	}
}
