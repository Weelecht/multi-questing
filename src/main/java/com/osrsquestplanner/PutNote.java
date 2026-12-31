package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/** Beside the open bank or deposit box, at its foot: what to put away, how many places are free after that, and how many the coming steps fill. */
@Singleton
class PutNote extends Overlay
{
	static final int MOST = 7;
	private static final int LONGEST = 44;
	private static final Color GROUND = new Color(0, 0, 0, 170);
	private static final Color WARN = new Color(255, 110, 100);

	private final Holdings holdings;
	private final Client client;
	private final BankList list;
	private final BankOverlay marks;

	@Inject
	PutNote(Holdings holdings, Client client, BankList list, BankOverlay marks)
	{
		this.holdings = holdings;
		this.client = client;
		this.list = list;
		this.marks = marks;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		boolean box = bank == null || bank.isHidden();
		if (box)
		{
			bank = client.getWidget(InterfaceID.BankDepositbox.UNIVERSE);
		}
		if (bank == null || bank.isHidden())
		{
			return null;
		}
		List<String> lines = lines(holdings.stock());
		if (lines.isEmpty())
		{
			return null;
		}
		// Never over the pack that the frames are in, nor over the list of what to take along.
		List<Rectangle> avoid = new ArrayList<>();
		Widget pack = client.getWidget(box ? InterfaceID.BankDepositbox.INVENTORY : InterfaceID.Bankside.ITEMS);
		if (pack != null && !pack.isHidden() && pack.getBounds() != null)
		{
			avoid.add(pack.getBounds());
		}
		Rectangle theirs = box ? null : box(g, BankNote.lines(list.rows(), marks::shown), bank.getBounds(), client.getCanvasWidth(), client.getCanvasHeight());
		if (theirs != null)
		{
			avoid.add(theirs);
		}
		draw(g, lines, bank.getBounds(), avoid, client.getCanvasWidth(), client.getCanvasHeight());
		return null;
	}

	/** Where BankNote draws these lines: the same sums as there. Null for no lines. */
	static Rectangle box(Graphics2D g, List<String> lines, Rectangle bank, int canvasWidth, int canvasHeight)
	{
		if (lines.isEmpty())
		{
			return null;
		}
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics m = g.getFontMetrics();
		int w = 8;
		for (String l : lines)
		{
			w = Math.max(w, m.stringWidth(l) + 8);
		}
		int h = lines.size() * m.getHeight() + 6;
		int x = bank.x + bank.width + 4 + w <= canvasWidth ? bank.x + bank.width + 4 : bank.x - 4 - w >= 0 ? bank.x - 4 - w : bank.x + 4;
		return new Rectangle(x, Math.max(0, Math.min(bank.y + 40, canvasHeight - h)), w, h);
	}

	/**
	 * Where a list of this size goes: right of the bank at its foot, right of it under its top, left of it, under it, above it: the first
	 * of these that is inside the window and covers nothing of avoid. When none is, under the bank.
	 */
	static Rectangle place(int w, int h, Rectangle bank, List<Rectangle> avoid, int canvasWidth, int canvasHeight)
	{
		int right = bank.x + bank.width + 4;
		Rectangle[] tries = {
			new Rectangle(right, bank.y + bank.height - h - 4, w, h),
			new Rectangle(right, bank.y + 40, w, h),
			new Rectangle(bank.x - 4 - w, bank.y + bank.height - h - 4, w, h),
			new Rectangle(bank.x + 4, bank.y + bank.height + 2, w, h),
			new Rectangle(bank.x + 4, bank.y - h - 2, w, h)};
		for (Rectangle r : tries)
		{
			if (r.x >= 0 && r.y >= 0 && r.x + r.width <= canvasWidth && r.y + r.height <= canvasHeight && avoid.stream().noneMatch(r::intersects))
			{
				return r;
			}
		}
		Rectangle last = tries[3];
		last.y = Math.max(0, Math.min(last.y, canvasHeight - h));
		return last;
	}

	/** The first line is the heading. A line that warns begins with "!". */
	static List<String> lines(Stock s)
	{
		List<String> out = new ArrayList<>();
		if (s == null)
		{
			return out;
		}
		List<Stock.Row> puts = s.puts();
		if (!puts.isEmpty())
		{
			out.add("Put away " + puts.size() + ":");
			for (Stock.Row r : puts.subList(0, Math.min(MOST, puts.size())))
			{
				out.add(Shown.cut(r.putLabel(), LONGEST));
			}
			if (puts.size() > MOST)
			{
				out.add("and " + (puts.size() - MOST) + " more");
			}
		}
		List<Stock.Row> takes = s.takes();
		if (!takes.isEmpty())
		{
			out.add("Take out as well:");
			for (Stock.Row r : takes.subList(0, Math.min(Needs.NAMED, takes.size())))
			{
				out.add(Shown.cut(r.takeLabel(), LONGEST));
			}
			if (takes.size() > Needs.NAMED)
			{
				out.add("and " + (takes.size() - Needs.NAMED) + " more");
			}
		}
		Room room = s.room;
		if (room.free >= 0 && (!puts.isEmpty() || room.peak > 0))
		{
			out.add((out.isEmpty() ? "Free places: " : "Free places after this: ") + Math.max(0, room.after()));
		}
		if (room.split() != null)
		{
			for (String part : wrap(room.split()))
			{
				out.add("!" + part);
			}
		}
		else if (room.keep() != null)
		{
			out.add((room.free >= 0 && room.after() < room.peak ? "!" : "") + Shown.cut(room.keep(), LONGEST + 10));
		}
		if (room.foodWords() != null)
		{
			out.add("!" + room.foodWords());
		}
		return out;
	}

	private static List<String> wrap(String words)
	{
		List<String> out = new ArrayList<>();
		StringBuilder b = new StringBuilder();
		for (String w : words.split(" "))
		{
			if (b.length() > 0 && b.length() + 1 + w.length() > LONGEST + 6)
			{
				out.add(b.toString());
				b.setLength(0);
			}
			b.append(b.length() > 0 ? " " : "").append(w);
		}
		if (b.length() > 0)
		{
			out.add(b.toString());
		}
		return out;
	}

	static Rectangle draw(Graphics2D g, List<String> lines, Rectangle bank, List<Rectangle> avoid, int canvasWidth, int canvasHeight)
	{
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics m = g.getFontMetrics();
		int w = 0;
		for (String l : lines)
		{
			w = Math.max(w, m.stringWidth(l.startsWith("!") ? l.substring(1) : l));
		}
		w += 8;
		int h = lines.size() * m.getHeight() + 6;
		Rectangle at = place(w, h, bank, avoid, canvasWidth, canvasHeight);
		int x = at.x;
		int y = at.y;
		g.setColor(GROUND);
		g.fillRect(x, y, w, h);
		g.setColor(PutOverlay.COLOUR);
		g.drawRect(x, y, w - 1, h - 1);
		for (int i = 0; i < lines.size(); i++)
		{
			String l = lines.get(i);
			boolean warn = l.startsWith("!");
			g.setColor(warn ? WARN : i == 0 ? PutOverlay.COLOUR : Color.WHITE);
			g.drawString(warn ? l.substring(1) : l, x + 4, y + 3 + m.getAscent() + i * m.getHeight());
		}
		return new Rectangle(x, y, w, h);
	}
}
