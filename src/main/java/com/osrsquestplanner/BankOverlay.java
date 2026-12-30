package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.HashSet;
import java.util.Set;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

/** In the open bank: a frame around each item that is still to take along, with the amount under it. It goes when the amount is with you. Paint only: nothing is moved or clicked. */
@Singleton
class BankOverlay extends WidgetItemOverlay
{
	static final Color COLOUR = new Color(90, 200, 255);

	private final BankList list;
	private final Client client;
	/** The rows that were marked on the screen in this and in the frame before: BankNote names the others. */
	private Set<BankList.Row> now = new HashSet<>();
	private Set<BankList.Row> before = new HashSet<>();
	private int cycle = -1;

	@Inject
	BankOverlay(BankList list, Client client)
	{
		this.list = list;
		this.client = client;
		showOnInterfaces(InterfaceID.BANKMAIN);
	}

	@Override
	public void renderItemOverlay(Graphics2D g, int itemId, WidgetItem item)
	{
		BankList.Row r = list.mark(itemId);
		// A placeholder has no amount, and its own number anyway.
		if (r == null || item.getQuantity() < 1)
		{
			return;
		}
		Rectangle at = item.getCanvasBounds();
		Widget box = client.getWidget(InterfaceID.Bankmain.ITEMS);
		Rectangle clip = box == null ? null : box.getBounds();
		if (at == null || (clip != null && !clip.intersects(at)))
		{
			return;
		}
		drew(r);
		ItemMark.draw(g, at, clip, label(r), COLOUR, r.about);
	}

	static String label(BankList.Row r)
	{
		int n = r.inBank >= 0 ? Math.min(r.left, Math.max(r.inBank, 1)) : r.left;
		return (r.about ? "~" : "") + (n >= 100000 ? n / 1000 + "k" : String.valueOf(n));
	}

	private void turn()
	{
		int c = client.getGameCycle();
		if (c != cycle)
		{
			before = c == cycle + 1 ? now : new HashSet<>();
			now = new HashSet<>();
			cycle = c;
		}
	}

	private void drew(BankList.Row r)
	{
		turn();
		now.add(r);
	}

	/** Whether the row has its mark on the screen. */
	boolean shown(BankList.Row r)
	{
		turn();
		return now.contains(r) || before.contains(r);
	}
}
