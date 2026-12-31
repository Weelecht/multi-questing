package com.osrsquestplanner;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.JViewport;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.View;
import net.runelite.api.Constants;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/**
 * The side panel. On top a short part that stays in sight: the buttons and in a few words what to do now. Below it the one part that scrolls:
 * the whole route as a list of stops or of quests, with everything about the current step at its place in that list.
 * Nothing in the part on top grows with the route or its words, so the panel never asks RuneLite for a higher window.
 */
class PlannerRoutePanel extends PluginPanel
{
	/** RuneLite gives a panel that brings its own scroll bar this width: the room for the bar is part of it. */
	private static final int WIDE = PluginPanel.PANEL_WIDTH + PluginPanel.SCROLLBAR_WIDTH;
	/** For text in the part that stays in sight. */
	private static final int FIXED = WIDE - 12;
	/** For text in the list: the bar may take its room. */
	private static final int INNER = PluginPanel.PANEL_WIDTH - 12;
	/** The game alone is this high. A panel that says it needs no more than this never makes RuneLite's window higher. */
	private static final int LOWEST = Constants.GAME_FIXED_HEIGHT;
	/** Most lines of a message, and of the words about the current step in the part that stays in sight. */
	private static final int MESSAGE = 8;
	private static final int BRIEF = 2;
	/** More letters than this never fit in those lines, and measuring a whole pasted page takes time. */
	private static final int LONGEST = 2000;
	/** How much of the list stays in sight above the current step, in pixels. */
	private static final int ABOVE = 24;
	private static final Color GOOD = new Color(110, 220, 120);
	private static final Color WARN = new Color(255, 190, 90);
	private static final Color BAD = new Color(255, 110, 100);
	private static final Color HEADING = new Color(230, 200, 120);
	private static final Color QUIET = ColorScheme.LIGHT_GRAY_COLOR;
	/** What this plugin is for, where a new player reads it first. */
	static final String WITH_HELPER = "This plugin works together with Quest Helper. Quest Helper guides you through each quest. This plugin tells you which quest to open, how far to do it before you switch, what to bring and where to go next.";
	private static final String[] LICENCES = {"licence-wiki.txt", "licence-quest-helper.txt", "licence-shortest-path.txt", "licence-runelite.txt"};
	private static final String EMPTY = "No route yet. Make a route with the quest planner, copy it, and press the button above.\n\n" + WITH_HELPER;

	private enum Tab
	{
		STOPS, QUESTS, ITEMS, ABOUT
	}

	private final PlannerRoutePlugin.Actions actions;
	private final JTextArea message = text("", WARN, FIXED);
	/** The part of the current step that stays in sight: its number and quest, and in a few words what to do. */
	private final JLabel title = label("", HEADING);
	/** Where the current step is and with whom: as in the box, in its colour. */
	private final JLabel where = label("", new Color(0, 255, 255));
	private final JTextArea brief = text("", Color.WHITE, FIXED);
	/** Everything else about the current step, and its items. Both are in the list, under the line of that step. */
	private final JTextArea now = text("", Color.WHITE, INNER - 12);
	private final JPanel items = column();
	private final JTextArea bank = text("", QUIET, FIXED);
	private final JLabel progress = label("", QUIET);
	private final JPanel controls = new JPanel(new GridLayout(1, 4, 3, 0));
	private final JButton undo;
	private final JButton next;
	/** Quest Helper goes to the quest of the route. */
	private final JButton toQuest;
	/** Its colour at rest, and whether it should draw the eye now. */
	private final Color toQuestFace;
	private boolean flash;
	private final Timer pulse = new Timer(100, e -> pulse());
	/** One button for doing something else for a while: "Pause", and then "Go on". */
	static final String PAUSE = "Pause";
	static final String GO_ON = "Go on";
	/** The height of every button. */
	private static final int HIGH = 22;
	private static final String PAUSE_TIP = "Pause the route, to do something else for a while: Quest Helper is left alone and nothing of the route is marked";
	private static final String GO_ON_TIP = "Go on with the route: Quest Helper shows the quest of the route again";
	private final JButton pause;
	private final JTextField search = new JTextField();
	/** The part that stays in sight. */
	private final JPanel top = column();
	private final JPanel content = column();
	private final JPanel holder = new Page();
	private final JScrollPane scroll;
	private final JToggleButton stopsTab;

	private Tab tab = Tab.STOPS;
	private final ItemsTab itemsTab = new ItemsTab();
	private com.osrsquestplanner.View view;
	private final List<StopRow> rows = new ArrayList<>();
	/** Stops the player opened or closed by hand; the current stop is open unless closed. */
	private final Set<Integer> open = new HashSet<>();
	private int stop = -1;
	/** The line that the list showed as the current one. */
	private int line = -1;
	/** That line in the list, or null. */
	private JComponent mark;
	/** The list goes to the current step as soon as it has a size. */
	private boolean aim;

	PlannerRoutePanel(PlannerRoutePlugin.Actions actions)
	{
		super(false);
		this.actions = actions;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		// The part that stays in sight. Each thing in it is one line, or a few at most: its height does not depend on the route.
		top.setBorder(BorderFactory.createEmptyBorder(6, 6, 4, 6));
		JLabel name = label("Multi questing", Color.WHITE);
		name.setFont(FontManager.getRunescapeBoldFont());
		progress.setHorizontalAlignment(JLabel.RIGHT);
		progress.setToolTipText("Done or skipped, of everything in the route");
		JPanel first = new JPanel(new BorderLayout(6, 0));
		first.setOpaque(false);
		first.setAlignmentX(LEFT_ALIGNMENT);
		first.add(name, BorderLayout.WEST);
		first.add(progress, BorderLayout.CENTER);
		first.setMaximumSize(new Dimension(Integer.MAX_VALUE, name.getPreferredSize().height));
		top.add(first);
		top.add(gap(4));
		top.add(row(small(button("Load route", "Takes the route from your clipboard. Copy it in the quest planner first", actions::load)),
			small(button("Copy my account", "Quests, skills, diaries and items of this character, as text for the quest planner. It only goes to your clipboard", actions::copyAccount))));
		top.add(bank);
		top.add(gap(3));
		controls.setOpaque(false);
		controls.setAlignmentX(LEFT_ALIGNMENT);
		controls.add(button("Back", "Look at the step before this one", actions::back));
		controls.add(button("Skip", "Leave this step and go on; it stays marked as skipped. While Quest Helper guides: this whole part of the quest", actions::skip));
		undo = button("Undo", "Take back the last change, also one the plugin made by itself", actions::undo);
		controls.add(undo);
		next = button("Done", "Tick this and go on", actions::done);
		next.setFont(FontManager.getRunescapeBoldFont());
		next.setForeground(GOOD);
		// Beside it stands Switch, 70 wide, with a gap of 4.
		next.setPreferredSize(new Dimension(FIXED - 74, HIGH));
		pause = button(PAUSE, PAUSE_TIP, actions::pause);
		controls.add(pause);
		for (Component c : controls.getComponents())
		{
			small((JButton) c);
		}
		controls.setMaximumSize(new Dimension(Integer.MAX_VALUE, HIGH));
		toQuest = new JButton(StepOverlay.STUCK)
		{
			@Override
			public String getToolTipText(MouseEvent e)
			{
				// Made when the mouse rests on it: what we asked Quest Helper for last, and what came back.
				return StepOverlay.STUCK.equals(getText()) ? "Look where you are in your quests, when the plan is not there" : actions.lastAsk();
			}
		};
		toQuest.setFocusable(false);
		toQuest.setToolTipText("");
		toQuest.addActionListener(e -> actions.switchOrStuck());
		toQuest.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (e.getButton() == MouseEvent.BUTTON3)
				{
					actions.copyAsks();
				}
			}
		});
		toQuest.setPreferredSize(new Dimension(70, HIGH));
		toQuestFace = toQuest.getBackground();
		// The buttons before the words, so that they stay in place whatever the words are. Switch is left of Done, as it is left of the arrows in the box.
		JPanel main = new JPanel(new BorderLayout(4, 0));
		main.setOpaque(false);
		main.setAlignmentX(LEFT_ALIGNMENT);
		main.add(toQuest, BorderLayout.WEST);
		main.add(next, BorderLayout.CENTER);
		main.setMaximumSize(new Dimension(Integer.MAX_VALUE, HIGH));
		top.add(main);
		top.add(gap(3));
		top.add(controls);
		top.add(gap(3));
		title.setFont(FontManager.getRunescapeBoldFont());
		top.add(title);
		top.add(where);
		top.add(brief);
		message.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
		click(message, "Click to put this message away", e -> say(null));
		top.add(message);
		top.add(gap(6));
		now.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
		items.setOpaque(true);
		items.setBackground(ColorScheme.DARK_GRAY_COLOR);
		items.setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));

		JPanel tabs = new JPanel(new GridLayout(1, 4, 2, 0));
		tabs.setOpaque(false);
		tabs.setAlignmentX(LEFT_ALIGNMENT);
		ButtonGroup group = new ButtonGroup();
		stopsTab = tab("Stops", Tab.STOPS, group);
		tabs.add(stopsTab);
		tabs.add(tab("Quests", Tab.QUESTS, group));
		tabs.add(tab("Items", Tab.ITEMS, group));
		tabs.add(tab("About", Tab.ABOUT, group));
		tabs.setMaximumSize(new Dimension(Integer.MAX_VALUE, tabs.getPreferredSize().height));
		top.add(tabs);
		top.add(gap(4));
		search.setToolTipText("Search for a place, quest, item or a word in a step");
		search.setAlignmentX(LEFT_ALIGNMENT);
		search.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
		search.setPreferredSize(new Dimension(INNER, 26));
		search.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				filter();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				filter();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				filter();
			}
		});
		top.add(search);
		add(top, BorderLayout.NORTH);

		// The one part that scrolls, up and down only.
		content.setBorder(BorderFactory.createEmptyBorder(0, 6, 6, 6));
		holder.setBackground(ColorScheme.DARK_GRAY_COLOR);
		holder.add(content, BorderLayout.NORTH);
		scroll = new JScrollPane(holder, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.setBorder(null);
		scroll.setMinimumSize(new Dimension(0, 60));
		scroll.getVerticalScrollBar().setUnitIncrement(24);
		// A panel that was never open has no size yet: the list goes to the current step when it gets one.
		scroll.getViewport().addComponentListener(new ComponentAdapter()
		{
			@Override
			public void componentResized(ComponentEvent e)
			{
				if (aim)
				{
					toStep();
					revalidate();
				}
			}
		});
		add(scroll, BorderLayout.CENTER);
		bank(null);
		show((com.osrsquestplanner.View) null);
	}

	/**
	 * RuneLite makes its window at least as high as the open panel says it must be. So this is the part that stays in sight and a few lines
	 * of the list, and never more than the game itself needs.
	 */
	@Override
	public Dimension getMinimumSize()
	{
		Dimension d = super.getMinimumSize();
		return new Dimension(d.width, Math.min(d.height, LOWEST));
	}

	@Override
	public Dimension getPreferredSize()
	{
		Dimension d = super.getPreferredSize();
		return new Dimension(d.width, Math.min(d.height, LOWEST));
	}

	/** When the bank was last seen, or null: without it the account can be copied, but not what is in the bank. */
	void bank(LocalDateTime at)
	{
		bank.setText(at == null ? "Open your bank once to include it." : "Bank seen " + (at.toLocalDate().equals(LocalDate.now()) ? "at " : "on " + at.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) + " at ") + at.format(DateTimeFormatter.ofPattern("HH:mm")) + ".");
		revalidate();
		repaint();
	}

	/** A message for the player, or null for none. It can hold words from the clipboard: it is plain text, cut after a few lines. */
	void say(String words)
	{
		boolean some = words != null && !words.isEmpty();
		fit(message, some ? words : "", MESSAGE);
		message.setVisible(some);
		revalidate();
		repaint();
	}

	/** Puts the words in, cut where they would take more than this many lines: then they end in three dots. */
	private static void fit(JTextArea area, String words, int lines)
	{
		String all = words.length() > LONGEST ? words.substring(0, LONGEST) : words;
		int most = lines * area.getFontMetrics(area.getFont()).getHeight() + area.getInsets().top + area.getInsets().bottom;
		area.setText(all);
		if (all.length() == words.length() && area.getPreferredSize().height <= most)
		{
			return;
		}
		int low = 0;
		int high = all.length();
		while (low < high)
		{
			int middle = (low + high + 1) / 2;
			area.setText(all.substring(0, middle) + "...");
			if (area.getPreferredSize().height <= most)
			{
				low = middle;
			}
			else
			{
				high = middle - 1;
			}
		}
		int space = all.lastIndexOf(' ', low);
		area.setText(all.substring(0, space > low - 20 ? space : low).trim() + "...");
	}

	void show(com.osrsquestplanner.View v)
	{
		boolean other = v == null || view == null || v.route != view.route;
		view = v;
		Shown s = v == null ? null : v.shown;
		controls.setVisible(v != null);
		next.setVisible(v != null);
		Shown.Switch to = s == null ? Shown.Switch.NONE : s.toSwitch;
		toQuest.setVisible(v != null);
		toQuest.setText(to.label());
		toQuest.setEnabled(s == null || !s.lead.paused);
		flash = to.flash;
		pulse();
		progress.setVisible(v != null);
		title.setVisible(s != null);
		brief.setVisible(v != null);
		items(v);
		boolean paused = s != null && s.lead.paused;
		pause.setVisible(s != null);
		pause.setText(paused ? GO_ON : PAUSE);
		pause.setToolTipText(paused ? GO_ON_TIP : PAUSE_TIP);
		if (v == null)
		{
			// The words for no route are in the list.
			say(null);
			now.setText("");
			where.setText("");
		}
		else
		{
			undo.setEnabled(v.canUndo);
			next.setText(s != null && s.until != null ? "Next" : "Done");
			progress.setText(v.closed() + " of " + v.route.lines.size() + " done");
			title.setText(s == null ? "" : s.number + ": " + s.title);
			where.setText(s == null ? "" : s.place);
			fit(brief, (s == null ? current(v) : s.until != null ? (s.lead.paused ? "Paused. This part ends with: " : s.now != null ? Shown.NOW + s.now + " Go on until: " : "Go on until: ") + s.until : (s.lead.paused ? "Paused. " : "") + s.text).replaceAll("\\s+", " ").trim(), BRIEF);
			now.setText(s == null ? "" : more(v));
		}
		now.setVisible(!now.getText().isEmpty());
		where.setVisible(!where.getText().isEmpty());
		if (other)
		{
			open.clear();
			stop = -1;
			build();
		}
		else if (tab == Tab.STOPS)
		{
			update();
		}
		else if (tab == Tab.QUESTS || (tab == Tab.ITEMS && itemsTab.changed(s == null ? null : s.stock)))
		{
			build();
		}
		revalidate();
		repaint();
	}

	/** How the Items part gets the pictures of the items: RuneLite's own. */
	void icons(ItemsTab.Icons icons)
	{
		itemsTab.icons = icons;
	}

	/** The items of the current step on a ground of their own: what on the left, whether you have it on the right. */
	private void items(com.osrsquestplanner.View v)
	{
		items.removeAll();
		Shown s = v == null ? null : v.shown;
		items.setVisible(s != null && !s.needs.isEmpty());
		if (!items.isVisible())
		{
			return;
		}
		JLabel heading = label(s.itemsHeading(), HEADING);
		heading.setFont(FontManager.getRunescapeBoldFont());
		items.add(heading);
		for (Shown.Need n : s.needs)
		{
			Bag.Have look = n.look();
			Color colour = look == Bag.Have.CARRIED ? GOOD : look == Bag.Have.BANK || look == Bag.Have.NOTED ? WARN : look == Bag.Have.MISSING ? BAD : QUIET;
			JLabel state = label(n.brief(v.bankSeen), colour);
			state.setVerticalAlignment(JLabel.TOP);
			JPanel row = new JPanel(new BorderLayout(6, 0));
			row.setOpaque(false);
			row.setAlignmentX(LEFT_ALIGNMENT);
			row.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
			row.add(text(n.label(), Color.WHITE, Math.max(60, INNER - 30 - state.getPreferredSize().width)), BorderLayout.CENTER);
			row.add(state, BorderLayout.EAST);
			row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
			items.add(row);
			if (n.more(v.bankSeen) != null)
			{
				// For things worn together: what is still lacking, "put on the platelegs".
				items.add(text(n.more(v.bankSeen), colour, INNER - 30));
			}
			if (n.note != null)
			{
				// For the list of a bank visit: what each thing is for.
				items.add(text(n.note, QUIET, INNER - 30));
			}
		}
		items.setMaximumSize(new Dimension(Integer.MAX_VALUE, items.getPreferredSize().height));
	}

	/** Everything about the current step except its items, in full. */
	private static String current(com.osrsquestplanner.View v)
	{
		Shown s = v.shown;
		if (s == null)
		{
			int left = v.route.lines.size() - v.closed();
			return "You are at the end of the route." + (left > 0 ? " " + left + " earlier steps are not ticked." : "");
		}
		StringBuilder b = new StringBuilder(s.stop).append("\n\n").append(s.title).append("\n");
		if (s.until != null)
		{
			b.append(s.now == null ? "" : Shown.NOW + s.now + "\n\n");
			b.append(s.lead.paused ? Shown.PAUSED + " This part goes on until you have done this:\n"
				: s.lead.chosen != null ? Shown.LOOKS + s.lead.chosen + ". " + Shown.RETURN + " This part of the route goes on until you have done this:\n"
				: s.lead.open != null ? Shown.OPEN + s.lead.open + ". Follow it until you have done this:\n"
				: Shown.HELPER + (s.lead.quest != null ? s.lead.quest : s.title) + ". Follow it until you have done this:\n")
				.append(s.until).append("\n").append(s.lead.probablyOver ? "You are probably done here. Press Next." : "Then press Next, unless the route moves on by itself.");
		}
		else
		{
			b.append(s.words()).append(s.helperLine() == null ? "" : "\n" + s.helperLine() + ".").append(s.goal.note == null ? "" : "\n\n" + s.goal.note)
				.append(s.hint() == null ? "" : "\n\n" + s.hint()).append(s.hunt == null || s.hunt.warn == null ? "" : "\n\n" + s.hunt.warn).append(s.hunt == null || s.hunt.note == null ? "" : "\n\n" + s.hunt.note);
		}
		for (Needs.Say say : s.ahead.says(s.atBank, true))
		{
			b.append("\n\n").append(say.text);
		}
		if (s.lead.fallback != null)
		{
			b.append("\n\n").append(s.lead.fallback);
		}
		if (s.line.step != null)
		{
			if (s.until == null)
			{
				s.line.step.notes.forEach(n -> b.append("\n- ").append(n));
			}
			if (s.line.step.optional && s.until == null)
			{
				b.append("\nThis step is optional.");
			}
			if (s.until == null && s.line.step.need != null && s.line.quest != null && s.line.step.need < s.line.quest.needs.size())
			{
				b.append("\n\nFor this part of the quest: ").append(s.line.quest.needs.get(s.line.step.need));
			}
		}
		if (s.line.fight() && s.until == null)
		{
			b.append("\n\nThis step is a fight. The plugin marks nothing during it.");
		}
		if (!s.allFoes.isEmpty())
		{
			b.append(s.until == null ? "\n\nMonsters:" : "\n\nMonsters in this part:");
			s.allFoes.forEach(f -> b.append("\n- ").append(foe(f)));
		}
		if (s.line.quest != null && !s.line.quest.foes.isEmpty())
		{
			b.append("\n\nAlso somewhere in this quest:");
			s.line.quest.foes.forEach(f -> b.append("\n- ").append(foe(f)));
		}
		if (s.danger >= 0)
		{
			b.append("\n\nDanger of this quest: ").append(s.danger).append(" of 5, our own rating.");
		}
		if (s.check != null)
		{
			b.append("\nCheck first: ").append(s.check);
		}
		if (s.staff != null)
		{
			b.append("\n\n").append(s.staff.text);
		}
		if (s.about != null && s.until == null)
		{
			b.append("\n\n").append(s.about);
		}
		if (!s.answers.isEmpty() && s.until == null)
		{
			b.append("\n\nAnswers:");
			s.answers.forEach(a -> b.append("\n").append(a));
		}
		return b.toString();
	}

	private static String foe(Guide.Foe f)
	{
		return f.name + (f.level > 0 ? ", level " + f.level : "") + (f.must ? "" : " (no need to kill)");
	}

	/** The same without what the list says on the lines above it: the stop, the quest and the step's own words. */
	private static String more(com.osrsquestplanner.View v)
	{
		Shown s = v.shown;
		String all = current(v);
		String said = s.stop + "\n\n" + s.title + "\n" + (s.until == null ? s.text : "");
		return (all.startsWith(said) ? all.substring(said.length()) : all).trim();
	}

	private void choose(Tab t)
	{
		tab = t;
		search.setVisible(t != Tab.ABOUT);
		build();
		if (t != Tab.STOPS)
		{
			toTop();
		}
		revalidate();
		repaint();
	}

	private void build()
	{
		content.removeAll();
		rows.clear();
		mark = null;
		aim = false;
		loose(now);
		loose(items);
		if (tab == Tab.ABOUT)
		{
			about();
			return;
		}
		if (view == null)
		{
			content.add(gap(4));
			content.add(text(EMPTY, WARN, INNER));
			return;
		}
		if (tab == Tab.QUESTS)
		{
			quests();
			return;
		}
		if (tab == Tab.ITEMS)
		{
			itemsTab.fill(content, view.shown == null ? null : view.shown.stock, words(), () ->
			{
				build();
				revalidate();
				repaint();
			});
			return;
		}
		String words = words();
		for (int i = 0; i < view.route.stops(); i++)
		{
			StopRow r = new StopRow(i);
			r.setVisible(words.isEmpty() || r.words().contains(words));
			rows.add(r);
			content.add(r);
		}
		stop = -1;
		line = -1;
		// A new route or the list opened again: to where you are.
		aim = true;
		update();
	}

	private static void loose(Component c)
	{
		if (c.getParent() != null)
		{
			c.getParent().remove(c);
		}
	}

	/**
	 * Only the stops that changed are made again. The list moves with you when the route goes to another step and you were looking at the
	 * current one. In every other case what is in sight stays in sight, also when a stop above it opens, closes or gets longer.
	 */
	private void update()
	{
		int at = view.stop();
		boolean follow = aim || (view.at != line && inSight());
		int[] kept = follow ? null : anchor();
		if (at != stop)
		{
			open.remove(stop);
			open.add(at);
			stop = at;
		}
		line = view.at;
		rows.forEach(StopRow::update);
		if (follow)
		{
			toStep();
		}
		else if (kept != null)
		{
			back(kept);
		}
	}

	/** How far down a part of the list is inside another part, or -1 when it is not in it or hidden. */
	private static int below(Component part, Component in)
	{
		int y = 0;
		for (Component c = part; c != in; c = c.getParent())
		{
			if (c == null || !c.isVisible())
			{
				return -1;
			}
			y += c.getY();
		}
		return y;
	}

	private boolean inSight()
	{
		int y = mark == null ? -1 : below(mark, holder);
		Rectangle seen = scroll.getViewport().getViewRect();
		return y >= 0 && y < seen.y + seen.height && y + mark.getHeight() > seen.y;
	}

	/** Puts the current step in sight: its stop from the top when the step then still is in the upper half, else the step with a line above it. */
	private void toStep()
	{
		int at = view == null || tab != Tab.STOPS ? -1 : view.stop();
		arrange();
		JViewport port = scroll.getViewport();
		int room = port.getExtentSize().height;
		// Without a size this comes again when there is one. At the end of the route the list stays where it is.
		aim = at >= 0 && at < rows.size() && room <= 0;
		if (at < 0 || at >= rows.size() || room <= 0)
		{
			return;
		}
		int row = below(rows.get(at), holder);
		int step = mark == null ? -1 : below(mark, holder);
		// A stop that the search hides: from the first one that is there.
		int y = row < 0 ? 0 : step < 0 || step + mark.getHeight() - row <= room / 2 ? row : step - ABOVE;
		port.setViewPosition(new Point(0, Math.max(0, Math.min(y, holder.getHeight() - room))));
	}

	private void toTop()
	{
		aim = false;
		scroll.getViewport().setViewPosition(new Point(0, 0));
	}

	/** The stop at the top of what is in sight, and how far into it the list is scrolled. Null without stops in sight. */
	private int[] anchor()
	{
		int y = scroll.getViewport().getViewPosition().y;
		for (StopRow r : rows)
		{
			int from = below(r, holder);
			if (from >= 0 && from + r.getHeight() > y)
			{
				return new int[]{r.index, y - from};
			}
		}
		return null;
	}

	private void back(int[] kept)
	{
		arrange();
		JViewport port = scroll.getViewport();
		int from = below(rows.get(kept[0]), holder);
		if (from >= 0)
		{
			port.setViewPosition(new Point(0, Math.max(0, Math.min(from + kept[1], holder.getHeight() - port.getExtentSize().height))));
		}
	}

	/**
	 * Gives the list its place right now. Swing does that by itself, but only after this call has ended, and the list has to be where it
	 * belongs before it is drawn. Every part first forgets the sizes it worked out before, then each gets its place, from the outside in.
	 * Of a closed stop only the place of the whole row counts. This also works for a panel that is in no window yet.
	 */
	private void arrange()
	{
		List<Container> inside = new ArrayList<>();
		inside.add(top);
		open.stream().filter(i -> i >= 0 && i < rows.size()).forEach(i -> inside.add(rows.get(i)));
		inside.forEach(PlannerRoutePanel::forget);
		JViewport port = scroll.getViewport();
		for (Container c : new Container[]{content, holder, port, scroll, this})
		{
			c.invalidate();
		}
		for (Container c : new Container[]{this, scroll, port, holder, content})
		{
			c.doLayout();
		}
		inside.stream().skip(1).forEach(PlannerRoutePanel::lay);
	}

	private static void forget(Container c)
	{
		for (Component child : c.getComponents())
		{
			if (child instanceof Container)
			{
				forget((Container) child);
			}
		}
		c.invalidate();
	}

	private static void lay(Container c)
	{
		c.doLayout();
		for (Component child : c.getComponents())
		{
			if (child instanceof Container)
			{
				lay((Container) child);
			}
		}
	}

	private String words()
	{
		return search.getText().trim().toLowerCase(Locale.ENGLISH);
	}

	private void filter()
	{
		String words = words();
		if ((tab == Tab.QUESTS || tab == Tab.ITEMS) && view != null)
		{
			build();
			toTop();
		}
		else
		{
			rows.forEach(r -> r.setVisible(words.isEmpty() || r.words().contains(words)));
			// What was found from its first stop; with nothing to search for, back to where you are.
			if (words.isEmpty())
			{
				aim = true;
				toStep();
			}
			else
			{
				toTop();
			}
		}
		revalidate();
		repaint();
	}

	private void quests()
	{
		String words = words();
		for (String q : view.route.quests)
		{
			if (!q.toLowerCase(Locale.ENGLISH).contains(words))
			{
				continue;
			}
			String state = view.quest(q);
			JPanel row = column();
			row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			row.setOpaque(true);
			row.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
			row.add(text(q, Color.WHITE, INNER - 12));
			row.add(label(state, state.endsWith("finished") ? GOOD : QUIET));
			click(row, "Show the stops of this quest", e ->
			{
				tab = Tab.STOPS;
				stopsTab.setSelected(true);
				search.setText(q);
				choose(Tab.STOPS);
			});
			content.add(row);
			content.add(gap(3));
		}
	}

	private void about()
	{
		content.add(gap(4));
		content.add(text(WITH_HELPER + " Without Quest Helper it shows its own steps.\n\nThis plugin only shows information. It never clicks, types or changes a menu, and it marks nothing during a fight.\n\nSwitch takes Quest Helper to the quest of the route. A right click on Switch copies the last requests to Quest Helper and its answers, for finding a fault. No name and nothing of your account is in them.\n\nChoose what it shows in RuneLite's settings, under Multi questing.", Color.WHITE, INNER));
		content.add(gap(8));
		content.add(text("Quest steps: Old School RuneScape Wiki, CC BY-NC-SA 3.0, shortened and adapted.\nExact places, ids and progress numbers: partly from Quest Helper, (c) 2020 Zoinkwiz, BSD 2-Clause.", QUIET, INNER));
		content.add(gap(8));
		if (view != null)
		{
			content.add(wide(button("Remove this route", "Also removes your ticks for this account", actions::remove)));
			content.add(gap(8));
		}
		for (String file : LICENCES)
		{
			content.add(text(resource(file), QUIET, INNER));
			content.add(gap(10));
		}
	}

	static String resource(String file)
	{
		try (InputStream in = PlannerRoutePanel.class.getResourceAsStream(file))
		{
			return in == null ? file + " is missing from the plugin." : new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
		}
		catch (IOException e)
		{
			return file + " cannot be read.";
		}
	}

	/** One stop: a line with its place, and when it is open everything to do there, quest by quest. */
	private class StopRow extends JPanel
	{
		private final int index;
		private final JLabel head = label("", Color.WHITE);
		private final JPanel body = column();
		private String words;
		/** What the open stop shows; nothing is made again while this stays the same. Empty for a closed one. */
		private String made = "";

		private StopRow(int index)
		{
			this.index = index;
			setLayout(new BorderLayout());
			setAlignmentX(LEFT_ALIGNMENT);
			setBackground(ColorScheme.DARKER_GRAY_COLOR);
			setBorder(BorderFactory.createMatteBorder(0, 0, 3, 0, ColorScheme.DARK_GRAY_COLOR));
			head.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
			click(head, "Open or close this stop", e ->
			{
				if (!open.remove(index))
				{
					open.add(index);
				}
				update();
				PlannerRoutePanel.this.revalidate();
				PlannerRoutePanel.this.repaint();
			});
			body.setBorder(BorderFactory.createEmptyBorder(0, 6, 6, 6));
			add(head, BorderLayout.NORTH);
		}

		private String words()
		{
			if (words == null)
			{
				RouteFile.Stop s = view.route.file.stops.get(index);
				StringBuilder b = new StringBuilder(s.n + " " + s.place + " " + s.area);
				for (int i = view.route.firstLine(index); i < view.route.endLine(index); i++)
				{
					b.append(' ').append(view.route.lines.get(i).title).append(' ').append(view.route.lines.get(i).text);
				}
				words = b.toString().toLowerCase(Locale.ENGLISH);
			}
			return words;
		}

		private void update()
		{
			RouteFile.Stop s = view.route.file.stops.get(index);
			int all = view.route.endLine(index) - view.route.firstLine(index);
			int closed = view.closed(index);
			head.setText(s.n + ". " + s.place + "  (" + closed + "/" + all + ")");
			head.setForeground(index == view.stop() ? GOOD : closed == all ? ColorScheme.MEDIUM_GRAY_COLOR : Color.WHITE);
			String state = open.contains(index) ? state() : "";
			if (state.equals(made))
			{
				return;
			}
			made = state;
			body.removeAll();
			remove(body);
			if (open.contains(index))
			{
				fill(s);
				add(body, BorderLayout.CENTER);
			}
		}

		/** The ticks of this stop and where the route is in it. */
		private String state()
		{
			StringBuilder b = new StringBuilder("open");
			for (int i = view.route.firstLine(index); i < view.route.endLine(index); i++)
			{
				b.append(i == view.at ? '>' : ' ').append(view.tick(i).ordinal()).append(view.diary(i));
				// The line about being in step with the game stands under the current step.
				b.append(i == view.at && view.sync != null ? view.sync : "");
			}
			return b.toString();
		}

		private void fill(RouteFile.Stop s)
		{
			if (!s.area.isEmpty() && !s.area.equals(s.place))
			{
				body.add(label(s.area, QUIET));
			}
			String title = null;
			for (int i = view.route.firstLine(index); i < view.route.endLine(index); i++)
			{
				Line l = view.route.lines.get(i);
				String heading = l.kind == Line.Kind.TRAIN ? s.visits.get(l.visit).quest : l.title;
				if (!heading.equals(title))
				{
					title = heading;
					body.add(gap(4));
					JTextArea t = text(title, HEADING, INNER - 12);
					t.setFont(FontManager.getRunescapeBoldFont());
					body.add(t);
				}
				body.add(row(l, i));
				if (i == view.at)
				{
					body.add(now);
					body.add(items);
					if (view.sync != null)
					{
						// Whether the plan is in step with the game, or what was corrected last. Undo takes a correction back.
						body.add(text(view.sync, QUIET, INNER - 12));
					}
				}
			}
		}

		private JComponent row(Line l, int i)
		{
			Tracker.Tick tick = view.tick(i);
			boolean here = i == view.at;
			String sign = tick == Tracker.Tick.DONE ? "[x] " : tick == Tracker.Tick.SKIPPED ? "[-] " : here ? "[>] " : "[ ] ";
			JTextArea t = text(sign + view.words(i) + view.diary(i), here ? GOOD : tick == Tracker.Tick.OPEN ? Color.WHITE : ColorScheme.MEDIUM_GRAY_COLOR, INNER - 12);
			t.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
			if (here)
			{
				mark = t;
			}
			click(t, "Go here, or change the tick", e ->
			{
				JPopupMenu menu = new JPopupMenu();
				menu.add(item("Go to this step", () -> actions.jump(i)));
				menu.add(item(tick == Tracker.Tick.OPEN ? "Mark as done" : "Mark as not done", () -> actions.toggle(i)));
				if (l.kind == Line.Kind.STEP && l.step != null)
				{
					menu.add(item("I am here: the earlier steps of this quest are done", () -> actions.here(i)));
				}
				menu.show(t, e.getX(), e.getY());
			});
			return t;
		}
	}

	private interface Click
	{
		void at(MouseEvent e);
	}

	private static void click(JComponent c, String tip, Click action)
	{
		c.setToolTipText(tip);
		c.setCursor(new Cursor(Cursor.HAND_CURSOR));
		MouseAdapter m = new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				action.at(e);
			}
		};
		c.addMouseListener(m);
		for (Component child : c.getComponents())
		{
			child.addMouseListener(m);
		}
	}

	private static JMenuItem item(String name, Runnable action)
	{
		JMenuItem i = new JMenuItem(name);
		i.addActionListener(e -> action.run());
		return i;
	}

	private JToggleButton tab(String name, Tab t, ButtonGroup group)
	{
		JToggleButton b = new JToggleButton(name, t == tab);
		b.setFocusable(false);
		b.setFont(FontManager.getRunescapeSmallFont());
		b.setMargin(new Insets(2, 2, 2, 2));
		b.addActionListener(e -> choose(t));
		group.add(b);
		return b;
	}

	/**
	 * While it is time to press Switch, the button goes slowly from its own colour to a bright one and back. Only while it is in sight:
	 * a panel that is put away has nothing to draw.
	 */
	private void pulse()
	{
		if (!flash)
		{
			pulse.stop();
			toQuest.setBackground(toQuestFace);
			return;
		}
		toQuest.setBackground(ButtonRow.pulse(toQuestFace, actions.now()));
		if (!toQuest.isShowing())
		{
			pulse.stop();
		}
		else if (!pulse.isRunning())
		{
			pulse.start();
		}
	}

	/** Whether the Switch button draws the eye now. */
	boolean flashes()
	{
		return flash;
	}

	@Override
	public void onActivate()
	{
		pulse();
	}

	@Override
	public void onDeactivate()
	{
		pulse.stop();
	}

	private static JButton button(String name, String tip, Runnable action)
	{
		JButton b = new JButton(name);
		b.setFocusable(false);
		b.setToolTipText(tip);
		b.addActionListener(e -> action.run());
		return b;
	}

	/** A low button with little room around its word. */
	private static JButton small(JButton b)
	{
		b.setMargin(new Insets(1, 2, 1, 2));
		b.setFont(FontManager.getRunescapeSmallFont());
		b.setPreferredSize(new Dimension(b.getPreferredSize().width, HIGH));
		return b;
	}

	private static JComponent row(JButton... all)
	{
		JPanel p = new JPanel(new GridLayout(1, all.length, 3, 0));
		p.setOpaque(false);
		p.setAlignmentX(LEFT_ALIGNMENT);
		for (JButton b : all)
		{
			p.add(b);
		}
		p.setMaximumSize(new Dimension(Integer.MAX_VALUE, HIGH));
		return p;
	}

	private static JComponent wide(JButton b)
	{
		b.setAlignmentX(LEFT_ALIGNMENT);
		b.setMaximumSize(new Dimension(Integer.MAX_VALUE, b.getPreferredSize().height));
		return b;
	}

	private static JPanel column()
	{
		JPanel p = new JPanel();
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		p.setOpaque(false);
		p.setAlignmentX(LEFT_ALIGNMENT);
		return p;
	}

	private static Component gap(int height)
	{
		return Box.createRigidArea(new Dimension(0, height));
	}

	/** One line: what does not fit ends in three dots. Never reads the words as HTML: they can come from the clipboard. */
	private static JLabel label(String words, Color colour)
	{
		JLabel l = new JLabel()
		{
			@Override
			public Dimension getPreferredSize()
			{
				Dimension d = super.getPreferredSize();
				return new Dimension(Math.min(d.width, FIXED), d.height);
			}

			@Override
			public Dimension getMinimumSize()
			{
				return getPreferredSize();
			}

			@Override
			public Dimension getMaximumSize()
			{
				return getPreferredSize();
			}
		};
		l.putClientProperty("html.disable", Boolean.TRUE);
		l.setText(words);
		l.setForeground(colour);
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setAlignmentX(LEFT_ALIGNMENT);
		return l;
	}

	/** Plain text that wraps, as tall as its words need. */
	private static JTextArea text(String words, Color colour, int width)
	{
		JTextArea t = new JTextArea(words)
		{
			@Override
			public Dimension getPreferredSize()
			{
				View v = getUI().getRootView(this);
				v.setSize(width, Integer.MAX_VALUE);
				return new Dimension(width, (int) Math.ceil(v.getPreferredSpan(View.Y_AXIS)) + getInsets().top + getInsets().bottom);
			}

			@Override
			public Dimension getMinimumSize()
			{
				return getPreferredSize();
			}

			@Override
			public Dimension getMaximumSize()
			{
				return getPreferredSize();
			}

			/** A text area asks to be scrolled to its caret each time its words are set, a moment later. These never do: only the panel moves the list. */
			@Override
			public void scrollRectToVisible(Rectangle caret)
			{
			}
		};
		t.setLineWrap(true);
		t.setWrapStyleWord(true);
		t.setEditable(false);
		t.setFocusable(false);
		t.setOpaque(false);
		t.setBorder(null);
		t.setForeground(colour);
		t.setFont(FontManager.getRunescapeSmallFont().deriveFont(Font.PLAIN));
		t.setAlignmentX(LEFT_ALIGNMENT);
		return t;
	}

	/** What scrolls. It is as wide as the room it gets, so nothing asks for a bar to the side: a long line wraps or is cut. */
	private static class Page extends JPanel implements Scrollable
	{
		private Page()
		{
			super(new BorderLayout());
		}

		@Override
		public Dimension getPreferredScrollableViewportSize()
		{
			return new Dimension(INNER, 160);
		}

		@Override
		public int getScrollableUnitIncrement(Rectangle seen, int orientation, int direction)
		{
			return 24;
		}

		@Override
		public int getScrollableBlockIncrement(Rectangle seen, int orientation, int direction)
		{
			return Math.max(24, seen.height - 24);
		}

		@Override
		public boolean getScrollableTracksViewportWidth()
		{
			return true;
		}

		/** A short list fills the room, so that the ground under it has one colour. */
		@Override
		public boolean getScrollableTracksViewportHeight()
		{
			return getParent() instanceof JViewport && getParent().getHeight() > getPreferredSize().height;
		}
	}
}
