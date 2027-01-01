package com.osrsquestplanner;

import javax.inject.*;
import lombok.RequiredArgsConstructor;
import net.runelite.client.input.MouseManager;
import net.runelite.client.ui.overlay.OverlayManager;

/** Switches the list of what to take along and its marks in the bank on and off with the plugin. */
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
final class BankMarks
{
	private final OverlayManager overlays;
	private final BankList list;
	private final BankOverlay marks;
	private final BankNote note;
	private final TakeTab tab;
	private final TakeTabButton button;
	private final MouseManager mouse;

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
