package com.osrsquestplanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

/** A cat in the goblin temple and other places that refuse a pet. */
public class NoPetsTest
{
	private final NoPets pets = NoPets.read(TestData.GSON);

	private static Tracker at(String quest, String steps)
	{
		return new Tracker(TestData.route(TestData.visit(quest, steps)));
	}

	@Test
	public void theGoblinTempleTakesNoCat()
	{
		Tracker t = at("Land of the Goblins", "8-18");
		assertEquals("No pets in the goblin temple. Put your cat or other pet in the bank: the pack is not enough.", pets.say(t, true, false));
		assertNotNull("in the pack as well", pets.say(t, false, true));
		assertNull("who has none hears nothing", pets.say(t, false, false));
		while (t.current().step.n < 18)
		{
			t.done();
		}
		assertNull("outside again", pets.say(t, true, true));
	}

	@Test
	public void inThePackIsFineWhereItOnlyMustNotFollow()
	{
		Tracker t = at("Mudfoot's Big Adventure", "1-8");
		assertEquals("Mudfoot does not follow you with a pet. Pick up your cat or other pet first.", pets.say(t, true, false));
		assertNull(pets.say(t, false, true));
		assertNull(pets.say(at("Cook's Assistant", "1"), true, true));
	}

	@Test
	public void knowsACatByItsName()
	{
		assertTrue(pets.any(Arrays.asList("Rope", "Kitten")));
		assertFalse(pets.any(Arrays.asList("Rope", "Wooden cat", "Pet rock")));
	}
}
