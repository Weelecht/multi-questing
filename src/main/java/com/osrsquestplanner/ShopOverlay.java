package com.osrsquestplanner;

import static com.osrsquestplanner.Colours.*;

import java.awt.*;
import java.awt.Point;
import java.util.*;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.*;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.*;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.*;
import net.runelite.client.ui.overlay.components.*;
import net.runelite.client.util.*;

/**
 * In a shop: a frame around each item that the route wants bought, with how many more, and a short list beside the window. It only draws.
 * It never clicks, and it changes nothing in the shop window or its menus. Only the normal shop window: other kinds of shops are left alone.
 */
class ShopOverlay extends WidgetItemOverlay
{
	private static final Stroke SOLID = new BasicStroke(2);
	private static final Stroke DASHED = new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1, new float[]{4, 3}, 0);
	private static final int TINT = 45;
	private static final int WIDTH = 150;
	private static final int GAP = 4;
	private static final Color DIM = new Color(190, 190, 190);

	private final Client client;
	private final PlannerRoutePlugin plugin;
	private final PlannerRouteConfig config;
	private final ItemManager itemManager;
	/** The list beside the shop window. An overlay of its own, so that the chat box cannot cover it. */
	final Note note;
	private ShopList.Plan plan = ShopList.Plan.NOTHING;
	/** The game tick that the plan is from: it is worked out once a tick for both overlays, not for every picture. */
	private int planAt = -1;
	/** Whether a shop was open when the plan was made: a window that opens does not wait for the next tick. */
	private boolean planOpen;
	/** How often the plan was worked out. */
	int reads;

	@Inject
	ShopOverlay(Client client, PlannerRoutePlugin plugin, PlannerRouteConfig config, ItemManager itemManager)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.itemManager = itemManager;
		note = new Note();
		showOnInterfaces(InterfaceID.SHOPMAIN);
	}

	/** What to mark in the shop that is open now. Nothing when no shop is open. On the client thread. */
	ShopList.Plan plan()
	{
		boolean open = Windows.open(client, InterfaceID.Shopmain.ITEMS) != null;
		int tick = client.getTickCount();
		// What the player has and what the shop has change with the game tick, not between two pictures.
		if (planAt != tick || planOpen != open)
		{
			planAt = tick;
			planOpen = open;
			plan = read();
			reads++;
		}
		return plan;
	}

	private ShopList.Plan read()
	{
		Shown shown = plugin.shown();
		Tracker tracker = plugin.tracker();
		Widget stock = Windows.open(client, InterfaceID.Shopmain.ITEMS);
		// Nothing while the player does something else than the route, like all our marks.
		if (!config.shop() || shown == null || shown.lead.paused || tracker == null || stock == null)
		{
			return ShopList.Plan.NOTHING;
		}
		Widget[] items = stock.getDynamicChildren();
		List<ShopList.Slot> slots = new ArrayList<>();
		for (Widget w : items == null ? new Widget[0] : items)
		{
			if (w != null && w.getItemId() > 0 && !w.isSelfHidden())
			{
				slots.add(new ShopList.Slot(w.getIndex(), itemManager.canonicalize(w.getItemId()), w.getItemQuantity()));
			}
		}
		Bag bag = plugin.bag();
		ShopList.Have have = new ShopList.Have()
		{
			@Override
			public int owned(int[] ids)
			{
				return bag.owned(ids);
			}

			@Override
			public int withYou(int[] ids)
			{
				Map<Integer, Integer> bank = bag.bank();
				long there = 0;
				for (int id : bank == null ? new int[0] : ids)
				{
					there += bank.getOrDefault(id, 0);
				}
				return (int) Math.max(0, bag.owned(ids) - there);
			}
		};
		return ShopList.plan(ShopList.wants(tracker, have, plugin.here(), title(), Packs.ALL), slots, Packs.ALL, have, Packs.COINS, this::name);
	}

	/** The shop's name at the top of its window, or null. */
	private String title()
	{
		Widget frame = client.getWidget(InterfaceID.Shopmain.FRAME);
		Widget[] parts = frame == null ? null : frame.getDynamicChildren();
		for (Widget w : parts == null ? new Widget[0] : parts)
		{
			if (w != null && w.getText() != null && !w.getText().isEmpty())
			{
				return Text.removeTags(w.getText());
			}
		}
		return null;
	}

	private String name(int item)
	{
		ItemComposition c = client.getItemDefinition(item);
		return c == null ? null : c.getName();
	}

	@Override
	public void renderItemOverlay(Graphics2D g, int itemId, WidgetItem item)
	{
		Widget w = item.getWidget();
		// Only the shop's own stock: the player's items beside it are not for sale.
		if (w == null || w.getId() >>> 16 != InterfaceID.SHOPMAIN)
		{
			return;
		}
		ShopList.Mark m = plan().mark(w.getIndex(), itemManager.canonicalize(itemId));
		if (m == null)
		{
			return;
		}
		Widget list = w.getParent();
		draw(g, item.getCanvasBounds(), list == null ? null : list.getBounds(), m, m.low ? config.aboutColour() : config.exactColour());
	}

	/** A frame and a few words. A dashed frame is for a later stop. Nothing is drawn outside the list of the shop, which scrolls. */
	static void draw(Graphics2D g, Rectangle r, Rectangle list, ShopList.Mark m, Color c)
	{
		Shape clip = g.getClip();
		Stroke stroke = g.getStroke();
		if (list != null)
		{
			g.clip(list);
		}
		g.setColor(ColorUtil.colorWithAlpha(c, TINT));
		g.fillRect(r.x, r.y, r.width, r.height);
		g.setColor(c);
		g.setStroke(m.later ? DASHED : SOLID);
		g.drawRect(r.x - 1, r.y - 1, r.width + 1, r.height + 1);
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics f = g.getFontMetrics();
		int width = f.stringWidth(m.label);
		int x = r.x + (r.width - width) / 2;
		// Under the item, where the shop has a gap between its rows; in the last row that shows, inside it.
		int y = r.y + r.height + f.getAscent() + 1;
		if (list != null)
		{
			x = Math.max(list.x + 1, Math.min(x, list.x + list.width - width - 1));
			y = y + f.getDescent() > list.y + list.height ? r.y + r.height - 2 : y;
		}
		g.setColor(GROUND);
		g.fillRect(x - 1, y - f.getAscent(), width + 2, f.getAscent() + f.getDescent());
		g.setColor(c);
		g.drawString(m.label, x, y);
		g.setStroke(stroke);
		g.setClip(clip);
	}

	/** Left of the shop window when there is room, else under it, else above it, else in its corner. */
	static Point place(Rectangle window, Dimension size, int canvasWidth, int canvasHeight)
	{
		if (window.x - GAP - size.width >= 0)
		{
			return new Point(window.x - GAP - size.width, window.y);
		}
		if (window.y + window.height + GAP + size.height <= canvasHeight)
		{
			return new Point(window.x, window.y + window.height + GAP);
		}
		if (window.y - GAP - size.height >= 0)
		{
			return new Point(window.x, window.y - GAP - size.height);
		}
		return new Point(window.x + GAP, window.y + GAP);
	}

	/** The list: what to buy here, and whole sentences about stock and coins. */
	class Note extends Overlay
	{
		private final PanelComponent panel = new PanelComponent();
		private Dimension size = new Dimension(WIDTH, 60);

		private Note()
		{
			super(plugin);
			setPosition(OverlayPosition.DYNAMIC);
			setLayer(OverlayLayer.ABOVE_WIDGETS);
		}

		@Override
		public Dimension render(Graphics2D g)
		{
			ShopList.Plan p = plan();
			Widget window = Windows.open(client, InterfaceID.Shopmain.FRAME);
			if (p.isEmpty() || window == null)
			{
				return null;
			}
			panel.getChildren().clear();
			panel.setPreferredSize(new Dimension(WIDTH, 0));
			panel.getChildren().add(TitleComponent.builder().text("To buy here").color(config.exactColour()).build());
			for (ShopList.Row r : p.rows)
			{
				Color c = r.later ? DIM : Color.WHITE;
				Row.add(panel, r.left, c, r.right, c);
			}
			for (String s : p.notes)
			{
				Row.add(panel, s, config.aboutColour());
			}
			// Its size is known after it is drawn, so its place comes from the time before.
			panel.setPreferredLocation(place(window.getBounds(), size, client.getCanvasWidth(), client.getCanvasHeight()));
			Dimension d = panel.render(g);
			// The first time it only knows its edge.
			size = d == null || d.width < WIDTH ? size : d;
			return null;
		}
	}
}
