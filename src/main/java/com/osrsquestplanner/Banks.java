package com.osrsquestplanner;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;

/** Where the banks are: banks.json beside guide.json, made by runelite/scripts/plugin-teleports.mjs from the wiki's list. Only real banks, no deposit boxes. */
@Singleton
final class Banks
{
	static final String FILE = "banks.json";
	static final String FORMAT = "osrs-quest-planner-banks";
	/** Farther than this is no bank to send anyone to. */
	static final int FAR = 400;

	static final class Bank
	{
		final String name;
		/** As the game has it. */
		final Spot at;
		/** On the surface map, where the route keeps what lies below ground. */
		final int x;
		final int y;

		Bank(String name, Spot at, int x, int y)
		{
			this.name = name;
			this.at = at;
			this.x = x;
			this.y = y;
		}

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
		this.banks = Collections.unmodifiableList(new ArrayList<>(banks));
	}

	static Banks load(Gson gson)
	{
		return new Banks(gson);
	}

	private static List<Bank> read(Gson gson)
	{
		List<Bank> out = new ArrayList<>();
		try (InputStream in = Banks.class.getResourceAsStream(FILE))
		{
			if (in == null)
			{
				return out;
			}
			try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				JsonObject file = gson.fromJson(r, JsonObject.class);
				if (file == null || !file.has("format") || !FORMAT.equals(file.get("format").getAsString()) || !file.has("banks"))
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
