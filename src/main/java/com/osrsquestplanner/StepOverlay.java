package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.Point;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseListener;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;

/** The small box with the current step, with arrows to look at the steps around it. */
class StepOverlay extends OverlayPanel
{
	private static final int WIDTH = 240;
	private static final int LONGEST_TEXT = 280;
	private static final int LONGEST_UNTIL = 90;
	private static final int MOST_ITEMS = 6;
	private static final int MOST_ANSWERS = 5;
	private static final int MOST_FOES = 5;
	private static final int MOST_RIDES = 4;
	private static final Color GOOD = new Color(110, 220, 120);
	private static final Color BANK = new Color(240, 220, 100);
	private static final Color BAD = new Color(255, 110, 100);
	private static final Color QUIET = new Color(180, 180, 180);
	private static final Color DANGER = new Color(220, 50, 40);
	private static final Color WARNING = new Color(255, 150, 40);
	private static final Color HEADING = new Color(230, 200, 120);
	static final String BACK = "<";
	static final String FORWARD = ">";

	private final PlannerRoutePlugin plugin;
	private final PlannerRouteConfig config;
	private final Client client;
	/** As drawn last; null when the box is not there. */
	private volatile ButtonRow buttons;
	/** The button that the mouse is on, when nothing of the game lies over it. */
	private volatile String lit;
	/** The items, on a ground of their own. Kept, because RuneLite draws that ground in the size of the time before. */
	private final PanelComponent items = new PanelComponent();
	/** The boats and teleports to this step, on the same ground. */
	private final PanelComponent transport = new PanelComponent();
	/** The monsters, with a red line around them. */
	private final PanelComponent danger = new Edged(DANGER);
	/** The same for what comes after this step, with an orange line. */
	private final PanelComponent warning = new Edged(WARNING);

	private static class Edged extends PanelComponent
	{
		private final Color colour;

		Edged(Color colour)
		{
			this.colour = colour;
			setBackgroundColor(new Color(colour.getRed() * 2 / 5, colour.getGreen() / 4, 0, 70));
		}

		@Override
		public Dimension render(Graphics2D g)
		{
			Dimension size = super.render(g);
			if (size != null && size.width > 0 && size.height > 0)
			{
				Rectangle b = getBounds();
				g.setColor(colour);
				g.drawRect(b.x, b.y, size.width - 1, size.height - 1);
			}
			return size;
		}
	}

	/** Only a plain left click on a button is ours, everything else goes on to the game. */
	final MouseListener mouse = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			// With Alt held the player is moving the box.
			String b = lit;
			if (b != null && e.getButton() == MouseEvent.BUTTON1 && !e.isAltDown() && client.getGameState() == GameState.LOGGED_IN && b.equals(button(e.getX(), e.getY())))
			{
				e.consume();
				plugin.page(FORWARD.equals(b));
			}
			return e;
		}
	};

	@Inject
	StepOverlay(PlannerRoutePlugin plugin, PlannerRouteConfig config, Client client)
	{
		super(plugin);
		this.plugin = plugin;
		this.config = config;
		this.client = client;
		setPosition(OverlayPosition.TOP_LEFT);
		panelComponent.setPreferredSize(new Dimension(WIDTH, 0));
		// Light, but faint: the coloured words on it have to stay readable.
		items.setBackgroundColor(new Color(255, 255, 255, 36));
		transport.setBackgroundColor(new Color(255, 255, 255, 36));
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		Shown s = plugin.shown();
		if (s == null || !config.overlay())
		{
			buttons = null;
			lit = null;
			return null;
		}
		lit = underMouse();
		panelComponent.getChildren().add(new HeaderRow(s.number + ": " + s.title, GOOD, "of " + s.stops, QUIET));
		// Above everything that differs in length, so that the buttons stay under the mouse from one step to the next.
		ButtonRow row = new ButtonRow(lit, BACK, FORWARD);
		panelComponent.getChildren().add(row);
		line(s.place, QUIET);
		if (s.lead.paused)
		{
			line(s.lead.chosen == null ? "The route waits: you closed Quest Helper." : "The route waits: you chose " + s.lead.chosen + " in Quest Helper.", BANK);
			line("Press Go on in the side panel to return to the route.", QUIET);
		}
		if (s.until != null)
		{
			// Only what Quest Helper does not know: where our route leaves this quest.
			line("Until: " + Shown.cut(s.until, LONGEST_UNTIL), Color.WHITE);
			if (s.lead.probablyOver)
			{
				line("Probably done here. Press Next in the side panel.", BANK);
			}
		}
		else
		{
			line(Shown.cut(s.text, LONGEST_TEXT), Color.WHITE);
			if (s.inBank())
			{
				line("You have this in your bank. No need to get it.", BANK);
			}
		}
		if (s.lead.silent)
		{
			line("Quest Helper does not show this quest, so these are our own marks.", QUIET);
		}
		danger(s);
		if (s.check != null)
		{
			pair("Check first", s.check, BANK);
		}
		if (s.about != null && !s.lead.helper)
		{
			line(s.about, config.aboutColour());
		}
		if (s.way != null && !s.lead.helper)
		{
			line(s.way, QUIET);
		}
		items(s);
		transport();
		int answers = s.lead.helper ? 0 : s.answers.size();
		for (int i = 0; i < Math.min(MOST_ANSWERS, answers); i++)
		{
			line("Answer " + s.answers.get(i), new Color(130, 200, 255));
		}
		if (answers > MOST_ANSWERS)
		{
			line("and more answers, see the side panel", QUIET);
		}
		next(s.next);
		Dimension size = super.render(graphics);
		buttons = row;
		return size;
	}

	/** What comes after this: two quiet lines, or an orange part when it is dangerous, so that there is time to get ready. */
	private void next(Next n)
	{
		warning.getChildren().clear();
		if (n == null)
		{
			return;
		}
		PanelComponent to = n.danger ? warning : panelComponent;
		if (n.danger)
		{
			add(to, n.fight ? "Next: a fight" : "Next: monsters around", WARNING);
			if (n.way != null)
			{
				add(to, n.way + ", then:", QUIET);
			}
			if (!n.action.isEmpty())
			{
				add(to, n.action, Color.WHITE);
			}
			if (n.foes != null)
			{
				add(to, n.foes, BANK);
			}
		}
		else
		{
			add(to, "Next: " + n.action, QUIET);
		}
		if (n.items() != null)
		{
			add(to, "Needs: " + n.items(), colour(n.have()));
		}
		if (n.danger)
		{
			panelComponent.getChildren().add(warning);
		}
	}

	private static Color colour(Bag.Have h)
	{
		return h == Bag.Have.CARRIED ? GOOD : h == Bag.Have.BANK || h == Bag.Have.NOTED ? BANK : h == Bag.Have.MISSING ? BAD : QUIET;
	}

	/** Who you fight or meet here; nothing when there is no one. */
	private void danger(Shown s)
	{
		danger.getChildren().clear();
		if (s.foes.isEmpty() && !s.fight)
		{
			return;
		}
		danger.getChildren().add(LineComponent.builder().left(s.foes.isEmpty() ? "This step is a fight." : "Monsters").leftColor(BAD).build());
		for (int i = 0; i < Math.min(MOST_FOES, s.foes.size()); i++)
		{
			Guide.Foe f = s.foes.get(i);
			danger.getChildren().add(LineComponent.builder().left(f.name + (f.must ? "" : " (no need to kill)")).leftColor(f.must ? Color.WHITE : QUIET)
				.right(f.level > 0 ? "level " + f.level : "").rightColor(f.must ? BANK : QUIET).build());
		}
		if (s.foes.size() > MOST_FOES)
		{
			danger.getChildren().add(LineComponent.builder().left("and " + (s.foes.size() - MOST_FOES) + " more, see the side panel").leftColor(QUIET).build());
		}
		panelComponent.getChildren().add(danger);
	}

	/** How to get there, when that is more than a walk. */
	private void transport()
	{
		transport.getChildren().clear();
		List<Ride> rides = plugin.trip().rides();
		boolean noWay = plugin.trip().noWay();
		List<Cooldown> missed = plugin.trip().missed();
		Map<Cooldown, String> saved = plugin.trip().saved();
		if (!plugin.trip().open() || (rides.isEmpty() && !noWay && missed.isEmpty() && saved.isEmpty()))
		{
			return;
		}
		add(transport, "Transport:", HEADING);
		for (int i = 0; i < Math.min(MOST_RIDES, rides.size()); i++)
		{
			Ride r = rides.get(i);
			String name = (rides.size() > 1 ? i + 1 + ". " : "") + r.what;
			if (r.cooldown != null)
			{
				if (plugin.trip().looking(r.cooldown))
				{
					transport.getChildren().add(LineComponent.builder().left(name).right("looking ahead").rightColor(QUIET).build());
					continue;
				}
				clock(name, Color.WHITE, plugin.trip().wait(r.cooldown));
				continue;
			}
			// Where to get on matters for the first one only: the others start where that one ends.
			transport.getChildren().add(LineComponent.builder().left(name).right(i > 0 || r.from == null ? "" : r.from.brief(plugin.here())).rightColor(QUIET).build());
		}
		if (rides.size() > MOST_RIDES)
		{
			add(transport, "and " + (rides.size() - MOST_RIDES) + " more", QUIET);
		}
		if (rides.isEmpty() && !noWay)
		{
			add(transport, "On foot, about " + (plugin.trip().squares() + 5) / 10 * 10 + " tiles", Color.WHITE);
		}
		// Why the way does not use them. When one is ready the way is worked out again.
		missed.forEach(c -> clock(c.label, QUIET, plugin.trip().wait(c)));
		saved.entrySet().stream().filter(e -> plugin.trip().wait(e.getKey()) == 0)
			.forEach(e -> transport.getChildren().add(LineComponent.builder().left(e.getKey().label).leftColor(QUIET).right("save for " + e.getValue()).rightColor(BANK).build()));
		if (noWay)
		{
			add(transport, rides.isEmpty() ? "Shortest Path finds no way to this place." : "This gets you nearer. Shortest Path finds no way to the place itself.", BANK);
		}
		panelComponent.getChildren().add(transport);
	}

	/** A teleport that has to wait after each use, and whether it can be used now. */
	private void clock(String name, Color colour, int minutes)
	{
		transport.getChildren().add(LineComponent.builder().left(name).leftColor(colour).right(minutes == 0 ? "available" : "in " + minutes + " min").rightColor(minutes == 0 ? GOOD : BANK).build());
	}

	/** The items apart from the rest, one on each line. */
	private void items(Shown s)
	{
		items.getChildren().clear();
		if (s.needs.isEmpty())
		{
			return;
		}
		items.getChildren().add(LineComponent.builder().left(Shown.ITEMS).leftColor(HEADING).build());
		for (int i = 0; i < Math.min(MOST_ITEMS, s.needs.size()); i++)
		{
			Shown.Need n = s.needs.get(i);
			items.getChildren().add(LineComponent.builder().left(n.label()).right(n.state(plugin.bankSeen()))
				.rightColor(colour(n.have)).build());
		}
		if (s.needs.size() > MOST_ITEMS)
		{
			items.getChildren().add(LineComponent.builder().left("and " + (s.needs.size() - MOST_ITEMS) + " more, see the side panel").leftColor(QUIET).build());
		}
		panelComponent.getChildren().add(items);
	}

	ButtonRow buttons()
	{
		return buttons;
	}

	/** The button at this point of the game's window, or null. */
	private String button(int x, int y)
	{
		ButtonRow row = buttons;
		Rectangle box = getBounds();
		return row == null ? null : row.at(x - box.x, y - box.y);
	}

	/** The box lies under the game's windows. Where one covers a button, such as the bank, the game offers no "Walk here", and the click is the game's. */
	private String underMouse()
	{
		Point p = client.getMouseCanvasPosition();
		String b = p == null || client.isMenuOpen() ? null : button(p.getX(), p.getY());
		return b != null && Arrays.stream(client.getMenu().getMenuEntries()).anyMatch(e -> e.getType() == MenuAction.WALK) ? b : null;
	}

	private void line(String text, Color colour)
	{
		add(panelComponent, text, colour);
	}

	private static void add(PanelComponent to, String text, Color colour)
	{
		to.getChildren().add(LineComponent.builder().left(text).leftColor(colour).build());
	}

	private void pair(String left, String right, Color colour)
	{
		panelComponent.getChildren().add(LineComponent.builder().left(left).right(right).rightColor(colour).build());
	}
}
