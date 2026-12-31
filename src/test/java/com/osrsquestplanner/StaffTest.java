package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import org.junit.Test;

/** The reminder for the dramen or lunar staff before a fairy ring or Zanaris. */
public class StaffTest
{
	private static final String MARK = "\"staff\":{\"at\":3,\"why\":\"ring\",\"code\":\"DLQ\"},";
	/** Stop 1: nothing. Stop 2: the bank before the ride. Stop 3: reached by fairy ring DLQ. Stop 4: in Zanaris. */
	private static final String TEXT = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":["
		+ "{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3208,3214,0],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]},"
		+ "{\"n\":2,\"place\":\"Draynor bank\",\"at\":[3093,3243,0]," + MARK + "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"2\"}]},"
		+ "{\"n\":3,\"place\":\"Desert\",\"at\":[3423,3016,0],\"travel\":\"Fairy ring: DLQ\"," + MARK + "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"3\"}]},"
		+ "{\"n\":4,\"place\":\"Zanaris\",\"at\":[3202,3169,0],\"staff\":{\"at\":4,\"why\":\"zanaris\"},\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"4\"}]}]}";
	private static final Route ROUTE = Route.of(RouteFile.parse(GSON, TEXT), GUIDE);

	private static Line line(int stop, Line.Kind kind)
	{
		return ROUTE.lines.stream().filter(l -> l.stop == stop - 1 && l.kind == kind).findFirst().orElseThrow(AssertionError::new);
	}

	private static String said(int stop, Line.Kind kind, TestData.Game game)
	{
		Staff.Hint h = Staff.remind(ROUTE, line(stop, kind), () -> game);
		return h == null ? null : h.text;
	}

	private static TestData.Game with(int id, boolean worn)
	{
		TestData.Game g = new TestData.Game();
		g.bag.put(id, 1);
		if (worn)
		{
			g.worn.add(id);
		}
		return g;
	}

	@Test
	public void theRouteCarriesTheMark()
	{
		RouteFile f = RouteFile.parse(GSON, TEXT);
		assertNull(f.stops.get(0).staff);
		assertEquals(3, f.stops.get(1).staff.at);
		assertEquals("ring", f.stops.get(1).staff.why);
		assertEquals("DLQ", f.stops.get(2).staff.code);
		assertEquals("zanaris", f.stops.get(3).staff.why);
		assertEquals("no letters for the door", "", f.stops.get(3).staff.code);
		assertNull("an older route has none", TestData.route(TestData.visit("Rune Mysteries", "1")).file.stops.get(0).staff);
	}

	@Test
	public void saysNothingWhereTheRouteDoesNotAskForIt()
	{
		assertNull(Staff.remind(ROUTE, line(1, Line.Kind.STEP), () ->
		{
			throw new AssertionError("the game was asked at a stop without the mark");
		}));
		assertNull(Staff.remind(ROUTE, null, TestData.Game::new));
	}

	@Test
	public void beforeLeavingTheBank()
	{
		TestData.Game game = new TestData.Game();
		assertTrue(said(2, Line.Kind.STEP, game), said(2, Line.Kind.STEP, game).contains("not with you"));
		assertTrue(said(2, Line.Kind.STEP, game), said(2, Line.Kind.STEP, game).contains("the fairy ring DLQ at stop 3"));
		game.bank = new HashMap<>();
		Staff.Hint none = Staff.remind(ROUTE, line(2, Line.Kind.STEP), () -> game);
		assertTrue(none.text, none.missing && none.text.contains("You have no dramen or lunar staff") && none.text.contains("Entrana"));
		game.bank.put(Staff.LUNAR, 1);
		Staff.Hint banked = Staff.remind(ROUTE, line(2, Line.Kind.STEP), () -> game);
		assertTrue(banked.text, !banked.missing && banked.text.startsWith("Take your dramen or lunar staff from the bank"));
		assertNull("in the bag is enough until the ride", said(2, Line.Kind.STEP, with(Staff.DRAMEN, false)));
		assertNull(said(2, Line.Kind.STEP, with(Staff.LUNAR, false)));
		// Part-made at the altars of Lunar Diplomacy it still works like a dramen staff (wiki: Lunar staff - pt1).
		assertNull("the part-made lunar staff is a staff", said(2, Line.Kind.STEP, with(Staff.PARTS[0], false)));
	}

	@Test
	public void atTheRideItHasToBeInTheHand()
	{
		assertEquals("Wield your dramen or lunar staff: the fairy ring DLQ works only with it in your hand.", said(3, Line.Kind.TRAVEL, with(Staff.DRAMEN, false)));
		assertNull(said(3, Line.Kind.TRAVEL, with(Staff.DRAMEN, true)));
		assertNull(said(3, Line.Kind.TRAVEL, with(Staff.LUNAR, true)));
		assertTrue(said(3, Line.Kind.TRAVEL, new TestData.Game()).contains("not with you"));
		assertFalse("no stop number at the stop itself", said(3, Line.Kind.TRAVEL, new TestData.Game()).contains("at stop"));
		assertNull("the ride is over", said(3, Line.Kind.STEP, new TestData.Game()));
		assertNull(said(3, Line.Kind.STEP, with(Staff.DRAMEN, false)));
	}

	@Test
	public void theEliteDiaryEndsIt()
	{
		for (int varbit : new int[]{Staff.DIARY_DONE, Staff.DIARY_CLAIMED})
		{
			TestData.Game game = new TestData.Game();
			game.numbers.put(-varbit, 1);
			assertNull(said(2, Line.Kind.STEP, game));
			assertNull(said(3, Line.Kind.TRAVEL, game));
			assertNull("a ring leads into Zanaris then", said(4, Line.Kind.STEP, game));
			assertEquals(Staff.State.FREE, Staff.state(game));
			assertEquals("the door of the shed still asks for it", Staff.State.UNKNOWN, Staff.door(game));
		}
	}

	@Test
	public void theDoorToZanaris()
	{
		TestData.Game game = with(Staff.DRAMEN, false);
		game.here = new Spot(3202, 3169, 0);
		assertEquals("Wield your dramen or lunar staff: the door to Zanaris works only with it in your hand.", said(4, Line.Kind.STEP, game));
		game.here = new Spot(2412, 4434, 0);
		assertNull("inside already", said(4, Line.Kind.STEP, game));
		game.here = new Spot(3202, 3169, 0);
		game.worn.add(Staff.DRAMEN);
		assertNull(said(4, Line.Kind.STEP, game));
	}

	@Test
	public void theStates()
	{
		TestData.Game game = new TestData.Game();
		assertEquals(Staff.State.UNKNOWN, Staff.state(game));
		game.bank = new HashMap<>();
		assertEquals(Staff.State.MISSING, Staff.state(game));
		game.bank.put(Staff.DRAMEN, 1);
		assertEquals(Staff.State.BANK, Staff.state(game));
		assertEquals(Staff.State.CARRIED, Staff.state(with(Staff.DRAMEN, false)));
		assertEquals(Staff.State.WORN, Staff.state(with(Staff.LUNAR, true)));
		// Part-made at the altars of Lunar Diplomacy it still works (wiki: Lunar staff - pt1).
		for (int part : Staff.PARTS)
		{
			assertEquals(Staff.State.WORN, Staff.state(with(part, true)));
			assertEquals(Staff.State.CARRIED, Staff.door(with(part, false)));
		}
		assertEquals(5, Staff.IDS.length);
		Bag bag = new Bag();
		bag.worn(java.util.Collections.singletonMap(Staff.DRAMEN, 1));
		assertEquals(1, bag.worn(Staff.IDS));
		assertEquals(1, bag.carried(Staff.IDS));
		bag.worn(java.util.Collections.emptyMap());
		bag.carried(java.util.Collections.singletonMap(Staff.DRAMEN, 1));
		assertEquals("in the bag is not in the hand", 0, bag.worn(Staff.IDS));
	}

	/** The box and the side panel are drawn again when the reminder changes. */
	@Test
	public void theBoxNoticesTheChange()
	{
		Tracker t = new Tracker(ROUTE);
		Shown a = Shown.of(t, new Bag(), null);
		Shown b = Shown.of(t, new Bag(), null);
		assertTrue(a.same(b));
		b.staff = new Staff.Hint("Wield it.", false);
		assertFalse(a.same(b));
		a.staff = new Staff.Hint("Wield it.", false);
		assertTrue(a.same(b));
	}
}
