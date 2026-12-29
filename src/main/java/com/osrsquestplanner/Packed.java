package com.osrsquestplanner;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Makes the saved route a quarter of its size, so that it is no burden on RuneLite's settings. */
class Packed
{
	private Packed()
	{
	}

	static String pack(String text)
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (GZIPOutputStream zip = new GZIPOutputStream(out))
		{
			zip.write(text.getBytes(StandardCharsets.UTF_8));
		}
		catch (IOException e)
		{
			throw new IllegalStateException(e);
		}
		return Base64.getEncoder().encodeToString(out.toByteArray());
	}

	/** The text again, or null when it is damaged or larger than any route. */
	static String unpack(String packed)
	{
		if (packed == null || packed.isEmpty())
		{
			return null;
		}
		try (GZIPInputStream zip = new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(packed))))
		{
			byte[] b = zip.readNBytes(RouteFile.LONGEST + 1);
			return b.length > RouteFile.LONGEST ? null : new String(b, StandardCharsets.UTF_8);
		}
		catch (IOException | IllegalArgumentException e)
		{
			return null;
		}
	}
}
