package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.LinkedHashMap;
import java.util.Map;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;

/** Buttons of the same width beside each other. RuneLite has no buttons for boxes on screen, so this only draws them; StepOverlay hears the click. */
class ButtonRow implements LayoutableRenderableEntity
{
	private static final int GAP = 4;
	private static final int ABOVE = 4;
	private static final Color FACE = new Color(30, 70, 45);
	private static final Color FACE_LIT = new Color(45, 110, 68);
	private static final Color EDGE = new Color(110, 220, 120);

	private final String lit;
	private final Rectangle bounds = new Rectangle();
	/** Seen from the corner of the box. Known after drawing. */
	private final Map<String, Rectangle> buttons = new LinkedHashMap<>();

	/** lit: the button under the mouse that a click would press, or null. */
	ButtonRow(String lit, String... names)
	{
		this.lit = lit;
		for (String n : names)
		{
			buttons.put(n, new Rectangle());
		}
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		FontMetrics m = g.getFontMetrics();
		int h = m.getHeight() + 4;
		int w = (bounds.width - GAP * (buttons.size() - 1)) / buttons.size();
		int x = bounds.x;
		for (Map.Entry<String, Rectangle> e : buttons.entrySet())
		{
			String name = e.getKey();
			Rectangle b = e.getValue();
			b.setBounds(x, bounds.y + ABOVE, w - 1, h);
			g.setColor(name.equals(lit) ? FACE_LIT : FACE);
			g.fill(b);
			g.setColor(EDGE);
			g.draw(b);
			g.setColor(Color.WHITE);
			g.drawString(name, b.x + (b.width - m.stringWidth(name)) / 2, b.y + (h - m.getHeight()) / 2 + m.getAscent());
			x += w + GAP;
		}
		bounds.height = h + 2 * ABOVE;
		return bounds.getSize();
	}

	/** The button at this point, or null. */
	String at(int x, int y)
	{
		return buttons.entrySet().stream().filter(e -> e.getValue().contains(x, y)).map(Map.Entry::getKey).findFirst().orElse(null);
	}

	Rectangle button(String name)
	{
		return buttons.get(name);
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
