package com.osrsquestplanner;

import static com.osrsquestplanner.Colours.*;

import java.awt.*;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.ColorUtil;

/** How we mark an item in a list of the game: a tint, a frame and a few words under it. The same in the bank and in a shop. Only paint. */
final class ItemMark
{
	private static final Stroke THIN = new BasicStroke(1);
	private static final Stroke SOLID = new BasicStroke(2);
	private static final Stroke DASHED = new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[]{4, 3}, 0);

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
		g.setColor(ColorUtil.colorWithAlpha(colour, 45));
		g.fillRect(item.x, item.y, item.width, item.height);
		g.setColor(colour);
		g.setStroke(dashed ? DASHED : SOLID);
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
			g.setColor(GROUND);
			g.fillRect(x - 2, y - m.getAscent(), w + 4, m.getHeight());
			g.setColor(colour);
			g.drawString(label, x, y);
		}
		g.setClip(before);
	}

	/** Only a thin frame with a tint in it. tint: how strong, up to 255. */
	static void frame(Graphics2D g, Rectangle r, Color colour, int tint)
	{
		g.setColor(ColorUtil.colorWithAlpha(colour, tint));
		g.fill(r);
		g.setColor(colour);
		g.setStroke(THIN);
		g.drawRect(r.x, r.y, r.width - 1, r.height - 1);
	}
}
