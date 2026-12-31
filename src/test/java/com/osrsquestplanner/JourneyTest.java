package com.osrsquestplanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/**
 * Quest Helper from the start of the journey to a quest, the miniquests, and the tasks of a diary: when it is asked, who leads, and
 * what the box says. Played on the plan itself, as PartsTest does, with the box read as text.
 */
public class JourneyTest
{
	private static final String CATS = "A Tail of Two Cats";
	private static final String BY_NECKLACE = "Games necklace: Burthorpe";
	private static final String DIARY = "Karamja Easy Diary";
	private static final String ALSO = "Also in Quest Helper, under " + DIARY + ". It may show another task first.";

	/** Every miniquest of the planner with Quest Helper's exact name for it. Two have no guide there, and none inside another one. */
	private static final String[][] MINIQUESTS = {
		{"Alfred Grimhand's Barcrawl", "Alfred Grimhand's Barcrawl"}, {"Enter the Abyss", "Enter the Abyss"}, {"The General's Shadow", "The General's Shadow"},
		{"Barbarian Training", "Barbarian Training"}, {"Skippy and the Mogres", "Skippy and the Mogres"}, {"Curse of the Empty Lord", "Curse of the Empty Lord"},
		{"Lair of Tarn Razorlor", "Lair of Tarn Razorlor"}, {"Bear Your Soul", "Bear Your Soul"}, {"The Enchanted Key", "The Enchanted Key"}, {"Mage Arena I", "Mage Arena I"},
		{"Family Pest", "Family Pest"}, {"Mage Arena II", "Mage Arena II"}, {"In Search of Knowledge", "In Search of Knowledge"}, {"Hopespear's Will", "Hopespear's Will"},
		{"His Faithful Servants", "His Faithful Servants"}, {"Vale Totems (miniquest)", "Vale Totems"}, {"The Fractured Archive (miniquest)", "The Fractured Archive"},
		{"The Frozen Door", null}, {"Into the Tombs", null}};

	// The plan, as the plugin holds it.
	private Tracker tracker;
	private Conductor conductor = new Conductor();
	private final TestData.Game game = new TestData.Game();
	private final Bag bag = new Bag();
	private Shown shown;
	private Shown.Lead lead = Shown.Lead.OURS;

	// The stand-in for Quest Helper: one that listens answers each request before the next tick.
	private boolean listens = true;
	private final List<String> asked = new ArrayList<>();
	private int heard;

	// What the plan knows of the diaries. Nothing, as long as a test does not say otherwise.
	private final DiaryOrder order = DiaryOrder.load(TestData.GSON);
	private final Map<String, String> taskOf = new HashMap<>();
	private final Set<String> marked = new HashSet<>();
	private DiaryOrder.Marks marks = DiaryOrder.UNKNOWN;
	private final DiaryOrder.Marks gameMarks = new DiaryOrder.Marks()
	{
		@Override
		public String task(Line l)
		{
			return taskOf.get(l.text);
		}

		@Override
		public boolean done(String task, Facts facts)
		{
			return marked.contains(task);
		}
	};

	/** Every box that was on screen, in order, and for how many ticks or looks. */
	private final List<String> boxes = new ArrayList<>();
	private final List<Integer> stayed = new ArrayList<>();

	private static String stop(int n, String place, String travel, String pickups, String... visits)
	{
		return "{\"n\":" + n + ",\"place\":\"" + place + "\",\"area\":\"Somewhere\",\"at\":[" + (3000 + 100 * n) + ",3200,0]" + (travel == null ? "" : ",\"travel\":\"" + travel + "\"")
			+ (pickups == null ? "" : ",\"pickups\":[" + pickups + "]") + ",\"visits\":[" + String.join(",", visits) + "]}";
	}

	private static String quest(String name, String steps)
	{
		return "{\"quest\":\"" + name + "\",\"steps\":\"" + steps + "\"}";
	}

	private static String whole(String name)
	{
		int steps = TestData.GUIDE.quest(name).steps();
		return quest(name, steps > 1 ? "1-" + steps : "1");
	}

	/** Tasks of Karamja Easy by their ids; the words are made up, "Task KE1". */
	private String diary(String... ids)
	{
		List<String> extra = new ArrayList<>();
		for (String id : ids)
		{
			taskOf.put("Task " + id, id);
			extra.add("{\"text\":\"Task " + id + "\",\"at\":[2900,3150,0]}");
		}
		return "{\"quest\":\"Karamja Easy\",\"kind\":\"diary\",\"extra\":[" + String.join(",", extra) + "]}";
	}

	private static final String EGG = "{\"item\":\"Egg\",\"quantity\":1,\"how\":\"spawn\"}";

	private void route(String... stops)
	{
		tracker = new Tracker(Route.of(RouteFile.parse(TestData.GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":[" + String.join(",", stops) + "]}"), TestData.GUIDE));
		conductor = new Conductor();
		asked.clear();
		heard = 0;
		boxes.clear();
		stayed.clear();
		look();
	}

	private String show()
	{
		lead = PlannerRoutePlugin.lead(conductor, tracker.goal(), tracker.led(), tracker.runProbablyOver(game));
		shown = Shown.of(tracker, bag, null, lead, null, false);
		String box = TestData.box(shown, false);
		if (boxes.isEmpty() || !boxes.get(boxes.size() - 1).equals(box))
		{
			boxes.add(box);
			stayed.add(0);
		}
		stayed.set(stayed.size() - 1, stayed.get(stayed.size() - 1) + 1);
		return box;
	}

	/** As PlannerRoutePlugin.changed: after a button the box shows the new place at once, and Quest Helper is asked on the next tick. */
	private String look()
	{
		conductor.setup(Conductor.Guiding.HELPER, true);
		tracker.diary(order, marks, game);
		conductor.look(tracker.helpers(), tracker.part());
		return show();
	}

	/** One tick of the game, as PlannerRoutePlugin.onGameTick. */
	private String tick()
	{
		for (; listens && heard < asked.size(); heard++)
		{
			conductor.answered(asked.get(heard), false);
		}
		tracker.guided(true);
		tracker.advance(game, -1, false);
		tracker.look(game);
		conductor.setup(Conductor.Guiding.HELPER, true);
		tracker.diary(order, marks, game);
		String ask = conductor.tick(tracker.helpers(), tracker.part());
		if (ask != null)
		{
			asked.add(ask);
		}
		return show();
	}

	private String ticks(int n)
	{
		String box = null;
		for (int i = 0; i < n; i++)
		{
			box = tick();
		}
		return box;
	}

	/** Done or Next, as PlannerRoutePlugin.next. */
	private String next()
	{
		if (lead.helper)
		{
			tracker.finishRun();
		}
		else
		{
			tracker.done();
		}
		return look();
	}

	private String last()
	{
		return asked.isEmpty() ? null : asked.get(asked.size() - 1);
	}

	/** The wish itself: on the way to a quest that has not begun, Quest Helper has it open from the first moment, and the box says what the journey is for. */
	@Test
	public void questHelperOpensTheQuestAtTheStartOfTheJourney()
	{
		route(stop(1, "Lumbridge", null, null, quest("Rune Mysteries", "1")), stop(2, "Burthorpe", BY_NECKLACE, null, quest(CATS, "1-2")));
		ticks(Conductor.SETTLE + 3);
		assertEquals(Collections.singletonList("Rune Mysteries"), asked);
		String box = next();
		assertEquals(Line.Kind.TRAVEL, tracker.goal().kind);
		assertTrue(box, box.contains("Go to Unferth in Burthorpe to start " + CATS + ": " + BY_NECKLACE + "."));
		assertTrue("named in the box at once: " + box, box.startsWith(CATS + "\n"));
		Line part = tracker.part();
		assertSame("the journey belongs to the part of the quest it leads to", tracker.target(), part);
		tick();
		assertEquals("asked on the first tick of the journey, for a quest that has not begun", CATS, last());
		box = ticks(3);
		assertTrue(lead.helper && lead.told);
		assertFalse("no marks of ours on the way", shown.ours());
		assertEquals("the top names it, and no second line", 0, box.split("Quest Helper: ", -1).length - 1);
		int requests = asked.size();
		String journey = box;
		// Arriving: the game shows that the journey is over.
		Spot there = tracker.target().spot;
		game.here = new Spot(there.x, there.y, there.plane);
		box = ticks(3);
		assertEquals(Line.Kind.STEP, tracker.goal().kind);
		assertSame("arriving begins nothing new", part, tracker.part());
		assertEquals("not asked again", requests, asked.size());
		assertNotNull("the part of the quest, as always", shown.until);
		assertTrue(box, box.startsWith(CATS + "\n"));
		assertEquals("the journey's box, then the part's, and nothing in between", Arrays.asList(journey, box), boxes.subList(boxes.size() - 2, boxes.size()));
	}

	@Test
	public void theBoxSaysWhenTheQuestIsUnderWay()
	{
		route(stop(1, "Burthorpe", BY_NECKLACE, null, quest(CATS, "3-4")));
		String box = ticks(Conductor.SETTLE + 3);
		assertEquals(Line.Kind.TRAVEL, tracker.goal().kind);
		assertTrue(box, box.contains("Burthorpe to go on with " + CATS + ": " + BY_NECKLACE + "."));
		assertEquals(Collections.singletonList(CATS), asked);
		assertTrue(lead.helper);
	}

	/** Many stops of a route are named after the person to talk to. Then the area says where, not the name twice. */
	@Test
	public void aStopNamedAfterThePersonTakesItsArea()
	{
		route(stop(1, "Unferth", BY_NECKLACE, null, quest(CATS, "1-2")));
		String box = ticks(Conductor.SETTLE + 3);
		assertTrue(box, box.contains("Go to Unferth in Somewhere to start " + CATS + ": " + BY_NECKLACE + "."));
		route(stop(1, "Unferth's house", BY_NECKLACE, null, quest(CATS, "1-2")));
		box = ticks(Conductor.SETTLE + 3);
		assertTrue(box, box.contains("Go to Unferth in Somewhere to start " + CATS + ": " + BY_NECKLACE + "."));
	}

	/** Something to buy or get comes first: Quest Helper is asked once the player has it, and from the start of the journey after it. */
	@Test
	public void aPurchaseComesBeforeTheQuest()
	{
		route(stop(1, "Lumbridge", null, EGG), stop(2, "Burthorpe", BY_NECKLACE, null, quest(CATS, "1-2")), stop(3, "Varrock", "Varrock Teleport", EGG, quest("Rune Mysteries", "1")));
		String box = ticks(Conductor.SETTLE + 3);
		assertEquals(Line.Kind.PICKUP, tracker.goal().kind);
		assertTrue("nothing asked while the egg is the goal", asked.isEmpty());
		assertFalse(box, box.contains("Quest Helper"));
		box = next();
		assertEquals(Line.Kind.TRAVEL, tracker.goal().kind);
		assertTrue(box, box.contains("to start " + CATS));
		tick();
		assertEquals(Collections.singletonList(CATS), asked);
		next();
		next();
		// The next journey ends at an egg to get: that is what it is for, so Quest Helper is not asked, and the box says so plainly.
		box = ticks(3);
		assertEquals(Line.Kind.TRAVEL, tracker.goal().kind);
		assertTrue(box, box.contains("Go to Varrock: Varrock Teleport."));
		assertFalse(box, box.contains("Quest Helper"));
		assertFalse(lead.helper);
		assertEquals("no new request", Collections.singletonList(CATS), asked);
		next();
		assertEquals(Line.Kind.PICKUP, tracker.goal().kind);
		next();
		tick();
		assertEquals("asked once the egg is there", "Rune Mysteries", last());
	}

	/** A journey with nothing to do at its end and another right after it: Quest Helper is open from the first one, and both are over on arrival. */
	@Test
	public void twoJourneysInARow()
	{
		route(stop(1, "Lumbridge", null, null, quest("Rune Mysteries", "1")), stop(2, "Port Sarim", "Lumbridge Teleport", null), stop(3, "Burthorpe", BY_NECKLACE, null, quest(CATS, "1-2")));
		ticks(Conductor.SETTLE + 3);
		String box = next();
		assertEquals(Line.Kind.TRAVEL, tracker.goal().kind);
		assertEquals("the first of the two", 1, tracker.goal().stop);
		assertTrue(box, box.contains("Go to Unferth in Burthorpe to start " + CATS + ": Lumbridge Teleport, then " + BY_NECKLACE + "."));
		Line part = tracker.part();
		box = ticks(3);
		assertEquals(CATS, last());
		assertTrue(lead.helper);
		int requests = asked.size();
		// The player follows Quest Helper straight to the quest and never comes near the first place.
		Spot there = tracker.target().spot;
		game.here = new Spot(there.x, there.y, there.plane);
		ticks(3);
		assertEquals("both journeys are behind the player", Line.Kind.STEP, tracker.goal().kind);
		assertSame(part, tracker.part());
		assertEquals(requests, asked.size());
		assertNotNull(shown.until);
	}

	/** The Quest Helper of the Plugin Hub cannot be told: the box says which quest to open, at the start of the journey and not again on arrival. */
	@Test
	public void thePluginHubLineComesAtTheStartOfTheJourney()
	{
		listens = false;
		route(stop(1, "Lumbridge", null, null, quest("Rune Mysteries", "1")), stop(2, "Burthorpe", BY_NECKLACE, null, quest(CATS, "1-2")));
		String box = ticks(Conductor.SETTLE + Conductor.UNHEARD + 2);
		assertTrue(box, box.contains("Quest Helper: open Rune Mysteries"));
		box = next();
		assertEquals(Line.Kind.TRAVEL, tracker.goal().kind);
		assertTrue("at once: " + box, box.contains("Quest Helper: open " + CATS));
		assertTrue(box, box.contains("to start " + CATS));
		box = ticks(10);
		assertTrue(box, box.contains("Quest Helper: open " + CATS));
		// Arriving: the same line for the same quest. It stays until the player has the quest open there, which the Switch button says.
		box = next();
		assertEquals(Line.Kind.STEP, tracker.goal().kind);
		assertTrue(box, box.contains("Quest Helper: open " + CATS));
		box = ticks(60);
		assertTrue(box, box.contains("Quest Helper: open " + CATS));
		assertEquals(CATS, conductor.press());
		box = ticks(1);
		assertFalse("pressed: " + box, box.contains(Shown.OPEN));
		assertTrue(box, box.startsWith(CATS + "\n"));
	}

	@Test
	public void everyMiniquestIsQuestHelpersToGuide()
	{
		int with = 0;
		for (String[] m : MINIQUESTS)
		{
			assertNotNull(m[0] + " is in the plugin", TestData.GUIDE.quest(m[0]));
			route(stop(1, "Somewhere", null, null, whole(m[0])));
			for (int i = 0; i < Conductor.SETTLE + 6; i++)
			{
				String box = tick();
				if (m[1] == null)
				{
					assertNull(m[0] + ": our own steps, Quest Helper has none", shown.until);
					assertEquals(Conductor.NO_GUIDE, lead.fallback);
					continue;
				}
				assertTrue(m[0] + ": Quest Helper leads from the first tick", lead.helper);
				assertNotNull(m[0] + ": the part of the plan, not a step of ours", shown.until);
				assertTrue(box, box.startsWith(m[1] + "\n") || box.contains("Quest Helper: " + m[1] + "\n"));
			}
			assertEquals(m[0] + ": asked by the name that Quest Helper answers to", m[1] == null ? Collections.emptyList() : Collections.singletonList(m[1]), asked);
			assertEquals(m[0] + ": one box", 1, boxes.size());
			with += m[1] == null ? 0 : 1;
		}
		assertEquals(17, with);
	}

	/** The repair: while the plan cannot tell which task Quest Helper shows, it is not asked for the diary, and the task keeps our own mark. */
	@Test
	public void aDiaryTaskStaysOursWhileNothingIsKnown()
	{
		route(stop(1, "Karamja", null, null, diary("KE1")));
		String box = ticks(Conductor.SETTLE + Conductor.UNHEARD + 5);
		assertTrue("Quest Helper is not asked for the diary: its arrow could point at another task", asked.isEmpty());
		assertTrue(tracker.helpers().isEmpty());
		assertFalse(lead.helper);
		assertTrue(shown.ours());
		assertNull(lead.open);
		assertTrue(box, box.contains("Task KE1") && box.contains(ALSO));
		assertEquals("one box", 1, boxes.size());
	}

	/** Quest Helper shows the first task in its own order that the game does not mark. Where that is the task of the route, it leads. */
	@Test
	public void questHelperLeadsToTheDiaryTaskThatItShows()
	{
		marks = gameMarks;
		assertEquals("Quest Helper's own order, from its source", Arrays.asList("KE4", "KE1", "KE7"), order.tasks("Karamja Easy").subList(0, 3));
		marked.add("KE4");
		route(stop(1, "Karamja", null, null, diary("KE1")));
		String box = ticks(Conductor.SETTLE + 3);
		assertEquals(Collections.singletonList(DIARY), asked);
		assertTrue(lead.helper && lead.told);
		assertFalse("our mark is off", shown.ours());
		assertTrue(box, box.contains("Task KE1") && box.contains("Quest Helper: " + DIARY));
		assertFalse(box, box.contains(ALSO));
		assertEquals("one box", 1, boxes.size());
	}

	@Test
	public void ourMarkStaysWhereQuestHelperShowsAnotherTask()
	{
		marks = gameMarks;
		route(stop(1, "Karamja", null, null, diary("KE1")));
		String box = ticks(Conductor.SETTLE + 3);
		assertEquals("KE4", order.shown("KE1", marked::contains));
		assertTrue("Quest Helper would show KE4, somewhere else: not asked", asked.isEmpty());
		assertFalse(lead.helper);
		assertTrue(shown.ours());
		assertTrue(box, box.contains("Task KE1") && box.contains(ALSO));
		// Once that other task is done in the game, Quest Helper shows ours and takes over.
		marked.add("KE4");
		box = ticks(3);
		assertEquals(Collections.singletonList(DIARY), asked);
		assertTrue(lead.helper);
		assertTrue(box, box.contains("Task KE1") && box.contains("Quest Helper: " + DIARY));
	}

	/** Another task of this same stop comes first in Quest Helper: it leads alone, and the box names the task that it shows. */
	@Test
	public void questHelperLeadsThroughTheTasksOfOneStop()
	{
		marks = gameMarks;
		route(stop(1, "Karamja", null, null, diary("KE1", "KE4")));
		String box = ticks(Conductor.SETTLE + 3);
		assertEquals("Task KE1", tracker.goal().text);
		assertEquals(Collections.singletonList(DIARY), asked);
		assertTrue(lead.helper);
		assertTrue("the task that Quest Helper shows is the one in the box, then ours: " + box, box.contains("Task KE4\nQuest Helper: " + DIARY + "\nNext: Task KE1"));
		// Done in the game. (The part of the plugin that reads the game's marks closes that line; here it only stays behind as what is next.)
		marked.add("KE4");
		box = ticks(2);
		assertTrue(box, box.contains("Task KE1\nQuest Helper: " + DIARY));
		assertTrue(lead.helper);
		// The last one here is done, and the next in Quest Helper's order is somewhere else.
		marked.add("KE1");
		tick();
		assertNull("nothing of this stop is left for Quest Helper to show", tracker.led());
	}

	/** The whole chain with what the plugin reads: the route names the task, and the game says which tasks are done. */
	@Test
	public void theGameSaysWhichDiaryTaskQuestHelperShows()
	{
		marks = DiaryOrder.GAME;
		route(stop(1, "Karamja", null, null, "{\"quest\":\"Karamja Easy\",\"kind\":\"diary\",\"extra\":[{\"text\":\"Pick 5 bananas.\",\"task\":\"KE1\",\"at\":[2900,3150,0]}]}"));
		String box = ticks(Conductor.SETTLE + 3);
		assertEquals("KE1", tracker.goal().task);
		assertTrue("Quest Helper would show another task first: ours, and not asked. " + box, asked.isEmpty() && shown.ours() && box.contains(ALSO));
		game.diaries.add("KE4");
		box = ticks(3);
		assertEquals(Collections.singletonList(DIARY), asked);
		assertTrue(box, box.contains("Pick 5 bananas.\nQuest Helper: " + DIARY));
		assertTrue(lead.helper);
		game.diaries.add("KE1");
		ticks(3);
		assertNull("the game's own mark ends the task", shown);
	}

	@Test
	public void theJourneyToADiaryTask()
	{
		marks = gameMarks;
		marked.add("KE4");
		route(stop(1, "Brimhaven", "Charter ship: Port Sarim to Brimhaven", null, diary("KE1")));
		String box = ticks(Conductor.SETTLE + 3);
		assertEquals(Line.Kind.TRAVEL, tracker.goal().kind);
		assertTrue(box, box.contains("Go to Brimhaven for Karamja Easy: Charter ship: Port Sarim to Brimhaven."));
		assertTrue(box, box.contains("Quest Helper: " + DIARY));
		assertEquals(Collections.singletonList(DIARY), asked);
		// Without the game's marks the journey is for our own task, and Quest Helper is left alone.
		marks = DiaryOrder.UNKNOWN;
		route(stop(1, "Brimhaven", "Charter ship: Port Sarim to Brimhaven", null, diary("KE1")));
		box = ticks(Conductor.SETTLE + 3);
		assertTrue(box, box.contains("Go to Brimhaven for Karamja Easy: Charter ship: Port Sarim to Brimhaven."));
		assertFalse(box, box.contains("Quest Helper"));
		assertTrue(asked.isEmpty());
	}

	/** A quest, a miniquest and a task of a diary one after the other: three boxes, each from its first tick to its last, and nothing between them. */
	@Test
	public void aQuestAMiniquestAndADiaryTaskInARow()
	{
		for (boolean known : new boolean[]{true, false})
		{
			marks = known ? gameMarks : DiaryOrder.UNKNOWN;
			marked.clear();
			marked.add("KE4");
			route(stop(1, "Karamja", null, null, quest("Rune Mysteries", "1-2"), quest("Vale Totems (miniquest)", "1-2"), diary("KE1")));
			ticks(Conductor.SETTLE + 8);
			next();
			ticks(8);
			next();
			ticks(8);
			next();
			assertNull("the end of the route", shown);
			assertEquals(String.join("\n---\n", boxes), 4, boxes.size());
			assertTrue(boxes.get(0), boxes.get(0).startsWith("Rune Mysteries\n") && boxes.get(0).contains("\nUntil: "));
			assertTrue(boxes.get(1), boxes.get(1).contains("Vale Totems (miniquest)") && boxes.get(1).contains("Quest Helper: Vale Totems\nUntil: "));
			assertTrue(boxes.get(2), boxes.get(2).contains("Task KE1\n" + (known ? "Quest Helper: " + DIARY : ALSO)));
			assertEquals("", boxes.get(3));
			assertTrue("each from its first tick to its last: " + stayed, stayed.get(0) > 8 && stayed.get(1) > 8 && stayed.get(2) > 8);
			assertEquals(known ? Arrays.asList("Rune Mysteries", "Vale Totems", DIARY) : Arrays.asList("Rune Mysteries", "Vale Totems"), asked);
		}
	}
}
