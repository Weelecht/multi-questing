package com.osrsquestplanner;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import net.runelite.client.ui.FontManager;

/** The signs and lines for the next steps, in the look of the web page's map (web/src/styles.css, .pin.sub and .paths). For the minimap and, larger, the world map. */
class MapLook
{
	private static final Color STEP = new Color(0x243b8a);
	private static final Color PICKUP = new Color(0x0b6b63);
	private static final Color TRAVEL = new Color(0x7a5200);
	private static final Color ROUGH = new Color(0xdfe4f4);
	private static final Color ROUGH_TEXT = new Color(0x1b2c68);
	private static final Color CASING = new Color(0x14210f);
	private static final Color WALK = Color.WHITE;
	private static final Color FIRST_WALK = new Color(0xffd84a);

	private MapLook()
	{
	}

	/** faint: the place is further on in this direction. dashed: also when the place itself is exact, for another floor. */
	static Rectangle sign(Graphics2D g, int x, int y, String text, Ahead.Sign s, boolean dashed, boolean faint, boolean large)
	{
		g.setFont(large ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeSmallFont());
		FontMetrics m = g.getFontMetrics();
		int h = large ? 18 : 13;
		int w = Math.max(h, m.stringWidth(text) + (large ? 10 : 7));
		boolean rough = !s.spot.exact;
		Color colour = s.kind == Line.Kind.PICKUP ? PICKUP : s.kind == Line.Kind.TRAVEL ? TRAVEL : STEP;
		RoundRectangle2D box = new RoundRectangle2D.Double(x - w / 2.0, y - h / 2.0, w, h, 6, 6);
		int alpha = faint ? 190 : 255;
		float edge = large ? 1.6f : 1.2f;
		g.setColor(alpha(rough ? ROUGH : colour, alpha));
		g.fill(box);
		g.setColor(alpha(rough ? colour : Color.WHITE, alpha));
		g.setStroke(rough || dashed ? new BasicStroke(edge, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[]{3, 2}, 0) : new BasicStroke(edge));
		g.draw(box);
		g.setColor(rough ? ROUGH_TEXT : Color.WHITE);
		g.drawString(text, x - m.stringWidth(text) / 2, y + (m.getAscent() - m.getDescent()) / 2 + 1);
		return box.getBounds();
	}

	/** The flag where the route starts: a sign on a pole whose foot is on the square, so that a numbered sign there stays in sight. edge: the start lies further on in this direction. */
	static Rectangle start(Graphics2D g, int x, int y, boolean edge, boolean large)
	{
		g.setFont(large ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeSmallFont());
		FontMetrics m = g.getFontMetrics();
		int h = large ? 18 : 13;
		int w = m.stringWidth(START) + (large ? 10 : 7);
		int up = edge ? 0 : large ? 28 : 20;
		if (!edge)
		{
			g.setStroke(new BasicStroke(large ? 4 : 3));
			g.setColor(CASING);
			g.drawLine(x, y, x, y - up);
			g.setStroke(new BasicStroke(large ? 2 : 1.4f));
			g.setColor(Color.WHITE);
			g.drawLine(x, y, x, y - up);
			g.setColor(BEGIN);
			g.fillOval(x - 4, y - 4, 8, 8);
			g.setColor(Color.WHITE);
			g.drawOval(x - 4, y - 4, 8, 8);
		}
		RoundRectangle2D box = new RoundRectangle2D.Double(x - w / 2.0, y - up - h / 2.0, w, h, 4, 4);
		g.setColor(edge ? alpha(BEGIN, 190) : BEGIN);
		g.fill(box);
		g.setColor(Color.WHITE);
		g.setStroke(new BasicStroke(large ? 1.6f : 1.2f));
		g.draw(box);
		g.drawString(START, x - m.stringWidth(START) / 2, y - up + (m.getAscent() - m.getDescent()) / 2 + 1);
		return box.getBounds();
	}

	/** Half the width of the flag on the large map, and a little. */
	static final int START_HALF = 30;
	private static final String START = "START";
	private static final Color BEGIN = new Color(0x17803d);

	/** A dark edge with a light line on it, dashed when one end is only about right. */
	static void line(Graphics2D g, Path2D line, Ahead.Leg leg, boolean large)
	{
		float walked = large ? leg.first ? 3.4f : 2.4f : 1.7f;
		g.setColor(leg.exact() ? CASING : alpha(CASING, 140));
		g.setStroke(new BasicStroke(large ? walked + 2.6f : 3.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(line);
		g.setColor(leg.first ? FIRST_WALK : WALK);
		float dash = large ? 6 : 4;
		g.setStroke(leg.exact() ? new BasicStroke(walked, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND) : new BasicStroke(walked, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[]{dash, dash}, 0));
		g.draw(line);
	}

	/** An arrowhead that points along (dx, dy). */
	static void head(Graphics2D g, double x, double y, double dx, double dy, Ahead.Leg leg)
	{
		double far = Math.hypot(dx, dy);
		if (far == 0)
		{
			return;
		}
		double ux = dx / far * 6;
		double uy = dy / far * 6;
		Path2D head = new Path2D.Double();
		head.moveTo(x + ux, y + uy);
		head.lineTo(x - ux - uy, y - uy + ux);
		head.lineTo(x - ux + uy, y - uy - ux);
		head.closePath();
		g.setColor(leg.first ? FIRST_WALK : WALK);
		g.fill(head);
		g.setColor(CASING);
		g.setStroke(new BasicStroke(1.3f));
		g.draw(head);
	}

	private static Color alpha(Color c, int alpha)
	{
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
	}
}
