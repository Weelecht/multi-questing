package com.osrsquestplanner;

import java.awt.*;
import java.util.*;
import java.util.List;
import lombok.RequiredArgsConstructor;

/** A text of the box over as many lines as it needs, with names in another colour. RuneLite's own line counts the marks for a colour as letters and breaks far too soon. */
@RequiredArgsConstructor
class WordsRow extends Row
{
	private final String text;
	private final Color colour;
	private final boolean[] key;
	private final Color keyColour;

	/** The lines as { from, to } in the text. */
	static List<int[]> lines(String text, FontMetrics m, int width)
	{
		List<int[]> out = new ArrayList<>();
		int from = 0;
		int to = 0;
		for (int i = 0; i < text.length(); )
		{
			int end = text.indexOf(' ', i);
			end = end < 0 ? text.length() : end;
			if (to > from && m.stringWidth(text.substring(from, end)) > width)
			{
				out.add(new int[]{from, to});
				from = i;
			}
			to = end;
			i = end + 1;
		}
		if (to > from)
		{
			out.add(new int[]{from, to});
		}
		return out;
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		FontMetrics m = g.getFontMetrics();
		int y = bounds.y;
		for (int[] l : lines(text, m, bounds.width))
		{
			y += m.getHeight();
			for (int i = l[0]; i < l[1]; )
			{
				int end = i + 1;
				while (end < l[1] && key[end] == key[i])
				{
					end++;
				}
				String part = text.substring(i, end);
				int x = bounds.x + m.stringWidth(text.substring(l[0], i));
				write(g, part, key[i] ? keyColour : colour, x, y);
				i = end;
			}
		}
		bounds.height = y - bounds.y;
		return bounds.getSize();
	}
}
