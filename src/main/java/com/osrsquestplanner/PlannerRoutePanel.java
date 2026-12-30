package com.osrsquestplanner;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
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
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.View;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/** The side panel: the buttons, the current step, and the whole route as a list of stops or of quests. */
class PlannerRoutePanel extends PluginPanel
{
	private static final int INNER = PluginPanel.PANEL_WIDTH - 12;
	private static final Color GOOD = new Color(110, 220, 120);
	private static final Color WARN = new Color(255, 190, 90);
	private static final Color BAD = new Color(255, 110, 100);
	private static final Color HEADING = new Color(230, 200, 120);
	private static final Color QUIET = ColorScheme.LIGHT_GRAY_COLOR;
	private static final String[] LICENCES = {"licence-wiki.txt", "licence-quest-helper.txt", "licence-runelite.txt"};
	private static final String EMPTY = "No route yet. Make a route with the quest planner, copy it, and press the button above.";

	private enum Tab
	{
		STOPS, QUESTS, ABOUT
	}

	private final PlannerRoutePlugin.Actions actions;
	private final JTextArea message = text(EMPTY, WARN, INNER);
	private final JTextArea now = text("", Color.WHITE, INNER);
	private final JPanel items = column();
	private final JTextArea bank = text("", QUIET, INNER);
	private final JLabel progress = label("", QUIET);
	private final JPanel controls = new JPanel(new GridLayout(1, 3, 4, 4));
	private final JButton undo;
	private final JButton next;
	private final JComponent goOn;
	private final JTextField search = new JTextField();
	private final JPanel content = column();
	private final JScrollPane scroll;
	private final JToggleButton stopsTab;

	private Tab tab = Tab.STOPS;
	private com.osrsquestplanner.View view;
	private final List<StopRow> rows = new ArrayList<>();
	/** Stops the player opened or closed by hand; the current stop is open unless closed. */
	private final Set<Integer> open = new HashSet<>();
	private int stop = -1;

	PlannerRoutePanel(PlannerRoutePlugin.Actions actions)
	{
		super(false);
		this.actions = actions;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		JPanel top = column();
		top.setBorder(BorderFactory.createEmptyBorder(8, 6, 6, 6));
		JLabel name = label("Multi questing", Color.WHITE);
		name.setFont(FontManager.getRunescapeBoldFont());
		top.add(name);
		top.add(gap(6));
		top.add(wide(button("Load route from clipboard", "Copy a route from the quest planner first", actions::load)));
		top.add(gap(4));
		top.add(wide(button("Copy my account", "Quests, skills, diaries and items of this character, as text for the quest planner. It only goes to your clipboard", actions::copyAccount)));
		top.add(bank);
		top.add(gap(4));
		top.add(message);
		top.add(gap(4));
		top.add(progress);
		top.add(gap(4));
		controls.setOpaque(false);
		controls.setAlignmentX(LEFT_ALIGNMENT);
		controls.add(button("Back", "Look at the step before this one", actions::back));
		controls.add(button("Skip", "Leave this step and go on; it stays marked as skipped. While Quest Helper leads: this whole part of the quest", actions::skip));
		undo = button("Undo", "Take back the last change, also one the plugin made by itself", actions::undo);
		controls.add(undo);
		next = button("Done", "Tick this and go on", actions::done);
		next.setFont(FontManager.getRunescapeBoldFont());
		next.setForeground(GOOD);
		next.setPreferredSize(new Dimension(INNER, 34));
		controls.setMaximumSize(new Dimension(Integer.MAX_VALUE, controls.getPreferredSize().height));
		goOn = wide(button("Go on with the route", "Quest Helper shows the quest of the route again", actions::goOn));
		top.add(goOn);
		top.add(wide(next));
		top.add(gap(4));
		top.add(controls);
		top.add(gap(6));
		top.add(now);
		top.add(gap(6));
		items.setOpaque(true);
		items.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		items.setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));
		top.add(items);
		top.add(gap(8));

		JPanel tabs = new JPanel(new GridLayout(1, 3, 4, 0));
		tabs.setOpaque(false);
		tabs.setAlignmentX(LEFT_ALIGNMENT);
		ButtonGroup group = new ButtonGroup();
		stopsTab = tab("Stops", Tab.STOPS, group);
		tabs.add(stopsTab);
		tabs.add(tab("Quests", Tab.QUESTS, group));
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

		content.setBorder(BorderFactory.createEmptyBorder(0, 6, 6, 6));
		JPanel holder = new JPanel(new BorderLayout());
		holder.setBackground(ColorScheme.DARK_GRAY_COLOR);
		holder.add(content, BorderLayout.NORTH);
		scroll = new JScrollPane(holder, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.setBorder(null);
		scroll.getVerticalScrollBar().setUnitIncrement(24);
		add(scroll, BorderLayout.CENTER);
		bank(null);
		show((com.osrsquestplanner.View) null);
	}

	/** When the bank was last seen, or null: without it the account can be copied, but not what is in the bank. */
	void bank(LocalDateTime at)
	{
		bank.setText(at == null ? "Open your bank once to include it." : "Bank seen " + (at.toLocalDate().equals(LocalDate.now()) ? "at " : "on " + at.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) + " at ") + at.format(DateTimeFormatter.ofPattern("HH:mm")) + ".");
		revalidate();
		repaint();
	}

	/** A message for the player, or null for none. */
	void say(String words)
	{
		message.setText(words == null ? "" : words);
		message.setVisible(words != null && !words.isEmpty());
		revalidate();
		repaint();
	}

	void show(com.osrsquestplanner.View v)
	{
		boolean other = v == null || view == null || v.route != view.route;
		view = v;
		controls.setVisible(v != null);
		next.setVisible(v != null);
		now.setVisible(v != null);
		progress.setVisible(v != null);
		items(v);
		goOn.setVisible(v != null && v.shown != null && v.shown.lead.paused);
		if (v == null)
		{
			say(EMPTY);
		}
		else
		{
			undo.setEnabled(v.canUndo);
			next.setText(v.shown != null && v.shown.until != null ? "Next" : "Done");
			progress.setText(v.closed() + " of " + v.route.lines.size() + " done or skipped");
			now.setText(current(v));
			if (other && EMPTY.equals(message.getText()))
			{
				say(null);
			}
		}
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
		else if (tab == Tab.QUESTS)
		{
			build();
		}
		revalidate();
		repaint();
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
		JLabel heading = label(Shown.ITEMS, HEADING);
		heading.setFont(FontManager.getRunescapeBoldFont());
		items.add(heading);
		for (Shown.Need n : s.needs)
		{
			JLabel state = label(n.state(v.bankSeen), n.have == Bag.Have.CARRIED ? GOOD : n.have == Bag.Have.BANK || n.have == Bag.Have.NOTED ? WARN : n.have == Bag.Have.MISSING ? BAD : QUIET);
			state.setVerticalAlignment(JLabel.TOP);
			JPanel row = new JPanel(new BorderLayout(6, 0));
			row.setOpaque(false);
			row.setAlignmentX(LEFT_ALIGNMENT);
			row.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
			row.add(text(n.label(), Color.WHITE, INNER - 18 - state.getPreferredSize().width), BorderLayout.CENTER);
			row.add(state, BorderLayout.EAST);
			row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
			items.add(row);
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
			b.append("Quest Helper shows what to do. Go on with this quest until you have done this:\n").append(s.until).append("\n").append(s.lead.probablyOver ? "You are probably done here. Press Next." : "Then press Next, unless the route moves on by itself.");
		}
		else
		{
			b.append(s.text);
		}
		if (s.lead.silent)
		{
			b.append("\n\nQuest Helper is on, but does not show this quest. Perhaps this version does not listen to other plugins yet. The marks you see are our own.");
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
			if (s.line.step.need != null && s.line.quest != null && s.line.step.need < s.line.quest.needs.size())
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

	private void choose(Tab t)
	{
		tab = t;
		search.setVisible(t != Tab.ABOUT);
		build();
		revalidate();
		repaint();
	}

	private void build()
	{
		content.removeAll();
		rows.clear();
		if (tab == Tab.ABOUT)
		{
			about();
			return;
		}
		if (view == null)
		{
			return;
		}
		if (tab == Tab.QUESTS)
		{
			quests();
			return;
		}
		for (int i = 0; i < view.route.stops(); i++)
		{
			StopRow r = new StopRow(i);
			rows.add(r);
			content.add(r);
		}
		stop = -1;
		update();
		filter();
	}

	private void update()
	{
		int at = view.stop();
		boolean moved = at != stop;
		if (moved)
		{
			open.remove(stop);
			open.add(at);
			stop = at;
		}
		rows.forEach(StopRow::update);
		if (moved && at < rows.size() && search.getText().isEmpty())
		{
			// After the layout: only then the row has its place.
			SwingUtilities.invokeLater(() ->
			{
				if (at < rows.size())
				{
					Rectangle r = rows.get(at).getBounds();
					content.scrollRectToVisible(new Rectangle(r.x, r.y, r.width, Math.max(r.height, scroll.getViewport().getHeight())));
				}
			});
		}
	}

	private void filter()
	{
		String words = search.getText().trim().toLowerCase(Locale.ENGLISH);
		if (tab == Tab.QUESTS && view != null)
		{
			build();
		}
		else
		{
			rows.forEach(r -> r.setVisible(words.isEmpty() || r.words().contains(words)));
		}
		revalidate();
		repaint();
	}

	private void quests()
	{
		String words = search.getText().trim().toLowerCase(Locale.ENGLISH);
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
		content.add(text("This plugin only shows information. It never clicks, types or changes a menu, and it marks nothing during a fight.\n\nChoose what it shows in RuneLite's settings, under Multi questing.", Color.WHITE, INNER));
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
			body.removeAll();
			remove(body);
			if (open.contains(index))
			{
				fill(s);
				add(body, BorderLayout.CENTER);
			}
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
			}
		}

		private JComponent row(Line l, int i)
		{
			Tracker.Tick tick = view.tick(i);
			boolean here = i == view.at;
			String sign = tick == Tracker.Tick.DONE ? "[x] " : tick == Tracker.Tick.SKIPPED ? "[-] " : here ? "[>] " : "[ ] ";
			JTextArea t = text(sign + (l.step == null ? "" : l.step.n + ". ") + l.text, here ? GOOD : tick == Tracker.Tick.OPEN ? Color.WHITE : ColorScheme.MEDIUM_GRAY_COLOR, INNER - 12);
			t.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
			click(t, "Go here, or change the tick", e ->
			{
				JPopupMenu menu = new JPopupMenu();
				menu.add(item("Go to this step", () -> actions.jump(i)));
				menu.add(item(tick == Tracker.Tick.OPEN ? "Mark as done" : "Mark as not done", () -> actions.toggle(i)));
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

	private static JButton button(String name, String tip, Runnable action)
	{
		JButton b = new JButton(name);
		b.setFocusable(false);
		b.setToolTipText(tip);
		b.addActionListener(e -> action.run());
		return b;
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

	/** Never reads the words as HTML: they can come from the clipboard. */
	private static JLabel label(String words, Color colour)
	{
		JLabel l = new JLabel();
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
			public Dimension getMaximumSize()
			{
				return getPreferredSize();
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
}
