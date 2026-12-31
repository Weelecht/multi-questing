package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;

/** Buttons of the same width beside each other. RuneLite has no buttons for boxes on screen, so this only draws them; StepOverlay hears the click. */
class ButtonRow implements LayoutableRenderableEntity
{
	private static final int GAP = 4;
	private static final int ABOVE = 4;
	private static final Color FACE = new Color(30, 70, 45);
	private static final Color FACE_LIT = new Color(45, 110, 68);
	private static final Color EDGE = new Color(110, 220, 120);
	/** A button that does nothing right now. */
	private static final Color FACE_OFF = new Color(48, 48, 48);
	private static final Color EDGE_OFF = new Color(105, 105, 105);
	private static final Color WORDS_OFF = new Color(150, 150, 150);
	/** A button that draws the eye goes from its own colour to this one and back, slowly and without a jump: no blinking. */
	static final Color BRIGHT = new Color(200, 150, 30);
	private static final Color EDGE_BRIGHT = new Color(240, 220, 100);
	/** Milliseconds for one such round. */
	static final int PULSE = 1200;

	private final String lit;
	private final Set<String> off = new HashSet<>();
	private String pulsing;
	private long now;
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

	/** This button is grey: there is nothing for it to do. */
	void grey(String name)
	{
		off.add(name);
	}

	/** This button draws the eye. now: the time in milliseconds, which says how far the pulse is. */
	void pulse(String name, long now)
	{
		pulsing = name;
		this.now = now;
	}

	/** The colour of the pulse at this time, for a button that has the colour calm when it is at rest. */
	static Color pulse(Color calm, long now)
	{
		double k = 0.5 - 0.5 * Math.cos(2 * Math.PI * (Math.floorMod(now, (long) PULSE) / (double) PULSE));
		return new Color(mix(calm.getRed(), BRIGHT.getRed(), k), mix(calm.getGreen(), BRIGHT.getGreen(), k), mix(calm.getBlue(), BRIGHT.getBlue(), k));
	}

	private static int mix(int a, int b, double k)
	{
		return (int) Math.round(a + (b - a) * k);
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
			boolean grey = off.contains(name);
			boolean eye = !grey && name.equals(pulsing);
			g.setColor(grey ? FACE_OFF : name.equals(lit) ? FACE_LIT : eye ? pulse(FACE, now) : FACE);
			g.fill(b);
			g.setColor(grey ? EDGE_OFF : eye ? EDGE_BRIGHT : EDGE);
			g.draw(b);
			g.setColor(grey ? WORDS_OFF : Color.WHITE);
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
