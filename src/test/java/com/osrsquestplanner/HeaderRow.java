package com.osrsquestplanner;

import java.awt.*;

/** The top of the box: always one line, so that what is under it stays in place. A name that is too long is cut; the side panel has it in full. */
class HeaderRow extends Row
{
	private static final int GAP = 6;

	private final String left;
	private final Color leftColour;
	private final String right;
	private final Color rightColour;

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
		write(g, both ? left : ButtonRow.fit(left, m, bounds.width), leftColour, bounds.x, y);
		if (both)
		{
			write(g, right, rightColour, bounds.x + bounds.width - m.stringWidth(right), y);
		}
		bounds.height = m.getHeight();
		return bounds.getSize();
	}
}
