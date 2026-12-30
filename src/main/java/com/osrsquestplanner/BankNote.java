package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/** Beside the open bank: what is still to take along but lies in another tab or further down, by name. We never scroll or change the tab ourselves. */
@Singleton
class BankNote extends Overlay
{
	static final int MOST = 8;
	private static final Color GROUND = new Color(0, 0, 0, 170);

	private final BankList list;
	private final BankOverlay marks;
	private final Client client;

	@Inject
	BankNote(BankList list, BankOverlay marks, Client client)
	{
		this.list = list;
		this.marks = marks;
		this.client = client;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		if (bank == null || bank.isHidden())
		{
			return null;
		}
		List<String> lines = lines(list.rows(), marks::shown);
		if (lines.isEmpty())
		{
			return null;
		}
		draw(g, lines, bank.getBounds(), client.getCanvasWidth(), client.getCanvasHeight());
		return null;
	}

	/** The rows that the bank has but does not show now. shown: whether a row has its mark on the screen. */
	static List<String> lines(List<BankList.Row> rows, Predicate<BankList.Row> shown)
	{
		List<String> out = new ArrayList<>();
		int more = 0;
		for (BankList.Row r : rows)
		{
			if (r.left == 0 || r.inBank == 0 || r.place == null || shown.test(r))
			{
				continue;
			}
			if (out.size() > MOST)
			{
				more++;
				continue;
			}
			if (out.isEmpty())
			{
				out.add("Take along, not on this screen:");
			}
			out.add(BankOverlay.label(r) + " x " + r.name + " (" + r.place + ")");
		}
		if (more > 0)
		{
			out.add("and " + more + " more");
		}
		return out;
	}

	/** To the right of the bank, else to its left, else on its upper edge. */
	static Rectangle draw(Graphics2D g, List<String> lines, Rectangle bank, int canvasWidth, int canvasHeight)
	{
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics m = g.getFontMetrics();
		int w = 0;
		for (String l : lines)
		{
			w = Math.max(w, m.stringWidth(l));
		}
		w += 8;
		int h = lines.size() * m.getHeight() + 6;
		int x = bank.x + bank.width + 4 + w <= canvasWidth ? bank.x + bank.width + 4 : bank.x - 4 - w >= 0 ? bank.x - 4 - w : bank.x + 4;
		int y = Math.max(0, Math.min(bank.y + 40, canvasHeight - h));
		g.setColor(GROUND);
		g.fillRect(x, y, w, h);
		g.setColor(BankOverlay.COLOUR);
		g.drawRect(x, y, w - 1, h - 1);
		for (int i = 0; i < lines.size(); i++)
		{
			g.setColor(i == 0 ? BankOverlay.COLOUR : Color.WHITE);
			g.drawString(lines.get(i), x + 4, y + 3 + m.getAscent() + i * m.getHeight());
		}
		return new Rectangle(x, y, w, h);
	}
}
