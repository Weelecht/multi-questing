package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.function.LongSupplier;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Point;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseListener;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/** A small button beside the open bank, just above the list of BankNote: only what is still to take, and back to the whole bank. See TakeTab. */
@Singleton
class TakeTabButton extends Overlay
{
	private static final Color FACE = new Color(20, 45, 60);
	private static final Color FACE_LIT = new Color(35, 80, 105);
	private static final Color FACE_GLOW = new Color(30, 85, 115);
	/** From the top of the bank to the top of BankNote. */
	private static final int NOTE = 40;
	private static final int GAP = 4;
	/** How far the glow reaches around the button. It fills the gap to BankNote and stops there. */
	static final int GLOW = GAP;
	/** The glow swells and fades once in this many milliseconds. */
	static final int BREATH = 1600;

	private final TakeTab tab;
	private final Client client;
	private final ClientThread clientThread;
	/** As drawn last; null when it is not there. Read by the thread of the mouse. */
	private volatile Rectangle at;
	/** The time in milliseconds, for the glow. */
	LongSupplier clock = System::currentTimeMillis;

	/** Only a plain left click on the button is ours. Everything else goes on to the game. */
	final MouseListener mouse = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			Rectangle b = at;
			if (b != null && e.getButton() == MouseEvent.BUTTON1 && !e.isAltDown() && client.getGameState() == GameState.LOGGED_IN && !client.isMenuOpen() && b.contains(e.getX(), e.getY()))
			{
				e.consume();
				clientThread.invoke(tab::press);
			}
			return e;
		}
	};

	@Inject
	TakeTabButton(TakeTab tab, Client client, ClientThread clientThread)
	{
		this.tab = tab;
		this.client = client;
		this.clientThread = clientThread;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		String word = tab.word();
		Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		if (word == null || bank == null || bank.getBounds() == null)
		{
			at = null;
			return null;
		}
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics m = g.getFontMetrics();
		// As wide for the one word as for the other, so that it does not jump under the mouse.
		int w = Math.max(m.stringWidth(TakeTab.ONLY), m.stringWidth(TakeTab.WHOLE)) + 10;
		Rectangle b = place(w, m.getHeight() + 3, bank.getBounds(), client.getCanvasWidth());
		Point p = client.getMouseCanvasPosition();
		double k = strength(clock.getAsLong());
		glow(g, b, k);
		g.setColor(p != null && !client.isMenuOpen() && b.contains(p.getX(), p.getY()) ? FACE_LIT : mix(FACE, FACE_GLOW, k));
		g.fill(b);
		g.setColor(BankOverlay.COLOUR);
		g.drawRect(b.x, b.y, b.width - 1, b.height - 1);
		g.setColor(Color.WHITE);
		g.drawString(word, b.x + (b.width - m.stringWidth(word)) / 2, b.y + 2 + m.getAscent());
		at = b;
		return null;
	}

	/** From 0.35 to 1 and back: it never goes out while the bank is open. */
	static double strength(long now)
	{
		return 0.675 - 0.325 * Math.cos(2 * Math.PI * Math.floorMod(now, (long) BREATH) / BREATH);
	}

	/** Rings around the button, weaker the further out. */
	private static void glow(Graphics2D g, Rectangle b, double k)
	{
		Color c = BankOverlay.COLOUR;
		for (int i = GLOW; i > 0; i--)
		{
			g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (210 * k * (GLOW + 1 - i) / (GLOW + 1))));
			g.drawRoundRect(b.x - i, b.y - i, b.width - 1 + 2 * i, b.height - 1 + 2 * i, 2 * i, 2 * i);
		}
	}

	private static Color mix(Color a, Color b, double k)
	{
		return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * k), (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * k), (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * k));
	}

	/** Above the place of BankNote and on the same side: right of the bank, else left of it, else on or in its upper edge. */
	static Rectangle place(int w, int h, Rectangle bank, int canvasWidth)
	{
		int right = bank.x + bank.width + GAP;
		int left = bank.x - GAP - w;
		int y = Math.max(0, bank.y + NOTE - GAP - h);
		if (right + w <= canvasWidth)
		{
			return new Rectangle(right, y, w, h);
		}
		if (left >= 0)
		{
			return new Rectangle(left, y, w, h);
		}
		return new Rectangle(bank.x + GAP, bank.y - h - 2 >= 0 ? bank.y - h - 2 : y, w, h);
	}
}
