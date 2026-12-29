package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;

/** The top of the box: always one line, so that what is under it stays in place. A name that is too long is cut; the side panel has it in full. */
class HeaderRow implements LayoutableRenderableEntity
{
	private static final int GAP = 6;

	private final String left;
	private final Color leftColour;
	private final String right;
	private final Color rightColour;
	private final Rectangle bounds = new Rectangle();

	HeaderRow(String left, Color leftColour, String right, Color rightColour)
	{
		this.left = left;
		this.leftColour = leftColour;
		this.right = right;
		this.rightColour = rightColour;
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		FontMetrics m = g.getFontMetrics();
		int y = bounds.y + m.getHeight();
		int room = bounds.width - m.stringWidth(right) - GAP;
		// The name matters more than the text on the right.
		boolean both = m.stringWidth(left) <= room;
		write(g, both ? left : fit(left, m, bounds.width), leftColour, bounds.x, y);
		if (both)
		{
			write(g, right, rightColour, bounds.x + bounds.width - m.stringWidth(right), y);
		}
		bounds.height = m.getHeight();
		return bounds.getSize();
	}

	static String fit(String s, FontMetrics m, int width)
	{
		if (m.stringWidth(s) <= width)
		{
			return s;
		}
		int n = s.length();
		while (n > 0 && m.stringWidth(s.substring(0, n) + "...") > width)
		{
			n--;
		}
		return s.substring(0, n).trim() + "...";
	}

	private static void write(Graphics2D g, String s, Color colour, int x, int y)
	{
		g.setColor(Color.BLACK);
		g.drawString(s, x + 1, y + 1);
		g.setColor(colour);
		g.drawString(s, x, y);
	}

	@Override
	public Rectangle getBounds()
	{
		return bounds;
	}

	@Override
	public void setPreferredLocation(Point at)
	{
		bounds.setLocation(at);
	}

	@Override
	public void setPreferredSize(Dimension size)
	{
		bounds.width = size.width;
	}
}
