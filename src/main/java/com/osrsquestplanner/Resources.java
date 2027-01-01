package com.osrsquestplanner;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** The files that come with the plugin, beside its classes. */
final class Resources
{
	private Resources()
	{
	}

	/** One of these files, or null when it is not there. */
	static Reader open(String name)
	{
		InputStream in = Resources.class.getResourceAsStream(name);
		return in == null ? null : new InputStreamReader(in, StandardCharsets.UTF_8);
	}

	/** What is in one of these files, or null when it is not there. */
	static <T> T read(Gson gson, String name, Class<T> type) throws IOException
	{
		try (Reader in = open(name))
		{
			return in == null ? null : gson.fromJson(in, type);
		}
	}

	/** The same as plain JSON, and also null when the file does not say that it is of this format. */
	static JsonObject json(Gson gson, String name, String format) throws IOException
	{
		JsonObject file = read(gson, name, JsonObject.class);
		return file != null && file.has("format") && format.equals(file.get("format").getAsString()) ? file : null;
	}
}
