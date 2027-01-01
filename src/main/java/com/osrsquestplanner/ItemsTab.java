package com.osrsquestplanner;

import static com.osrsquestplanner.Colours.*;
import static com.osrsquestplanner.Parts.*;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.*;
import net.runelite.client.util.AsyncBufferedImage;

/**
 * The part "Items" of the side panel: every thing the player has, ordered by when the route needs it, with its picture as the game draws
 * it, where it is, and what it is for; then what can go into the bank and what the route is done with. A few lines on top say how many
 * places are free against what the coming steps fill, and what of the worn things the route needs. Each group folds; the search field filters.
 * It lives inside the one list of the panel that scrolls, and never asks for more width than the panel has.
 */
final class ItemsTab
{
	/** The picture of an item with its amount, as RuneLite draws it. */
	interface Icons
	{
		BufferedImage of(int id, int quantity, boolean stack);
	}

	static final String NOW = "Now";
	static final String SOON = "Before the next bank";
	static final String KEEP = "Keep with you";
	static final String LATER = "Can be banked";
	static final String DONE = "Done with";
	static final String OWN = "Not in the route";
	static final String BANKED = "In the bank for later";

	private static final int WIDE = PluginPanel.PANEL_WIDTH - 12;
	private static final int ICON_W = 27;
	private static final int ICON_H = 24;
	private static final Color QUIET = ColorScheme.LIGHT_GRAY_COLOR;

	Icons icons;
	/** The groups that are folded. What the route does not know and what lies in the bank start that way: they are the long ones. */
	private final Set<String> shut = new HashSet<>(Arrays.asList(OWN, BANKED));
	private String made;

	/** Whether the list on the screen is not the one for this stock. */
	boolean changed(Stock s)
	{
		return !Objects.equals(made, s == null ? "" : s.key());
	}

	/** words: what the search field holds, in small letters. again: makes the list again, after a group was folded or opened. */
	void fill(JPanel content, Stock s, String words, Runnable again)
	{
		made = s == null ? "" : s.key();
		content.add(gap(4));
		if (s == null)
		{
			content.add(text("Nothing to say about your items at this moment: log in, or switch \"Items to put away\" on in the settings.", QUIET, WIDE));
			return;
		}
		Room room = s.room;
		if (room.free >= 0)
		{
			boolean little = room.peak > room.free;
			content.add(text("Free places: " + room.free + " of " + Room.PLACES + "." + (room.keep() == null ? "" : " " + room.keep() + "."), little ? WARN : Color.WHITE, WIDE));
		}
		else if (room.keep() != null)
		{
			content.add(text(room.keep() + ".", Color.WHITE, WIDE));
		}
		for (String warn : new String[]{room.split(), room.tight(), room.foodWords()})
		{
			if (warn != null)
			{
				content.add(text(warn, BAD, WIDE));
			}
		}
		String gear = gear(s);
		if (gear != null)
		{
			content.add(text(gear, QUIET, WIDE));
		}
		content.add(text(s.atBank ? "At a bank: what can go is framed in orange in your pack." : "Orange frames show at a bank what can go.", QUIET, WIDE));
		content.add(gap(4));
		int shown = 0;
		shown += group(content, NOW, s.of(Stock.Kind.NOW), words, again);
		shown += group(content, SOON + (s.bankStop > 0 ? " (stop " + s.bankStop + ")" : ""), s.of(Stock.Kind.SOON), words, again);
		shown += group(content, KEEP, s.of(Stock.Kind.KEEP), words, again);
		shown += group(content, LATER, s.of(Stock.Kind.LATER), words, again);
		shown += group(content, DONE, s.of(Stock.Kind.DONE), words, again);
		shown += group(content, OWN, s.of(Stock.Kind.OWN), words, again);
		shown += group(content, BANKED, s.banked(), words, again);
		if (shown == 0)
		{
			content.add(text(words.isEmpty() ? "You carry nothing, and the route needs nothing from the bank." : "Nothing found.", QUIET, WIDE));
		}
	}

	/** "Worn for the route: A, B. Worn, not needed before the next bank: C." or null when nothing worn is known to the route. */
	static String gear(Stock s)
	{
		List<String> needed = new ArrayList<>();
		List<String> off = new ArrayList<>();
		for (Stock.Row r : s.rows)
		{
			if (r.worn <= 0 || r.kind == Stock.Kind.OWN)
			{
				continue;
			}
			(r.kind == Stock.Kind.LATER || r.kind == Stock.Kind.DONE ? off : needed).add(r.name);
		}
		if (needed.isEmpty() && off.isEmpty())
		{
			return null;
		}
		return (needed.isEmpty() ? "" : "Worn for the route: " + Needs.some(needed, false) + ". ") + (off.isEmpty() ? "" : "Worn, not needed before the next bank: " + Needs.some(off, false) + ".");
	}

	private int group(JPanel content, String title, List<Stock.Row> rows, String words, Runnable again)
	{
		List<Stock.Row> found = rows.stream().filter(r -> (r.label() + " " + r.when() + " " + r.state() + " " + title).toLowerCase(Locale.ENGLISH).contains(words)).collect(Collectors.toList());
		if (found.isEmpty())
		{
			return 0;
		}
		int bracket = title.indexOf(" (");
		String name = bracket < 0 ? title : title.substring(0, bracket);
		boolean folded = shut.contains(name) && words.isEmpty();
		JLabel head = label((folded ? "+ " : "- ") + title + " (" + found.size() + ")", HEADING, WIDE);
		head.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		head.setToolTipText(folded ? "Show these" : "Hide these");
		head.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (!shut.remove(name))
				{
					shut.add(name);
				}
				again.run();
			}
		});
		content.add(head);
		content.add(gap(2));
		if (!folded)
		{
			for (Stock.Row r : found)
			{
				content.add(row(r));
				content.add(gap(2));
			}
		}
		content.add(gap(4));
		return found.size();
	}

	private static Color colour(Stock.Row r)
	{
		switch (r.kind)
		{
			case NOW:
			case SOON:
				return r.where == Stock.Where.MISSING ? BAD : r.where == Stock.Where.GIVEN ? QUIET : r.where == Stock.Where.BANK || r.where == Stock.Where.NOTES || r.where == Stock.Where.UNSEEN ? BANK : GOOD;
			case LATER:
			case DONE:
				return r.with() ? PutOverlay.COLOUR : QUIET;
			case KEEP:
				return Color.WHITE;
			default:
				return QUIET;
		}
	}

	private JComponent row(Stock.Row r)
	{
		JPanel p = new JPanel(new BorderLayout(4, 0))
		{
			@Override
			public Dimension getPreferredSize()
			{
				return new Dimension(WIDE, super.getPreferredSize().height);
			}

			@Override
			public Dimension getMinimumSize()
			{
				return new Dimension(0, super.getPreferredSize().height);
			}

			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, super.getPreferredSize().height);
			}
		};
		p.setOpaque(true);
		p.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		p.setBorder(new EmptyBorder(2, 4, 2, 4));
		p.setAlignmentX(Component.LEFT_ALIGNMENT);
		int n = r.with() ? r.worn + r.pack + r.notes : r.bank;
		BufferedImage image = icons == null || r.members.isEmpty() ? null : icons.of(r.members.get(0), Math.max(1, n), n > 1);
		Picture picture = new Picture(image);
		if (image instanceof AsyncBufferedImage)
		{
			((AsyncBufferedImage) image).onLoaded(picture::repaint);
		}
		p.add(picture, BorderLayout.WEST);
		int room = WIDE - 8 - ICON_W - 4;
		JPanel words = column();
		JPanel first = panel(new BorderLayout(4, 0));
		JLabel state = label(r.state(), colour(r), room / 2);
		first.add(label(r.label(), Color.WHITE, room - state.getPreferredSize().width - 4), BorderLayout.CENTER);
		first.add(state, BorderLayout.EAST);
		words.add(first);
		words.add(label(r.brief() + (r.forRoom ? ", goes for room" : ""), r.kind == Stock.Kind.LATER || r.kind == Stock.Kind.DONE ? PutOverlay.COLOUR : QUIET, room));
		if (r.note != null)
		{
			words.add(label(r.note, QUIET, room));
		}
		p.add(words, BorderLayout.CENTER);
		// The whole of it for who holds the mouse over a line that was cut. Never read as HTML.
		String tip = (r.label() + ": " + r.state() + ". " + r.when() + "." + (r.note == null ? "" : " " + r.note)).replaceAll("[<>]", " ");
		p.setToolTipText(tip);
		return p;
	}

	/** The item as the game draws it, a little smaller so that a line of the list is two lines of text high. */
	private static final class Picture extends JComponent
	{
		private final BufferedImage image;

		private Picture(BufferedImage image)
		{
			this.image = image;
			setPreferredSize(new Dimension(ICON_W, ICON_H));
			setMinimumSize(getPreferredSize());
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			if (image != null)
			{
				((Graphics2D) g).setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				g.drawImage(image, 0, (getHeight() - ICON_H) / 2, ICON_W, ICON_H, null);
			}
		}
	}
}
