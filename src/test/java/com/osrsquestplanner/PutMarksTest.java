package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetItem;
import org.junit.Test;
import static com.osrsquestplanner.StockTest.BUCKET;
import static com.osrsquestplanner.StockTest.CHISEL;
import static com.osrsquestplanner.StockTest.FEATHER;
import static com.osrsquestplanner.StockTest.HAMMER;
import static com.osrsquestplanner.StockTest.PLANK;
import static com.osrsquestplanner.StockTest.ROPE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The orange frames in the pack with the bank or a deposit box open, and the list beside it. A made-up client and account; pictures go to the build folder. */
public class PutMarksTest
{
	private final MadeUp game = new MadeUp();
	private Tracker tracker;
	private boolean on = true;
	private boolean own;
	private Spot here = new Spot(3093, 3243, 0);
	private final BankList list = new BankList(() -> tracker, game.client, Banks.load(TestData.GSON));
	private final Holdings holdings = new Holdings(() -> tracker, () -> here, game.client, list, Banks.load(TestData.GSON), id -> id >= MadeUp.NOTE ? id - MadeUp.NOTE : id, StockTest::stacks, id -> null,
		() -> on, () -> own, StockTest.ROOM, StockTest.TELEPORTS);

	private void start()
	{
		tracker = new Tracker(StockTest.made(""));
		tracker.toggle(1);
		tracker.jump(0);
		list.start(game.bag);
		holdings.start();
	}

	private void open(int widget, boolean open)
	{
		Widget w = mock(Widget.class);
		when(w.isHidden()).thenReturn(!open);
		when(game.client.getWidget(widget)).thenReturn(w);
	}

	/** The pack as in the first bank of StockTest: place 0 a rope, 1 the feathers, 2 a hammer, 3 to 6 planks, 7 a bucket, 8 a chisel. */
	private void pack()
	{
		game.inventory(ROPE, 1, FEATHER, 40, HAMMER, 1, PLANK, 1, PLANK, 1, PLANK, 1, PLANK, 1, BUCKET, 1, CHISEL, 1);
	}

	@Test
	public void onlyWithTheBankOrADepositBoxOpen()
	{
		start();
		pack();
		game.bank();
		assertNotNull(holdings.stock());
		assertNull("no bank on the screen: nothing is framed", holdings.mark(8, CHISEL));
		open(InterfaceID.Bankmain.UNIVERSE, true);
		assertNotNull(holdings.mark(8, CHISEL));
		open(InterfaceID.Bankmain.UNIVERSE, false);
		open(InterfaceID.BankDepositbox.UNIVERSE, true);
		assertNotNull("a deposit box counts as well", holdings.mark(8, CHISEL));
		on = false;
		game.tick++;
		assertNull("switched off", holdings.mark(8, CHISEL));
		assertNull(holdings.stock());
	}

	@Test
	public void theFramesAreOnWhatCanGoAndOnNothingElse()
	{
		start();
		pack();
		game.bank();
		open(InterfaceID.Bankmain.UNIVERSE, true);
		assertNull("needed at this stop", holdings.mark(0, ROPE));
		Holdings.Mark feathers = holdings.mark(1, FEATHER);
		assertTrue("a part of the stack, with the amount", feathers.part && feathers.amount == 10);
		assertEquals("10", feathers.label());
		assertNull("needed before the next bank", holdings.mark(2, HAMMER));
		assertNull("the first plank stays: one is needed here", holdings.mark(3, PLANK));
		for (int place = 4; place <= 6; place++)
		{
			Holdings.Mark m = holdings.mark(place, PLANK);
			assertTrue("the last three go, each a whole place: no number", m != null && !m.part && m.label() == null);
		}
		assertNull("the player's own", holdings.mark(7, BUCKET));
		assertNotNull("done with", holdings.mark(8, CHISEL));
		assertNull("another item than the place holds", holdings.mark(8, ROPE));
		own = true;
		game.tick++;
		assertTrue("with the setting the player's own things are framed too, paler", holdings.mark(7, BUCKET).pale);
		assertFalse(holdings.mark(8, CHISEL).pale);
	}

	@Test
	public void putAwayTheFrameGoesAndTakenOutAgainItIsBack()
	{
		start();
		pack();
		game.bank();
		open(InterfaceID.Bankmain.UNIVERSE, true);
		assertEquals(4, holdings.stock().puts().size() + 1);
		assertEquals(Arrays.asList("Put away 3:", "3 Plank (keep 1)", "Chisel", "10 Feather (keep 30)", "Free places after this: 23"), PutNote.lines(holdings.stock()));
		// The three planks and the chisel go into the bank.
		game.inventory(ROPE, 1, FEATHER, 40, HAMMER, 1, PLANK, 1, BUCKET, 1);
		game.bank(PLANK, 3, CHISEL, 1);
		assertNull(holdings.mark(3, PLANK));
		Stock.Row plank = StockTest.row(holdings.stock(), PLANK);
		assertEquals("one with the player, three in the bank", 1, plank.pack);
		assertEquals(3, plank.bank);
		assertEquals(0, plank.put);
		assertNull("the chisel in the bank is nothing to speak of", StockTest.row(holdings.stock(), CHISEL));
		assertEquals(Arrays.asList("Put away 1:", "10 Feather (keep 30)", "Free places after this: 23"), PutNote.lines(holdings.stock()));
		// Taken out again: framed again.
		game.inventory(ROPE, 1, FEATHER, 40, HAMMER, 1, PLANK, 1, BUCKET, 1, PLANK, 1, PLANK, 1);
		game.bank(PLANK, 1, CHISEL, 1);
		assertNull(holdings.mark(3, PLANK));
		assertNotNull(holdings.mark(5, PLANK));
		assertNotNull(holdings.mark(6, PLANK));
	}

	@Test
	public void notesGoWhenTheItemIsNotNeededBeforeTheNextBank()
	{
		start();
		game.inventory(ROPE, 1, PLANK + MadeUp.NOTE, 20, CHISEL + MadeUp.NOTE, 2);
		game.bank();
		open(InterfaceID.Bankmain.UNIVERSE, true);
		assertNull("a plank is needed here: its notes are left alone", holdings.mark(1, PLANK + MadeUp.NOTE));
		Holdings.Mark chisels = holdings.mark(2, CHISEL + MadeUp.NOTE);
		assertTrue("the whole stack of notes", chisels != null && !chisels.part);
		assertEquals(25, holdings.stock().room.free);
	}

	@Test
	public void workedOutOnceATick()
	{
		start();
		pack();
		game.bank();
		open(InterfaceID.Bankmain.UNIVERSE, true);
		Stock first = holdings.stock();
		for (int i = 0; i < 50; i++)
		{
			holdings.mark(i % 9, PLANK);
		}
		assertTrue("fifty frames, one answer", first == holdings.stock());
		game.tick++;
		assertTrue(first != holdings.stock());
	}

	private static boolean has(BufferedImage image, Rectangle in, int colour)
	{
		for (int x = in.x - 2; x < in.x + in.width + 2; x++)
		{
			for (int y = in.y - 2; y < in.y + in.height + 2; y++)
			{
				if ((image.getRGB(x, y) & 0xffffff) == (colour & 0xffffff))
				{
					return true;
				}
			}
		}
		return false;
	}

	/** The pack beside the bank as the game lays it out, four in a row, with our frames on it and the list beside the bank. */
	@Test
	public void thePicture() throws Exception
	{
		start();
		pack();
		game.bank();
		open(InterfaceID.Bankmain.UNIVERSE, true);
		BufferedImage image = new BufferedImage(765, 503, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setColor(new Color(62, 53, 41));
		g.fillRect(0, 0, 765, 503);
		Rectangle bank = new Rectangle(12, 2, 488, 332);
		g.setColor(new Color(73, 64, 52));
		g.fillRect(bank.x, bank.y, bank.width, bank.height);
		int[] ids = {ROPE, FEATHER, HAMMER, PLANK, PLANK, PLANK, PLANK, BUCKET, CHISEL};
		Color[] looks = {new Color(150, 110, 60), Color.WHITE, Color.GRAY, new Color(170, 130, 80), new Color(170, 130, 80), new Color(170, 130, 80), new Color(170, 130, 80), Color.LIGHT_GRAY, new Color(120, 120, 150)};
		PutOverlay overlay = new PutOverlay(holdings);
		Rectangle[] at = new Rectangle[ids.length];
		for (int i = 0; i < ids.length; i++)
		{
			at[i] = new Rectangle(563 + i % 4 * 42, 213 + i / 4 * 36, 36, 32);
			g.setColor(looks[i]);
			g.fillOval(at[i].x + 8, at[i].y + 6, 20, 20);
			Widget w = mock(Widget.class);
			when(w.getIndex()).thenReturn(i);
			WidgetItem item = mock(WidgetItem.class);
			when(item.getWidget()).thenReturn(w);
			when(item.getCanvasBounds()).thenReturn(at[i]);
			overlay.renderItemOverlay(g, ids[i], item);
		}
		List<String> lines = PutNote.lines(holdings.stock());
		// The pack of the game in its smallest window, and the list of what to take along at its place beside the bank.
		Rectangle pack = new Rectangle(548, 205, 190, 261);
		Rectangle theirs = PutNote.box(g, Arrays.asList("Take along, not on this screen:", "1 x Rope (tab 2)"), bank, 765, 503);
		Rectangle foot = PutNote.place(120, 60, bank, Arrays.asList(new Rectangle(0, 0, 1, 1)), 1600, 900);
		assertEquals("with room: right of the bank, at its foot", new Rectangle(504, 270, 120, 60), foot);
		Rectangle note = PutNote.draw(g, lines, bank, Arrays.asList(pack, theirs), 765, 503);
		g.dispose();
		int orange = PutOverlay.COLOUR.getRGB();
		boolean[] framed = {false, true, false, false, true, true, true, false, true};
		for (int i = 0; i < ids.length; i++)
		{
			assertEquals("place " + i, framed[i], has(image, at[i], orange));
		}
		assertTrue("inside the window", note.x >= 0 && note.y >= 0 && note.x + note.width <= 765 && note.y + note.height <= 503);
		assertFalse("never over the pack that the frames are in", note.intersects(pack));
		assertFalse("nor over the list of what to take along", note.intersects(theirs));
		assertFalse("nor over the bank itself", note.intersects(bank));
		String to = System.getProperty("pictures", "build/pictures");
		new File(to).mkdirs();
		ImageIO.write(image, "png", new File(to, "put-marks.png"));
	}
}
