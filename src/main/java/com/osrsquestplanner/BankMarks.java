package com.osrsquestplanner;

import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.client.ui.overlay.OverlayManager;

/** Switches the list of what to take along and its marks in the bank on and off with the plugin. */
@Singleton
final class BankMarks
{
	private final OverlayManager overlays;
	private final BankList list;
	private final BankOverlay marks;
	private final BankNote note;

	@Inject
	BankMarks(OverlayManager overlays, BankList list, BankOverlay marks, BankNote note)
	{
		this.overlays = overlays;
		this.list = list;
		this.marks = marks;
		this.note = note;
	}

	void start(Bag bag)
	{
		list.start(bag);
		overlays.add(marks);
		overlays.add(note);
	}

	void stop()
	{
		overlays.remove(marks);
		overlays.remove(note);
		list.stop();
	}
}
