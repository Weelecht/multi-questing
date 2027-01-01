package com.osrsquestplanner;

import java.awt.*;
import javax.swing.*;
import javax.swing.text.View;
import net.runelite.client.ui.FontManager;

/** What the side panel is made of. */
final class Parts
{
	private Parts()
	{
	}

	static Component gap(int height)
	{
		return Box.createRigidArea(new Dimension(0, height));
	}

	/** One line: what does not fit ends in three dots. Never reads the words as HTML: they can come from the clipboard. most: how wide it may get. */
	static JLabel label(String words, Color colour, int most)
	{
		JLabel l = new JLabel()
		{
			@Override
			public Dimension getPreferredSize()
			{
				Dimension d = super.getPreferredSize();
				return new Dimension(Math.min(d.width, Math.max(10, most)), d.height);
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
		l.setAlignmentX(Component.LEFT_ALIGNMENT);
		return l;
	}

	/** Plain text that wraps, as tall as its words need. */
	static JTextArea text(String words, Color colour, int width)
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
		t.setAlignmentX(Component.LEFT_ALIGNMENT);
		return t;
	}

	/** A part that holds others, without a ground of its own. */
	static JPanel panel(LayoutManager layout)
	{
		JPanel p = new JPanel(layout);
		p.setOpaque(false);
		p.setAlignmentX(Component.LEFT_ALIGNMENT);
		return p;
	}

	/** The same, for parts one under the other. */
	static JPanel column()
	{
		JPanel p = panel(null);
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		return p;
	}

	/** As wide as there is room for, and never higher than this. */
	static <T extends JComponent> T high(T c, int height)
	{
		c.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
		return c;
	}
}
