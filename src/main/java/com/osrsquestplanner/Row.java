package com.osrsquestplanner;

import java.awt.*;
import lombok.Getter;
import net.runelite.client.ui.overlay.components.*;

/** A row of ours in the box: the box says where it is and how wide, and it knows how high it is after drawing. */
abstract class Row implements LayoutableRenderableEntity
{
	@Getter
	final Rectangle bounds = new Rectangle();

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

	/** Words with a shadow. */
	static void write(Graphics2D g, String words, Color colour, int x, int y)
	{
		g.setColor(Color.BLACK);
		g.drawString(words, x + 1, y + 1);
		g.setColor(colour);
		g.drawString(words, x, y);
	}

	/** One of RuneLite's own lines. */
	static LineComponent line(String words, Color colour)
	{
		return line(words, colour, null, Color.WHITE);
	}

	static LineComponent line(String left, Color leftColour, String right, Color rightColour)
	{
		return LineComponent.builder().left(left).leftColor(leftColour).right(right).rightColor(rightColour).build();
	}

	static void add(PanelComponent to, String words, Color colour)
	{
		to.getChildren().add(line(words, colour));
	}

	static void add(PanelComponent to, String left, Color leftColour, String right, Color rightColour)
	{
		to.getChildren().add(line(left, leftColour, right, rightColour));
	}
}
