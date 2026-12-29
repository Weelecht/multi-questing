package com.osrsquestplanner;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/** The bank as one line of text, for the settings that RuneLite keeps for each account. No RuneLite in here. */
class BankMemory
{
	private static final String VERSION = "1";

	final Map<Integer, Integer> items;
	final Instant at;

	private BankMemory(Map<Integer, Integer> items, Instant at)
	{
		this.items = items;
		this.at = at;
	}

	/** Whose it is, as a short check number only. */
	private static String mark(String owner)
	{
		return Integer.toHexString(owner.hashCode());
	}

	static String save(Map<Integer, Integer> items, Instant at, String owner)
	{
		StringBuilder b = new StringBuilder(VERSION).append(';').append(at.getEpochSecond()).append(';').append(mark(owner)).append(';');
		new TreeMap<>(items).forEach((id, n) -> b.append(id).append(':').append(n).append(','));
		return b.toString();
	}

	/** @return null when there is none, it is damaged, or it belongs to another character or kind of world */
	static BankMemory read(String text, String owner)
	{
		String[] p = text == null ? new String[0] : text.split(";", -1);
		if (p.length != 4 || !VERSION.equals(p[0]) || !mark(owner).equals(p[2]))
		{
			return null;
		}
		try
		{
			Map<Integer, Integer> items = new HashMap<>();
			for (String pair : p[3].isEmpty() ? new String[0] : p[3].split(","))
			{
				int colon = pair.indexOf(':');
				items.put(Integer.parseInt(pair.substring(0, colon)), Integer.parseInt(pair.substring(colon + 1)));
			}
			return new BankMemory(items, Instant.ofEpochSecond(Long.parseLong(p[1])));
		}
		catch (RuntimeException e)
		{
			return null; // not a number, or no colon
		}
	}
}
