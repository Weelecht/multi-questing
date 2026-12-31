package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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
	static final int LONGEST_NOW = 160;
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
	static final String PROBABLY = "Probably done here. Press > to go on.";
	/** Quest Helper goes to the quest of the route. Left of the arrows. */
	static final String SWITCH = "Switch";
	/** The same button while Quest Helper is where it should be: look where the player is, see Stuck. */
	static final String STUCK = "Stuck";
	/** Beside each place that Stuck offers, and to leave the plan where it is. */
	static final String HERE = "Here";
	static final String STAY = "Stay";
	static final String UNDO = "Undo";
	static final String BACK = "<";
	static final String FORWARD = ">";
	/** The box becomes this one line, and opens again. */
	static final String FOLD = "-";
	static final String UNFOLD = "+";
	private static final int FOLDED = 170;
	/** Where to go and who to talk to: the most important words of the box. */
	private static final Color KEY = new Color(0, 255, 255);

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
	/** The rows under it, while Stuck asks something. */
	private volatile List<ButtonRow> more = Collections.emptyList();
	/** The button that the mouse is on, when nothing of the game lies over it. */
	private volatile String lit;
	/** The items, on a ground of their own. Kept, because RuneLite draws that ground in the size of the time before. */
	private final PanelComponent items = new PanelComponent();
	/** The boats and teleports to this step, on the same ground. */
	private final PanelComponent transport = new PanelComponent();
	/** The monsters, with a red line around them. */
	private final PanelComponent danger = new Edged(DANGER);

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
				else if (STUCK.equals(b))
				{
					plugin.stuck();
				}
				else if (b.startsWith(HERE))
				{
					plugin.choose(Integer.parseInt(b.substring(HERE.length() + 1)));
				}
				else if (STAY.equals(b))
				{
					plugin.choose(-1);
				}
				else if (UNDO.equals(b))
				{
					plugin.unstick();
				}
				else if (FOLD.equals(b) || UNFOLD.equals(b))
				{
					plugin.fold();
				}
				else
				{
					if (FORWARD.equals(b))
					{
						plugin.forward();
					}
					else
					{
						plugin.page(false);
					}
				}
			}
			else if (e.getButton() == MouseEvent.BUTTON3 && (SWITCH.equals(b) || STUCK.equals(b)))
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
			more = Collections.emptyList();
			lit = null;
			return null;
		}
		lit = underMouse();
		boolean folded = config.folded();
		panelComponent.setPreferredSize(new Dimension(folded ? FOLDED : WIDTH, 0));
		// Above everything that differs in length, so that the buttons stay under the mouse from one step to the next.
		boolean can = s.toSwitch.quest != null;
		String main = s.toSwitch.label();
		ButtonRow row = folded ? new ButtonRow(s.heading, GOOD, lit, main, UNFOLD) : new ButtonRow(s.heading, GOOD, lit, main, BACK, FORWARD, FOLD);
		if (s.toSwitch.stuck)
		{
			row.calm(main);
		}
		if (s.lead.paused)
		{
			row.grey(main);
		}
		else if (s.toSwitch.flash)
		{
			row.pulse(main, plugin.now());
		}
		if (main.equals(lit) && tooltips != null)
		{
			tooltips.add(new Tooltip(s.toSwitch.stuck ? plugin.stuckTip() : plugin.switchTip()));
		}
		if (tooltips != null && (FOLD.equals(lit) || UNFOLD.equals(lit)))
		{
			tooltips.add(new Tooltip(folded ? "Open the box" : "Fold the box to one line"));
		}
		panelComponent.getChildren().add(row);
		if (folded)
		{
			// The red part about monsters does not show now, so the line itself says it.
			boolean red = s.dangerNow();
			if (red)
			{
				row.title(BAD);
				if (UNFOLD.equals(lit) && tooltips != null)
				{
					tooltips.add(new Tooltip("This step is dangerous. The open box says why."));
				}
			}
			if (s.toSwitch.said != null)
			{
				line(s.toSwitch.said, BANK);
			}
			if (s.pet != null)
			{
				line(s.pet, WARNING);
			}
			List<ButtonRow> under = where(s);
			Dimension small = super.render(graphics);
			more = under;
			if (red)
			{
				edge(graphics, small);
			}
			buttons = row;
			return small;
		}
		panelComponent.getChildren().add(LineComponent.builder().left(s.place).leftColor(KEY).right(s.number).rightColor(QUIET).build());
		if (s.toSwitch.said != null)
		{
			line(s.toSwitch.said, BANK);
		}
		if (s.pet != null)
		{
			line(s.pet, WARNING);
		}
		List<ButtonRow> asks = where(s);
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
			else if (s.namesHelper())
			{
				// Not while it shows a quest that the player picked: the two lines above say what it shows, and how to get back.
				// And not when it is the quest that the top of the box names.
				line(Shown.HELPER + s.lead.quest, QUIET);
			}
			if (s.now != null)
			{
				words(s, Shown.NOW + Shown.cut(s.now, LONGEST_NOW), s.npc());
			}
			String until = "Until: " + Shown.cut(s.until, LONGEST_UNTIL);
			if (s.now == null)
			{
				words(s, until, null);
			}
			else if (!s.last())
			{
				line(until, QUIET);
			}
			if (s.lead.probablyOver)
			{
				line(PROBABLY, BANK);
			}
		}
		else
		{
			words(s, Shown.cut(s.words(), LONGEST_TEXT), s.npc());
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
		if (s.coins != null && !s.coinsQuiet)
		{
			line(s.coins, BANK);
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
		String page = teleports == null || s.lead.paused ? null : teleports.page();
		if (page != null)
		{
			line(page, BANK);
		}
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
		more = asks;
		buttons = row;
		return size;
	}

	/** The places that Stuck found, each with a button, or the way back after it moved the plan. */
	private List<ButtonRow> where(Shown s)
	{
		if (s.where.words == null)
		{
			return Collections.emptyList();
		}
		List<ButtonRow> rows = new ArrayList<>();
		rows.add(s.where.undo ? new ButtonRow(s.where.words, BANK, lit, UNDO) : new ButtonRow(s.where.words, BANK, lit, STAY));
		for (int i = 0; i < s.where.places.size(); i++)
		{
			String here = HERE + "#" + i;
			rows.add(new ButtonRow(s.where.places.get(i), Color.WHITE, lit, here));
			if (here.equals(lit) && tooltips != null)
			{
				tooltips.add(new Tooltip(s.where.places.get(i) + "</br>" + s.where.tips.get(i)));
			}
		}
		panelComponent.getChildren().addAll(rows);
		return rows;
	}

	/** A red edge of two pixels over the rim of the box. It lies inside the box, so nothing moves. */
	private static void edge(Graphics2D g, Dimension size)
	{
		g.setColor(DANGER);
		for (int i = 0; i < 2; i++)
		{
			g.drawRect(i, i, size.width - 1 - 2 * i, size.height - 1 - 2 * i);
		}
	}

	/** Where to go after this: which quest, who and where, and no more. Orange when a fight or monsters are there. */
	private void next(Next n, boolean first)
	{
		if (n != null)
		{
			// While something is still to get, what comes after it is only a word.
			line((first ? "Then: " : "Next: ") + n.line(), n.danger ? WARNING : QUIET);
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
		List<Shown.Need> needs = s.lacking(plugin.bankSeen());
		String have = s.have(plugin.bankSeen());
		if (needs.isEmpty())
		{
			if (have != null)
			{
				line(have, GOOD);
			}
			return;
		}
		items.getChildren().add(LineComponent.builder().left(s.itemsHeading()).leftColor(HEADING).build());
		for (int i = 0; i < Math.min(MOST_ITEMS, needs.size()); i++)
		{
			Shown.Need n = needs.get(i);
			items.getChildren().add(LineComponent.builder().left(n.label()).right(n.state(plugin.bankSeen()))
				.rightColor(colour(n.look())).build());
		}
		if (have != null)
		{
			items.getChildren().add(LineComponent.builder().left(have).leftColor(GOOD).build());
		}
		if (needs.size() > MOST_ITEMS)
		{
			items.getChildren().add(LineComponent.builder().left("and " + (needs.size() - MOST_ITEMS) + " more, see the side panel").leftColor(QUIET).build());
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
		String b = row == null ? null : row.at(x - box.x, y - box.y);
		for (ButtonRow r : more)
		{
			b = b == null ? r.at(x - box.x, y - box.y) : b;
		}
		return b;
	}

	/** The rows under the first one, while Stuck asks something. */
	List<ButtonRow> more()
	{
		return more;
	}

	/** The box lies under the game's windows. Where one covers a button, such as the bank, the game offers no "Walk here", and the click is the game's. */
	private String underMouse()
	{
		Point p = client.getMouseCanvasPosition();
		String b = p == null || client.isMenuOpen() ? null : button(p.getX(), p.getY());
		return b != null && Arrays.stream(client.getMenu().getMenuEntries()).anyMatch(e -> e.getType() == MenuAction.WALK) ? b : null;
	}

	/** What to do, in white, with who and where in cyan. */
	private void words(Shown s, String text, String npc)
	{
		panelComponent.getChildren().add(new WordsRow(text, Color.WHITE, Keys.of(text, npc, s.heading), KEY));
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
