package com.osrsquestplanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

/** The few words about what we asked Quest Helper for and what came back. */
public class AsksTest
{
	private static final long T = 1_000_000L;

	@Test
	public void saysWhatWasAskedWhenHowAndWhatCameBack()
	{
		Asks a = new Asks();
		assertEquals(Asks.NOTHING_YET, a.last(T));
		a.asked("Lost City", Asks.Way.ITSELF, false, T);
		assertEquals("Asked for Lost City just now (by itself): no answer", a.last(T));
		a.heard("Lost City", T + 600);
		assertEquals("Asked for Lost City 3 seconds ago (by itself): Quest Helper shows Lost City", a.last(T + 3_000));
		a.asked("Cook's Assistant", Asks.Way.BUTTON, true, T + 60_000);
		a.heard(null, T + 60_600);
		assertEquals("Asked for Cook's Assistant 1 second ago (Switch pressed, with its page): Quest Helper shows no quest", a.last(T + 61_000));
		assertEquals("the earlier request is kept", 2, a.lines(T + 61_000).size());
		assertEquals("Asked for Lost City 2 minutes ago (by itself): Quest Helper shows Lost City", a.lines(T + 120_000).get(0));
	}

	/** A request that is repeated without an answer is one line that counts, not ten that say the same. */
	@Test
	public void countsARequestThatIsRepeated()
	{
		Asks a = new Asks();
		for (int i = 0; i < 40; i++)
		{
			a.asked("Lost City", Asks.Way.ITSELF, true, T + i * 30_000L);
		}
		assertEquals(1, a.lines(T).size());
		assertEquals("Asked for Lost City 40 times, last 5 seconds ago (by itself, with its page): no answer", a.last(T + 39 * 30_000L + 5_000));
		a.asked("Lost City", Asks.Way.BUTTON, true, T + 2_000_000);
		assertEquals("pressed: a line of its own", 2, a.lines(T + 2_000_000).size());
	}

	/** A request to close a quest, because the plan does something else, is told in its own words. */
	@Test
	public void tellsWhatWasAskedToClose()
	{
		Asks a = new Asks();
		a.asked("Lost City", Asks.Way.ITSELF, false, T);
		a.heard("Lost City", T + 600);
		a.closing("Lost City", T + 60_000);
		assertEquals("Asked to close Lost City just now (by itself): no answer", a.last(T + 60_000));
		a.closing("Lost City", T + 63_000);
		assertEquals("Asked to close Lost City 2 times, last just now (by itself): no answer", a.last(T + 63_000));
		a.heard(null, T + 63_600);
		assertEquals("Asked to close Lost City 2 times, last 2 seconds ago (by itself): Quest Helper shows no quest", a.last(T + 65_000));
		a.asked("Lost City", Asks.Way.ITSELF, false, T + 70_000);
		assertEquals("a request to show it is a line of its own", 3, a.lines(T + 70_000).size());
	}

	/** What Quest Helper does without being asked is told as well: that is how a fault shows. */
	@Test
	public void tellsWhatQuestHelperDidByItself()
	{
		Asks a = new Asks();
		a.heard(null, T);
		assertEquals("Not asked, just now: Quest Helper shows no quest", a.last(T));
		a.heard(null, T + 1_000);
		assertEquals("the same thing twice is one line", 1, a.lines(T + 1_000).size());
		a.asked("Lost City", Asks.Way.ITSELF, true, T + 2_000);
		a.heard("Lost City", T + 2_600);
		a.heard("Dragon Slayer I", T + 100_000);
		assertEquals("Asked for Lost City 4 minutes ago (by itself, with its page): Quest Helper shows Lost City. Not asked, 2 minutes ago: Quest Helper shows Dragon Slayer I", a.last(T + 242_000));
	}

	@Test
	public void keepsTheLastTenAndNothingOfTheAccount()
	{
		Asks a = new Asks();
		for (int i = 0; i < 25; i++)
		{
			a.asked("Quest " + i, Asks.Way.ITSELF, false, T + i * 1_000L);
			a.heard("Quest " + i, T + i * 1_000L + 500);
		}
		List<String> lines = a.lines(T + 25_000);
		assertEquals(Asks.KEPT, lines.size());
		assertTrue(lines.get(0), lines.get(0).startsWith("Asked for Quest 15 "));
		assertTrue(lines.get(9), lines.get(9).startsWith("Asked for Quest 24 "));
		String copy = a.copy(T + 25_000, "Now: the plan wants Quest 24; Quest Helper shows Quest 24.");
		String[] rows = copy.split("\n");
		assertEquals(Asks.HEAD, rows[0]);
		assertEquals(Asks.KEPT + 2, rows.length);
		assertTrue(rows[rows.length - 1].startsWith("Now: "));
		assertFalse("only quests, times and ways", copy.matches("(?s).*(level|bank|coins|name:).*"));
	}

	@Test
	public void saysHowLongAgo()
	{
		assertEquals("just now", Asks.ago(0));
		assertEquals("just now", Asks.ago(-5));
		assertEquals("1 second ago", Asks.ago(1_400));
		assertEquals("89 seconds ago", Asks.ago(89_000));
		assertEquals("2 minutes ago", Asks.ago(90_000));
		assertEquals("89 minutes ago", Asks.ago(89 * 60_000L));
		assertEquals("2 hours ago", Asks.ago(100 * 60_000L));
		assertEquals("5 hours ago", Asks.ago(5 * 3_600_000L));
	}
}
