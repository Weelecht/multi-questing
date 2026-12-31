package com.osrsquestplanner;

import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A thing the planner found no way to: the route names it before the steps that use it, and the plugin says so in plain words. */
public class NotPlannedTest
{
	private static Route route(String... pickups)
	{
		String text = "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":[{\"n\":1,\"place\":\"Entrana\",\"at\":[2809,3356,0],\"pickups\":["
			+ String.join(",", pickups) + "],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]}]}";
		return Route.of(RouteFile.parse(GSON, text), GUIDE);
	}

	@Test
	public void itIsALineOfItsOwnThatSaysSo()
	{
		Line l = route("{\"item\":\"Willow branch\",\"quantity\":12,\"how\":\"unplanned\",\"quests\":[\"Enlightened Journey\"],\"hint\":\"cut with secateurs from a willow you have grown\"}").lines.get(0);
		assertEquals(Line.Kind.PICKUP, l.kind);
		assertEquals("Not planned", l.title);
		assertEquals("Get 12 Willow branch yourself: the route has no way planned for it.", l.text);
		assertEquals("what is known about getting it", "cut with secateurs from a willow you have grown", l.hint);
		assertEquals("Willow branch", l.item);
		assertEquals(12, l.quantity);
		assertNull("there is no place to walk to", l.spot);
	}

	@Test
	public void oneOfAThingReadsWithoutANumber()
	{
		Line l = route("{\"item\":\"Toadflax potion (unf)\",\"how\":\"unplanned\"}").lines.get(0);
		assertEquals("Not planned", l.title);
		assertEquals("Get Toadflax potion (unf) yourself: the route has no way planned for it.", l.text);
		assertNull(l.hint);
	}

	@Test
	public void itComesBeforeTheStepsOfItsStop()
	{
		Route r = route("{\"item\":\"Willow branch\",\"quantity\":12,\"how\":\"unplanned\"}");
		assertTrue(r.lines.size() >= 2);
		assertEquals(Line.Kind.PICKUP, r.lines.get(0).kind);
		assertEquals(Line.Kind.STEP, r.lines.get(1).kind);
	}
}
