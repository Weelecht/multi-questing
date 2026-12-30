package com.osrsquestplanner;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import net.runelite.client.ui.FontManager;

/** How we mark an item in a list of the game: a tint, a frame and a few words under it. The same in the bank and in a shop. Only paint. */
final class ItemMark
{
	private static final float[] DASHES = {4, 3};

	private ItemMark()
	{
	}

	/**
	 * item: where the item is drawn. clip: the list it is in, so that nothing is painted over what lies around it, or null.
	 * label: the amount or a short word, or null: under the item, or inside it at the foot when the list ends there, and never past the list's sides.
	 * dashed: for a rough amount.
	 */
	static void draw(Graphics2D g, Rectangle item, Rectangle clip, String label, Color colour, boolean dashed)
	{
		if (item == null || (clip != null && !clip.intersects(item)))
		{
			return;
		}
		Shape before = g.getClip();
		if (clip != null)
		{
			g.clip(clip);
		}
		g.setColor(new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), 45));
		g.fillRect(item.x, item.y, item.width, item.height);
		g.setColor(colour);
		g.setStroke(dashed ? new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, DASHES, 0) : new BasicStroke(2));
		g.drawRect(item.x - 1, item.y - 1, item.width + 1, item.height + 1);
		if (label != null && !label.isEmpty())
		{
			g.setFont(FontManager.getRunescapeSmallFont());
			FontMetrics m = g.getFontMetrics();
			int w = m.stringWidth(label);
			int x = item.x + (item.width - w) / 2;
			int y = item.y + item.height + m.getAscent() - 2;
			if (clip != null)
			{
				if (y + m.getDescent() > clip.y + clip.height)
				{
					y = item.y + item.height - m.getDescent() - 1;
				}
				x = Math.max(clip.x + 2, Math.min(x, clip.x + clip.width - w - 2));
			}
			g.setColor(new Color(0, 0, 0, 170));
			g.fillRect(x - 2, y - m.getAscent(), w + 4, m.getHeight());
			g.setColor(colour);
			g.drawString(label, x, y);
		}
		g.setClip(before);
	}
}
