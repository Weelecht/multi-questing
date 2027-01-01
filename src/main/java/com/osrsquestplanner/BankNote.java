package com.osrsquestplanner;

import static com.osrsquestplanner.Colours.*;

import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.Predicate;
import javax.inject.*;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.*;

/** Beside the open bank: what is still to take along but lies in another tab or further down, by name. We never scroll or change the tab ourselves. */
@Singleton
class BankNote extends Overlay
{
	static final int MOST = 8;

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
		Widget bank = Windows.open(client, InterfaceID.Bankmain.UNIVERSE);
		List<String> lines = bank == null ? List.of() : lines(list.rows(), marks::shown);
		if (!lines.isEmpty())
		{
			draw(g, lines, bank.getBounds(), client.getCanvasWidth(), client.getCanvasHeight());
		}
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

	static Rectangle draw(Graphics2D g, List<String> lines, Rectangle bank, int canvasWidth, int canvasHeight)
	{
		return draw(g, lines, box(g, lines, bank, canvasWidth, canvasHeight), BankOverlay.COLOUR);
	}

	/** Where these lines go: to the right of the bank, else to its left, else on its upper edge. */
	static Rectangle box(Graphics2D g, List<String> lines, Rectangle bank, int canvasWidth, int canvasHeight)
	{
		Rectangle at = size(g, lines);
		int right = bank.x + bank.width + 4;
		int left = bank.x - 4 - at.width;
		at.setLocation(right + at.width <= canvasWidth ? right : left >= 0 ? left : bank.x + 4, Math.max(0, Math.min(bank.y + 40, canvasHeight - at.height)));
		return at;
	}

	/** How large these lines are together. */
	static Rectangle size(Graphics2D g, List<String> lines)
	{
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics m = g.getFontMetrics();
		return new Rectangle(lines.stream().mapToInt(l -> m.stringWidth(words(l))).max().orElse(0) + 8, lines.size() * m.getHeight() + 6);
	}

	/** Without the "!" that a line that warns begins with. */
	private static String words(String line)
	{
		return line.startsWith("!") ? line.substring(1) : line;
	}

	/** The lines on a dark ground with a frame. The first one is the heading, and a line that warns is red. */
	static Rectangle draw(Graphics2D g, List<String> lines, Rectangle at, Color colour)
	{
		g.setColor(GROUND);
		g.fill(at);
		g.setColor(colour);
		g.drawRect(at.x, at.y, at.width - 1, at.height - 1);
		FontMetrics m = g.getFontMetrics();
		for (int i = 0; i < lines.size(); i++)
		{
			String l = lines.get(i);
			g.setColor(l.startsWith("!") ? BAD : i == 0 ? colour : Color.WHITE);
			g.drawString(words(l), at.x + 4, at.y + 3 + m.getAscent() + i * m.getHeight());
		}
		return at;
	}
}
