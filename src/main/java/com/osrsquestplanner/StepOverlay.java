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
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/** The small box with the current step, with a button that takes Quest Helper to the quest of the route and arrows to look at the steps around it. */
class StepOverlay extends OverlayPanel
{
	private static final int WIDTH = 240;
	static final int LONGEST_TEXT = 280;
	static final int LONGEST_UNTIL = 90;
	static final int MOST_ITEMS = 6;
	static final int MOST_ANSWERS = 5;
	static final int MOST_FOES = 5;
	private static final int MOST_RIDES = 4;
	private static final Color GOOD = new Color(110, 220, 120);
	private static final Color BANK = new Color(240, 220, 100);
	private static final Color BAD = new Color(255, 110, 100);
	private static final Color QUIET = new Color(180, 180, 180);
	private static final Color DANGER = new Color(220, 50, 40);
	private static final Color WARNING = new Color(255, 150, 40);
	private static final Color HEADING = new Color(230, 200, 120);
	static final String PROBABLY = "Probably done here. Press Next in the side panel.";
	/** Quest Helper goes to the quest of the route. Left of the arrows. */
	static final String SWITCH = "Switch";
	static final String BACK = "<";
	static final String FORWARD = ">";

	private final PlannerRoutePlugin plugin;
	private final PlannerRouteConfig config;
	private final Client client;
	/** Whether the teleports on the way have their runes and items. */
	@Inject
	private TeleportItems teleports;
	/** For a few words about the Switch button while the mouse is on it. */
	@Inject
	private TooltipManager tooltips;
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

	/**
	 * Only a plain left click on a button is ours, and a right click on Switch, which copies the last requests to Quest Helper for
	 * finding faults. Everything else goes on to the game.
	 */
	final MouseListener mouse = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			// With Alt held the player is moving the box.
			String b = lit;
			if (b == null || e.isAltDown() || client.getGameState() != GameState.LOGGED_IN || !b.equals(button(e.getX(), e.getY())))
			{
				return e;
			}
			if (e.getButton() == MouseEvent.BUTTON1)
			{
				e.consume();
				if (SWITCH.equals(b))
				{
					plugin.switchQuest();
				}
				else
				{
					plugin.page(FORWARD.equals(b));
				}
			}
			else if (e.getButton() == MouseEvent.BUTTON3 && SWITCH.equals(b))
			{
				e.consume();
				plugin.copyAsks();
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
		boolean can = s.toSwitch.quest != null;
		ButtonRow row = new ButtonRow(can || !SWITCH.equals(lit) ? lit : null, SWITCH, BACK, FORWARD);
		if (!can)
		{
			row.grey(SWITCH);
		}
		else if (s.toSwitch.flash)
		{
			row.pulse(SWITCH, plugin.now());
		}
		if (SWITCH.equals(lit) && tooltips != null)
		{
			tooltips.add(new Tooltip(plugin.switchTip()));
		}
		panelComponent.getChildren().add(row);
		line(s.place, QUIET);
		if (s.toSwitch.said != null)
		{
			line(s.toSwitch.said, BANK);
		}
		if (s.close != null)
		{
			line(Shown.CLOSE + s.close, BANK);
			line(Shown.CLOSE_HOW, QUIET);
		}
		if (s.lead.paused)
		{
			line(Shown.PAUSED, BANK);
			line(Shown.GO_ON, QUIET);
		}
		else if (s.lead.chosen != null && can)
		{
			// The player looks at another quest there. It stays; the button is the way back.
			line(Shown.LOOKS + s.lead.chosen + ".", BANK);
			line(Shown.RETURN, QUIET);
		}
		if (s.until != null)
		{
			// Only what Quest Helper does not know: where our route leaves this quest. These lines stay as they are for the whole part.
			if (s.lead.open != null)
			{
				line(Shown.OPEN + s.lead.open, BANK);
				line(s.openHow(), QUIET);
			}
			else if (s.lead.quest != null && s.lead.chosen == null)
			{
				// Not while it shows a quest that the player picked: the two lines above say what it shows, and how to get back.
				line(Shown.HELPER + s.lead.quest, QUIET);
			}
			line("Until: " + Shown.cut(s.until, LONGEST_UNTIL), Color.WHITE);
			if (s.lead.probablyOver)
			{
				line(PROBABLY, BANK);
			}
		}
		else
		{
			line(Shown.cut(s.words(), LONGEST_TEXT), Color.WHITE);
			String helper = s.helperLine();
			if (helper != null)
			{
				// On the way to a quest, and at a task of a diary that Quest Helper shows: what to have open there.
				line(helper, s.lead.open != null ? BANK : QUIET);
				if (s.lead.open != null)
				{
					line(s.openHow(), QUIET);
				}
			}
			else if (s.ours() && s.lead.quest != null && s.line.diary)
			{
				// A task of a diary: Quest Helper has the diary, but may show another of its tasks first. Ours is the one that counts here.
				line("Also in Quest Helper, under " + s.lead.quest + ". It may show another task first.", QUIET);
			}
			if (s.note() != null)
			{
				line(s.note(), BANK);
			}
			else if (s.inBank())
			{
				line("You have this in your bank. No need to get it.", BANK);
			}
			if (s.hint() != null)
			{
				line(s.hint(), QUIET);
			}
			if (s.hunt != null && s.hunt.warn != null)
			{
				line(s.hunt.warn, BAD);
			}
			if (s.hunt != null && s.hunt.note != null)
			{
				// The level of the monster to kill for a drop; in red when it is above the player's own.
				line(s.hunt.note, s.hunt.danger ? BAD : QUIET);
			}
		}
		// What this step, or this part of the quest, only gathers: how many are there, in whatever form.
		for (Gather.Count c : s.gathered)
		{
			line(c.words(), c.done() ? GOOD : c.inBank() ? BANK : Color.WHITE);
		}
		if (s.coins != null)
		{
			line(s.coins, s.coinsQuiet ? QUIET : BANK);
		}
		// What the coming steps need that is not with you, said while there is still a bank to go to.
		BankLines.add(panelComponent, BankLines.box(s));
		// The pack: at a bank what can go and how many places to keep free, elsewhere a word only when the room runs out.
		BankLines.add(panelComponent, ItemLines.box(s));
		danger(s);
		if (s.check != null)
		{
			pair("Check first", s.check, BANK);
		}
		if (s.about != null && !s.lead.helper && s.until == null)
		{
			line(s.about, config.aboutColour());
		}
		if (s.way != null && !s.lead.helper && s.until == null)
		{
			line(s.way, QUIET);
		}
		if (s.staff != null)
		{
			line(s.staff.text, s.staff.missing ? BAD : BANK);
		}
		items(s);
		transport();
		// For packing at a bank, whatever the transport above leads to.
		panelComponent.getChildren().addAll(TeleportLines.along(teleports == null ? null : teleports.along()));
		int answers = s.lead.helper || s.until != null ? 0 : s.answers.size();
		for (int i = 0; i < Math.min(MOST_ANSWERS, answers); i++)
		{
			line("Answer " + s.answers.get(i), new Color(130, 200, 255));
		}
		if (answers > MOST_ANSWERS)
		{
			line("and more answers, see the side panel", QUIET);
		}
		next(s.next, s.goal.holds);
		Dimension size = super.render(graphics);
		buttons = row;
		return size;
	}

	/** What comes after this: two quiet lines, or an orange part when it is dangerous, so that there is time to get ready. */
	private void next(Next n, boolean first)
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
			// While something is still to get, what comes after it is only a word in grey.
			add(to, (first ? "Then: " : "Next: ") + n.action, QUIET);
		}
		if (n.items() != null)
		{
			add(to, (n.stop ? "Bring next: " : "Needs: ") + n.items(), colour(n.have()));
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

	/** Who you fight or meet here; nothing when there is no one. Only who it is: how to fight is not for a plugin to say. */
	private void danger(Shown s)
	{
		danger.getChildren().clear();
		// While Quest Helper guides it is about this whole part of the quest, so that you can get ready for it.
		boolean part = s.until != null;
		List<Guide.Foe> foes = s.danger();
		if (foes.isEmpty() && !s.fight)
		{
			return;
		}
		danger.getChildren().add(LineComponent.builder().left(foes.isEmpty() ? (part ? "A fight in this part." : "This step is a fight.") : part ? "Monsters in this part" : "Monsters").leftColor(BAD).build());
		for (int i = 0; i < Math.min(MOST_FOES, foes.size()); i++)
		{
			Guide.Foe f = foes.get(i);
			danger.getChildren().add(LineComponent.builder().left(f.name + (f.must ? "" : " (no need to kill)")).leftColor(f.must ? Color.WHITE : QUIET)
				.right(f.level > 0 ? "level " + f.level : "").rightColor(f.must ? BANK : QUIET).build());
		}
		if (foes.size() > MOST_FOES)
		{
			danger.getChildren().add(LineComponent.builder().left("and " + (foes.size() - MOST_FOES) + " more, see the side panel").leftColor(QUIET).build());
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
			transport.getChildren().add(TeleportLines.ride(name, i > 0 || r.from == null ? "" : r.from.brief(plugin.here()), teleports == null ? null : teleports.word(r)));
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
		items.getChildren().add(LineComponent.builder().left(s.itemsHeading()).leftColor(HEADING).build());
		for (int i = 0; i < Math.min(MOST_ITEMS, s.needs.size()); i++)
		{
			Shown.Need n = s.needs.get(i);
			items.getChildren().add(LineComponent.builder().left(n.label()).right(n.state(plugin.bankSeen()))
				.rightColor(colour(n.look())).build());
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
