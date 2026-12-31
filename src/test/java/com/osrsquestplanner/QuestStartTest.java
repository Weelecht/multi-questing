package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.visit;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** Where a quest of the plan starts, for the blue mark: only while the game lists the quest as not begun, and from the journey to it on. */
public class QuestStartTest
{
	private final TestData.Game game = new TestData.Game();

	private static Tracker plan(String[]... visits)
	{
		return new Tracker(TestData.route(visits));
	}

	private static Tracker stops(String stops)
	{
		return new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"stops\":[" + stops + "]}"), TestData.GUIDE));
	}

	@Test
	public void theFirstStepOfAQuestNotBegunIsItsStart()
	{
		Tracker t = plan(visit("Rune Mysteries", "1-4"));
		Line start = QuestStart.of(t, game);
		assertNotNull(start);
		assertEquals(1, start.step.n);
		assertEquals("Start: Rune Mysteries", QuestStart.word(start));
		game.started.add("RUNE_MYSTERIES");
		assertNull("begun: the usual marks", QuestStart.of(t, game));
		game.started.clear();
		game.finished.add("RUNE_MYSTERIES");
		assertNull(QuestStart.of(t, game));
	}

	/** A part of a quest that the plan comes back to is no start, whatever the game says. */
	@Test
	public void aLaterPartIsNoStart()
	{
		Tracker t = plan(visit("Dragon Slayer I", "10-16"));
		assertNull(QuestStart.of(t, game));
	}

	/** On the way to the stop, and while something is still to get there, the start is known already: the one who gives the quest may be in sight. */
	@Test
	public void fromTheJourneyOn()
	{
		Tracker t = stops("{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3210,3222,1],\"travel\":\"Lumbridge Teleport\",\"pickups\":[{\"item\":\"Egg\",\"quantity\":1,\"how\":\"spawn\",\"at\":[3200,3200,0]}],"
			+ "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}");
		assertEquals(Line.Kind.TRAVEL, t.current().kind);
		Line start = QuestStart.of(t, game);
		assertNotNull(start);
		assertEquals(Line.Kind.STEP, start.kind);
		assertEquals("Rune Mysteries", start.quest.name);
	}

	/** Not from an earlier stop: there the start is a coming step like any other. */
	@Test
	public void notFromTheStopBefore()
	{
		Tracker t = stops("{\"n\":1,\"place\":\"A field\",\"at\":[3100,3100,0],\"pickups\":[{\"item\":\"Egg\",\"quantity\":1,\"how\":\"spawn\",\"at\":[3100,3100,0]}],\"visits\":[]},"
			+ "{\"n\":2,\"place\":\"Lumbridge\",\"at\":[3210,3222,1],\"travel\":\"Lumbridge Teleport\",\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1-4\"}]}");
		assertEquals(Line.Kind.PICKUP, t.current().kind);
		assertNull(QuestStart.of(t, game));
	}

	@Test
	public void aPartOfRecipeForDisasterHasItsOwnName()
	{
		Tracker t = plan(visit("Recipe for Disaster/Freeing the Mountain Dwarf", "1-3"));
		Line start = QuestStart.of(t, game);
		assertNotNull(start);
		assertEquals("Start: Freeing the Mountain Dwarf", QuestStart.word(start));
		game.started.add("RECIPE_FOR_DISASTER__MOUNTAIN_DWARF");
		assertNull(QuestStart.of(t, game));
	}

	/**
	 * Of all quests, miniquests and parts of Recipe for Disaster in the guide: how many have something to mark where they start. A person,
	 * an object or an exact tile in one of the first steps; the others have only an approximate place there with our own steps.
	 */
	@Test
	public void nearlyEveryQuestHasAStartToMark()
	{
		List<String> without = new ArrayList<>();
		int quests = 0;
		for (Guide.Quest q : TestData.GUIDE.quests())
		{
			String name = q.name;
			quests++;
			assertNotNull(name + " is in the game's own list", q.id);
			boolean found = false;
			for (int i = 0; i < q.all().size() && i < QuestStart.FIRST_STEPS && !found; i++)
			{
				Guide.Step s = q.all().get(i);
				found = !s.fight && (s.npcs.length > 0 || (s.npc != null && s.at != null) || (s.objects.length > 0 && s.at != null) || (s.at != null && !s.about));
			}
			if (!found)
			{
				without.add(name);
			}
		}
		assertTrue("the guide has its quests: " + quests, quests >= 200);
		assertTrue("without a start to mark: " + without, without.size() <= 6);
		assertFalse(without.contains("Rune Mysteries"));
		// Where our own steps name nobody, Quest Helper's first step for the quest does.
		List<String> still = new ArrayList<>();
		for (String name : without)
		{
			Tracker t = plan(visit(name, "1"));
			Line first = t.route.lines.stream().filter(l -> l.kind == Line.Kind.STEP).findFirst().orElse(null);
			if (first == null || QuestStart.marks(t.route, first).isEmpty())
			{
				still.add(name);
			}
		}
		// guide.json gets Quest Helper's steps when it is made: npm run plugin:build.
		assertTrue("without a start to mark, also from Quest Helper: " + still, still.isEmpty());
	}

	/** The Golem begins with a walk to the ruins: our step has only about the place. Quest Helper's first step names the golem. */
	@Test
	public void questHelpersFirstStepWhereOursNamesNobody()
	{
		Tracker t = plan(visit("The Golem", "1-3"));
		Line start = QuestStart.of(t, game);
		assertNotNull(start);
		assertTrue("ours names nobody", Coming.marks(t.route, start).isEmpty());
		List<Mark> marks = QuestStart.marks(t.route, start);
		assertEquals(1, marks.size());
		assertEquals(Mark.Kind.PERSON, marks.get(0).kind);
		assertTrue(marks.get(0).ids.length > 0);
		Line shown = QuestStart.shown(start);
		assertTrue("an exact place, from Quest Helper", shown != start && shown.spot != null && shown.spot.exact);
		assertEquals("Start: The Golem", QuestStart.word(shown));
		// A step of ours that names somebody stays as it is.
		Tracker runes = plan(visit("Rune Mysteries", "1-4"));
		Line duke = QuestStart.of(runes, game);
		assertTrue(QuestStart.shown(duke) == duke);
	}
}
