package com.osrsquestplanner;

import java.util.stream.Collectors;
import net.runelite.api.Skill;
import org.junit.Before;
import org.junit.Test;
import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** A bank list of the plan that names a teleport tablet, for a player with the runes of the spell. */
public class SpellsTest
{
	private static final int AIR = 556;
	private static final int FIRE = 554;
	private static final int EARTH = 557;
	private static final int LAW = 563;
	private static final int STAFF_OF_AIR = 1381;
	private static final int LUMBRIDGE = 8008;
	private static final int VARROCK = 8007;
	private static final Teleports DATA = new Teleports(GSON);

	private final MadeUp game = new MadeUp();
	private final TestData.Game facts = new TestData.Game();
	private Tracker t;

	@Before
	public void start()
	{
		game.levels.put(Skill.MAGIC, 50);
		game.bag.spells = new Spells(() -> DATA, () -> Kit.of(game.client, facts, game.bag));
		route("");
	}

	/** Lumbridge with a bank, Varrock by teleport, and a farm by another one: no bank in between that the plan stops at. */
	private void route(String more)
	{
		t = new Tracker(Route.of(RouteFile.parse(GSON, "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":["
			+ "{\"n\":1,\"place\":\"Draynor\",\"at\":[3093,3243,0],\"bank\":true,\"banks\":[{\"name\":\"Draynor bank\",\"at\":[3093,3243,0],\"when\":\"way\",\"take\":["
			+ "{\"item\":\"Varrock teleport (tablet)\",\"stop\":2,\"teleport\":true}" + more + "]}],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]},"
			+ "{\"n\":2,\"place\":\"Hut\",\"at\":[2952,3452,0],\"travel\":\"Varrock Teleport\",\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"2\"}]},"
			+ "{\"n\":3,\"place\":\"Farm\",\"at\":[3190,3273,0],\"travel\":\"Lumbridge Teleport\",\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"3\"}]}]}"), GUIDE));
		assertEquals(Line.Kind.BANK, t.current().kind);
	}

	private Needs needs()
	{
		return Needs.of(t, Needs.have(game.bag), t.position(), null);
	}

	/** "Varrock teleport (runes) WITH", for the rows of teleports only. */
	private String rows()
	{
		return needs().rows.stream().filter(r -> r.teleport).map(r -> r.label() + " " + r.state).collect(Collectors.joining(", "));
	}

	@Test
	public void theRunesInTheBagMakeTheTeleportReady()
	{
		game.inventory(AIR, 3, FIRE, 1, LAW, 1).bank(VARROCK, 5);
		assertEquals("Varrock teleport (runes) WITH", rows());
		assertTrue("nothing to take out, so the bank step ends", needs().done());
		assertTrue(needs().words(), needs().words().contains("the item to take is with you"));
		Shown.Need n = Shown.of(t, game.bag, null).needs.stream().filter(x -> x.name.startsWith("Varrock")).findFirst().get();
		assertEquals("have", n.state(true));
	}

	@Test
	public void aStaffAndTheRunePouchCount()
	{
		game.inventory(Pouch.IDS[0], 1, FIRE, 1).worn(STAFF_OF_AIR, 1).pouch(1, 5, LAW, 2).bank(VARROCK, 5);
		assertEquals("Varrock teleport (runes) WITH", rows());
	}

	@Test
	public void runesInTheBankAreNamedAndNotTheTablet()
	{
		game.inventory(AIR, 3).bank(FIRE, 20, LAW, 4, VARROCK, 1);
		assertEquals("Fire rune BANK, Law rune BANK", rows());
		assertFalse(needs().done());
		game.inventory(AIR, 3, FIRE, 1, LAW, 1).bank(FIRE, 19, LAW, 3, VARROCK, 1);
		assertEquals("Varrock teleport (runes) WITH", rows());
		assertTrue(needs().done());
	}

	@Test
	public void theTabletIsAskedForWhereTheSpellDoesNotWork()
	{
		game.inventory(AIR, 3, FIRE, 1).bank(VARROCK, 1);
		assertEquals("no law rune anywhere", "Varrock teleport (tablet) BANK", rows());
		game.inventory(AIR, 3, FIRE, 1, LAW, 1).bank(VARROCK, 1);
		game.levels.put(Skill.MAGIC, 24);
		assertEquals("Magic 25", "Varrock teleport (tablet) BANK", rows());
		game.levels.put(Skill.MAGIC, 25);
		assertEquals("Varrock teleport (runes) WITH", rows());
		facts.numbers.put(-TeleportCheck.SPELLBOOK, 1);
		assertEquals("another spellbook", "Varrock teleport (tablet) BANK", rows());
	}

	@Test
	public void theTabletInTheBagIsReadyAsBefore()
	{
		game.inventory(VARROCK, 1, AIR, 3, FIRE, 1, LAW, 1).bank();
		assertEquals("Varrock teleport (tablet) WITH", rows());
	}

	@Test
	public void oneLawRuneIsNotCountedTwice()
	{
		route(",{\"item\":\"Lumbridge teleport (tablet)\",\"stop\":3,\"teleport\":true}");
		game.inventory(AIR, 6, FIRE, 1, EARTH, 1, LAW, 1).bank(LUMBRIDGE, 1);
		assertEquals("Lumbridge teleport (tablet) BANK, Varrock teleport (runes) WITH", rows());
		game.inventory(AIR, 6, FIRE, 1, EARTH, 1).bank(LAW, 9, LUMBRIDGE, 1);
		assertEquals("one row for both", "2 Law rune BANK", rows());
		game.inventory(AIR, 6, FIRE, 1, EARTH, 1, LAW, 2).bank(LUMBRIDGE, 1);
		assertEquals("Varrock teleport (runes) WITH, Lumbridge teleport (runes) WITH", rows());
	}

	@Test
	public void otherItemsStayAsTheyAre()
	{
		assertEquals("Camelot teleport", Spells.teleport("Camelot teleport (tablet)"));
		assertEquals(null, Spells.teleport("Games necklace"));
		game.bag.spells = null;
		game.inventory(AIR, 3, FIRE, 1, LAW, 1).bank(VARROCK, 1);
		assertEquals("nobody looks", "Varrock teleport (tablet) BANK", rows());
	}
}
