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

/** The top of the box in one line: what it is about, and small buttons on the right. A name that is too long is cut; the side panel has it in full. RuneLite has no buttons for boxes on screen, so this only draws them; StepOverlay hears the click. */
class ButtonRow implements LayoutableRenderableEntity
{
	private static final int GAP = 3;
	private static final int BELOW = 2;
	/** Beside the words of a button, and the least a button is wide. */
	private static final int SIDE = 4;
	private static final int LEAST = 16;
	private static final Color FACE = new Color(30, 70, 45);
	private static final Color FACE_LIT = new Color(45, 110, 68);
	private static final Color EDGE = new Color(110, 220, 120);
	/** A button that does nothing right now. */
	private static final Color FACE_OFF = new Color(48, 48, 48);
	private static final Color EDGE_OFF = new Color(105, 105, 105);
	private static final Color WORDS_OFF = new Color(150, 150, 150);
	/** A button that works but keeps to the background. */
	private static final Color FACE_CALM = new Color(62, 62, 62);
	private static final Color FACE_CALM_LIT = new Color(92, 92, 92);
	private static final Color EDGE_CALM = new Color(140, 140, 140);
	/** A button that draws the eye goes from its own colour to this one and back, slowly and without a jump: no blinking. */
	static final Color BRIGHT = new Color(200, 150, 30);
	private static final Color EDGE_BRIGHT = new Color(240, 220, 100);
	/** Milliseconds for one such round. */
	static final int PULSE = 1200;

	private final String title;
	private Color titleColour;
	private final String lit;
	private final Set<String> off = new HashSet<>();
	private final Set<String> calm = new HashSet<>();
	private String pulsing;
	private long now;
	private final Rectangle bounds = new Rectangle();
	/** Seen from the corner of the box. Known after drawing. */
	private final Map<String, Rectangle> buttons = new LinkedHashMap<>();

	/** lit: the button under the mouse that a click would press, or null. */
	ButtonRow(String title, Color titleColour, String lit, String... names)
	{
		this.title = title;
		this.titleColour = titleColour;
		this.lit = lit;
		for (String n : names)
		{
			buttons.put(n, new Rectangle());
		}
	}

	/** The title in another colour. */
	void title(Color colour)
	{
		titleColour = colour;
	}

	/** This button is grey: there is nothing for it to do. */
	void grey(String name)
	{
		off.add(name);
	}

	/** This button is grey but works: for something that is seldom needed. */
	void calm(String name)
	{
		calm.add(name);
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
		int h = m.getHeight() + 1;
		int all = 0;
		for (String name : buttons.keySet())
		{
			all += width(name, m) + GAP;
		}
		int x = bounds.x + bounds.width - all + GAP;
		String words = HeaderRow.fit(title, m, bounds.width - all - GAP);
		g.setColor(Color.BLACK);
		g.drawString(words, bounds.x + 1, bounds.y + 1 + m.getAscent() + 1);
		g.setColor(titleColour);
		g.drawString(words, bounds.x, bounds.y + 1 + m.getAscent());
		for (Map.Entry<String, Rectangle> e : buttons.entrySet())
		{
			String name = e.getKey();
			Rectangle b = e.getValue();
			int w = width(name, m);
			b.setBounds(x, bounds.y, w - 1, h);
			boolean grey = off.contains(name);
			boolean eye = !grey && name.equals(pulsing);
			boolean still = calm.contains(name);
			g.setColor(grey ? FACE_OFF : name.equals(lit) ? still ? FACE_CALM_LIT : FACE_LIT : eye ? pulse(still ? FACE_CALM : FACE, now) : still ? FACE_CALM : FACE);
			g.fill(b);
			g.setColor(grey ? EDGE_OFF : eye ? EDGE_BRIGHT : still ? EDGE_CALM : EDGE);
			g.draw(b);
			g.setColor(grey ? WORDS_OFF : Color.WHITE);
			g.drawString(label(name), b.x + (b.width - m.stringWidth(label(name))) / 2, b.y + (h - m.getHeight()) / 2 + m.getAscent());
			x += w + GAP;
		}
		bounds.height = h + BELOW;
		return bounds.getSize();
	}

	private static int width(String name, FontMetrics m)
	{
		return Math.max(LEAST, m.stringWidth(label(name)) + 2 * SIDE);
	}

	/** Buttons in several rows can say the same. Then a number tells them apart, which is not drawn: "Here#2". */
	private static String label(String name)
	{
		int i = name.indexOf('#');
		return i < 0 ? name : name.substring(0, i);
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
