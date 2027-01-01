package com.osrsquestplanner;

import com.google.gson.*;
import java.util.*;
import javax.inject.*;
import lombok.RequiredArgsConstructor;

/** Where the banks are: banks.json beside guide.json, made by runelite/scripts/plugin-teleports.mjs from the wiki's list. Only real banks, no deposit boxes. */
@Singleton
final class Banks
{
	static final String FILE = "banks.json";
	static final String FORMAT = "osrs-quest-planner-banks";
	/** Farther than this is no bank to send anyone to. */
	static final int FAR = 400;

	@RequiredArgsConstructor
	static final class Bank
	{
		final String name;
		/** As the game has it. */
		final Spot at;
		/** On the surface map, where the route keeps what lies below ground. */
		final int x;
		final int y;

		int distance(Spot s)
		{
			return Math.min(at.distance(s), Math.max(Math.abs(x - s.x), Math.abs(y - s.y)));
		}
	}

	private final List<Bank> banks;

	@Inject
	Banks(Gson gson)
	{
		this(read(gson));
	}

	Banks(List<Bank> banks)
	{
		this.banks = List.copyOf(banks);
	}

	static Banks load(Gson gson)
	{
		return new Banks(gson);
	}

	private static List<Bank> read(Gson gson)
	{
		List<Bank> out = new ArrayList<>();
		try
		{
			JsonObject file = Resources.json(gson, FILE, FORMAT);
			if (file == null || !file.has("banks"))
			{
				return out;
			}
			for (JsonElement e : file.getAsJsonArray("banks"))
			{
				JsonArray b = e.getAsJsonArray();
				Spot at = new Spot(b.get(1).getAsInt(), b.get(2).getAsInt(), b.get(3).getAsInt());
				out.add(new Bank(b.get(0).getAsString(), at, b.size() > 5 ? b.get(4).getAsInt() : at.x, b.size() > 5 ? b.get(5).getAsInt() : at.y));
			}
		}
		catch (Exception e)
		{
			// Without the list nothing is near a bank: the marks in the bank still work, the look ahead is shorter.
			out.clear();
		}
		return out;
	}

	int size()
	{
		return banks.size();
	}

	/** The bank nearest to this place whatever the floor, or null when the place is unknown or none is within FAR tiles. */
	Bank nearest(Spot here)
	{
		Bank best = null;
		int least = FAR + 1;
		if (here != null)
		{
			for (Bank b : banks)
			{
				int d = b.distance(here);
				if (d < least)
				{
					least = d;
					best = b;
				}
			}
		}
		return best;
	}

	boolean near(Spot s, int tiles)
	{
		Bank b = nearest(s);
		return b != null && b.distance(s) <= tiles;
	}
}
