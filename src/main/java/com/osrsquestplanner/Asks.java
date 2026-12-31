package com.osrsquestplanner;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/**
 * What we asked Quest Helper to show and what came back: the last few requests in plain words, for finding faults. In here are only
 * names of quests, how long ago, and how a request came about. Nothing of the account, and no RuneLite.
 */
class Asks
{
	/** How many lines are kept. A right click on the Switch button copies them. */
	static final int KEPT = 10;
	static final String NO_ANSWER = "no answer";
	static final String NOTHING_YET = "Quest Helper was not asked for a quest yet.";
	static final String HEAD = "Multi questing and Quest Helper, the last requests (newest last):";

	/** How a request came about. */
	enum Way
	{
		/** The plan came to a quest, or a request was repeated. */
		ITSELF("by itself"),
		/** The player pressed Switch. */
		BUTTON("Switch pressed");

		final String words;

		Way(String words)
		{
			this.words = words;
		}
	}

	private static class Entry
	{
		/** Null for what Quest Helper did without being asked. */
		final Way way;
		/** The quest asked for; without a request, the quest it shows now, null for none. */
		final String quest;
		final boolean page;
		/** A request to close the quest, not to show it. */
		final boolean close;
		int times = 1;
		long at;
		/** The quest it showed after the request, "" for none, null while it has not answered. */
		String answer;

		Entry(Way way, String quest, boolean page, boolean close, long at)
		{
			this.way = way;
			this.quest = quest;
			this.page = page;
			this.close = close;
			this.at = at;
		}

		String line(long now)
		{
			if (way == null)
			{
				return "Not asked, " + ago(now - at) + ": " + shows(quest);
			}
			return (close ? "Asked to close " : "Asked for ") + quest + (times > 1 ? " " + times + " times, last " : " ") + ago(now - at) + " (" + way.words + (page ? ", with its page" : "") + "): " + (answer == null ? NO_ANSWER : shows(answer.isEmpty() ? null : answer));
		}
	}

	private final Deque<Entry> entries = new ArrayDeque<>();

	/** A request went out. page: it also asks for Quest Helper's own page of the quest. */
	synchronized void asked(String quest, Way way, boolean page, long now)
	{
		Entry last = entries.peekLast();
		if (last != null && last.way == way && last.answer == null && last.page == page && !last.close && last.quest.equals(quest))
		{
			// The same request again, still without an answer: one line that counts them.
			last.times++;
			last.at = now;
			return;
		}
		add(new Entry(way, quest, page, false, now));
	}

	/** A request to close a quest went out, because the plan does something that is not for Quest Helper. Always by itself. */
	synchronized void closing(String quest, long now)
	{
		Entry last = entries.peekLast();
		if (last != null && last.close && last.answer == null && last.quest.equals(quest))
		{
			last.times++;
			last.at = now;
			return;
		}
		add(new Entry(Way.ITSELF, quest, false, true, now));
	}

	/** Quest Helper said which quest it shows; null for none. */
	synchronized void heard(String quest, long now)
	{
		Entry last = entries.peekLast();
		if (last != null && last.way != null && last.answer == null)
		{
			last.answer = quest == null ? "" : quest;
			return;
		}
		if (last != null && last.way == null && Objects.equals(last.quest, quest))
		{
			return;
		}
		add(new Entry(null, quest, false, false, now));
	}

	private void add(Entry e)
	{
		entries.addLast(e);
		while (entries.size() > KEPT)
		{
			entries.removeFirst();
		}
	}

	/**
	 * One line about the last request: "Asked for Lost City 3 seconds ago (by itself): Quest Helper shows Lost City". With what Quest
	 * Helper did by itself after it, when there is such a thing.
	 */
	synchronized String last(long now)
	{
		Entry ask = null;
		Entry after = null;
		for (Entry e : entries)
		{
			if (e.way != null)
			{
				ask = e;
				after = null;
			}
			else
			{
				after = e;
			}
		}
		if (ask == null)
		{
			return after == null ? NOTHING_YET : after.line(now);
		}
		return ask.line(now) + (after == null ? "" : ". " + after.line(now));
	}

	/** The lines that are kept, oldest first. */
	synchronized List<String> lines(long now)
	{
		List<String> out = new ArrayList<>();
		entries.forEach(e -> out.add(e.line(now)));
		return out;
	}

	/** Everything for the clipboard. state: one line about how things stand now, from the plugin. */
	String copy(long now, String state)
	{
		List<String> lines = lines(now);
		return HEAD + "\n" + (lines.isEmpty() ? NOTHING_YET : String.join("\n", lines)) + "\n" + state + "\n";
	}

	private static String shows(String quest)
	{
		return quest == null ? "Quest Helper shows no quest" : "Quest Helper shows " + quest;
	}

	static String ago(long ms)
	{
		long s = Math.max(0, ms) / 1000;
		if (s < 1)
		{
			return "just now";
		}
		if (s < 90)
		{
			return s + (s == 1 ? " second ago" : " seconds ago");
		}
		long m = (s + 30) / 60;
		if (m < 90)
		{
			return m + " minutes ago";
		}
		long h = (m + 30) / 60;
		return h + (h == 1 ? " hour ago" : " hours ago");
	}
}
