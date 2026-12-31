package com.osrsquestplanner;

import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.client.input.MouseManager;
import net.runelite.client.ui.overlay.OverlayManager;

/** Switches the list of what to take along and its marks in the bank on and off with the plugin. */
@Singleton
final class BankMarks
{
	private final OverlayManager overlays;
	private final BankList list;
	private final BankOverlay marks;
	private final BankNote note;
	private final TakeTab tab;
	private final TakeTabButton button;
	private final MouseManager mouse;

	@Inject
	BankMarks(OverlayManager overlays, BankList list, BankOverlay marks, BankNote note, TakeTab tab, TakeTabButton button, MouseManager mouse)
	{
		this.overlays = overlays;
		this.list = list;
		this.marks = marks;
		this.note = note;
		this.tab = tab;
		this.button = button;
		this.mouse = mouse;
	}

	void start(Bag bag)
	{
		list.start(bag);
		overlays.add(marks);
		overlays.add(note);
		tab.start();
		overlays.add(button);
		mouse.registerMouseListener(button.mouse);
	}

	void stop()
	{
		overlays.remove(marks);
		overlays.remove(note);
		mouse.unregisterMouseListener(button.mouse);
		overlays.remove(button);
		tab.stop();
		list.stop();
	}
}
