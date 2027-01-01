package com.osrsquestplanner;

import java.awt.Color;

/** The colours that the box, the notes and the side panel share. */
final class Colours
{
	/** Done, or with you. */
	static final Color GOOD = new Color(110, 220, 120);
	/** In the bank, or to do something for. */
	static final Color BANK = new Color(240, 220, 100);
	static final Color WARN = new Color(255, 190, 90);
	static final Color LATE = new Color(255, 150, 40);
	/** Missing. */
	static final Color BAD = new Color(255, 110, 100);
	static final Color HEADING = new Color(230, 200, 120);
	static final Color QUIET = new Color(180, 180, 180);
	/** Under words over the game. */
	static final Color GROUND = new Color(0, 0, 0, 170);

	private Colours()
	{
	}
}
