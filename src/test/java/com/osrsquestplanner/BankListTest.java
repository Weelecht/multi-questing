package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;
import net.runelite.api.gameval.VarbitID;
import org.junit.Test;
import static com.osrsquestplanner.TestData.GSON;
import static com.osrsquestplanner.TestData.GUIDE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** What to take out of the bank up to the next stop with a bank, and its marks. */
public class BankListTest
{
	static final int LAW = 563;
	static final int COINS = 995;
	static final int RING8 = 2552;
	private static final Banks BANKS = Banks.load(GSON);

	/** Stop 1 Lumbridge castle, 2 Draynor bank, 3 a field far from any bank, 4 Varrock west bank, 5 the field again. */
	static String route(String two, String four)
	{
		return "{\"format\":\"osrs-quest-planner-route\",\"version\":2,\"name\":\"Test\",\"stops\":["
			+ "{\"n\":1,\"place\":\"Lumbridge\",\"at\":[3222,3218,0],\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"1\"}]},"
			+ "{\"n\":2,\"place\":\"Draynor\",\"at\":[3093,3243,0]," + two + "\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"2\"}]},"
			+ "{\"n\":3,\"place\":\"Field\",\"at\":[3150,3340,0],\"travel\":\"Varrock Teleport\",\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"3\"}]},"
			+ "{\"n\":4,\"place\":\"Varrock\",\"at\":[3185,3441,0]," + four + "\"travel\":\"Ring of dueling: Ferox Enclave\",\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"4\"}]},"
			+ "{\"n\":5,\"place\":\"Field\",\"at\":[3150,3340,0],\"travel\":\"Falador Teleport\",\"visits\":[{\"quest\":\"Rune Mysteries\",\"steps\":\"5\"}]}]}";
	}

	static Route made(String two, String four)
	{
		return Route.of(RouteFile.parse(GSON, route(two, four)), GUIDE);
	}

	private static BankList list(MadeUp game, Tracker tracker, Take... takes)
	{
		BankList l = new BankList(() -> tracker, game.client, BANKS);
		l.start(game.bag);
		l.add((t, s) -> Arrays.asList(takes));
		return l;
	}

	@Test
	public void theBanksAreRead()
	{
		assertTrue(BANKS.size() > 100);
		assertEquals("Varrock west bank", BANKS.nearest(new Spot(3183, 3436, 0)).name);
		assertTrue(BANKS.near(new Spot(3093, 3243, 0), 15));
		assertFalse("a field between Draynor and Varrock", BANKS.near(new Spot(3150, 3340, 0), BankStretch.NEAR));
		assertNull(BANKS.nearest(null));
		assertNull("far from everything", BANKS.nearest(new Spot(100, 100, 0)));
	}

	@Test
	public void theStretchEndsAtTheNextStopNearABank()
	{
		Route r = made("", "");
		BankStretch s = BankStretch.of(r, 0, BANKS);
		assertEquals("Draynor has a bank", 1, s.bankStop);
		assertEquals(r.firstLine(1), s.end);
		// Standing at Draynor: its own bank does not end the stretch, the next one does.
		s = BankStretch.of(r, r.firstLine(1), BANKS);
		assertEquals(3, s.bankStop);
		assertEquals("up to and with the journey to Varrock", r.firstLine(3), s.end);
		List<String> travel = new ArrayList<>();
		s.journeys(r).forEach(stop -> travel.add(String.valueOf(stop.travel)));
		assertEquals(Arrays.asList("Varrock Teleport", "Ring of dueling: Ferox Enclave"), travel);
		// At the journey itself that journey counts, a line later it is behind.
		assertEquals("Varrock Teleport", BankStretch.of(r, r.firstLine(2), BANKS).journeys(r).get(0).travel);
		assertEquals("Ring of dueling: Ferox Enclave", BankStretch.of(r, r.firstLine(2) + 1, BANKS).journeys(r).get(0).travel);
		s = BankStretch.of(r, r.firstLine(4), BANKS);
		assertEquals("no bank ahead", -1, s.bankStop);
		assertEquals(r.lines.size() - 1, s.end);
		assertEquals("over", -1, BankStretch.of(r, r.lines.size(), BANKS).bankStop);
	}

	@Test
	public void aRouteThatMarksItsBankStopsIsBelieved()
	{
		Route r = made("", "\"bank\":true,");
		assertEquals("Draynor is near a bank, but the planner does not go there", 3, BankStretch.of(r, 0, BANKS).bankStop);
		assertTrue(r.file.stops.get(3).bank);
		assertFalse(r.file.stops.get(1).bank);
	}

	@Test
	public void countsWhatIsWithYouAndWhatTheBankHas()
	{
		MadeUp game = new MadeUp().inventory(COINS, 300, RING8 + MadeUp.NOTE, 2).worn(RING8, 1).bank(COINS, 5000, LAW + MadeUp.PLACEHOLDER, 0);
		Tracker t = new Tracker(made("", ""));
		BankList l = list(game, t, new Take("Coins", new int[]{COINS}, 1000, "a ticket", true), new Take("Coins", new int[]{COINS}, 200, "a fare", false),
			new Take("Ring of dueling", new int[]{RING8}, 2, "teleports", false), new Take("Law rune", new int[]{LAW}, 3, "teleports", false));
		List<BankList.Row> rows = l.rows();
		assertEquals(3, rows.size());
		BankList.Row coins = rows.get(0);
		assertEquals(1200, coins.amount);
		assertEquals(300, coins.with);
		assertEquals(900, coins.left);
		assertEquals(5000, coins.inBank);
		assertTrue(coins.about);
		assertEquals("a ticket and more", coins.why);
		assertEquals("worn counts, notes do not", 1, rows.get(1).with);
		assertEquals(1, rows.get(1).left);
		assertEquals("a placeholder is no item", 0, rows.get(2).inBank);
		assertSame("the same list until something changes", rows, l.rows());
		assertNotNull(l.mark(COINS));
		assertNull("nothing of it in the list", l.mark(4151));
		// Taken out: the mark goes at once. Put back: it is there again.
		game.inventory(COINS, 1200);
		assertNull(l.mark(COINS));
		game.inventory(COINS, 300);
		assertEquals(900, l.mark(COINS).left);
	}

	@Test
	public void theBankThatWasNeverOpenedIsNotKnown()
	{
		MadeUp game = new MadeUp();
		BankList l = list(game, new Tracker(made("", "")), new Take("Law rune", new int[]{LAW}, 3, "teleports", false));
		assertEquals(-1, l.rows().get(0).inBank);
		assertEquals(3, l.rows().get(0).left);
		assertNull("the bank is not open", l.rows().get(0).place);
	}

	@Test
	public void runesInThePouchCountWhileItIsCarried()
	{
		MadeUp game = new MadeUp().pouch(1, 7, LAW, 40).inventory(LAW, 1);
		BankList l = list(game, new Tracker(made("", "")), new Take("Law rune", new int[]{LAW}, 3, "teleports", false));
		assertEquals("the pouch is in the bank", 1, l.rows().get(0).with);
		game.inventory(LAW, 1, Pouch.IDS[0], 1);
		assertEquals(41, l.rows().get(0).with);
		assertEquals(0, l.rows().get(0).left);
	}

	@Test
	public void aSourceThatCountedItselfIsTakenAtItsWord()
	{
		MadeUp game = new MadeUp().inventory(LAW, 50).bank(LAW, 10);
		BankList l = list(game, new Tracker(made("", "")), new Take("Law rune", new int[]{LAW}, 2, "teleports", false).net());
		assertEquals(2, l.rows().get(0).left);
		assertEquals(0, l.rows().get(0).with);
	}

	@Test
	public void saysInWhichTabAnItemLiesAndNamesWhatIsNotOnTheScreen()
	{
		MadeUp game = new MadeUp().bank(4151, 1, 1215, 1, LAW, 100, COINS, 9000);
		game.varbits.put(VarbitID.BANK_TAB_1, 2);
		game.varbits.put(VarbitID.BANK_TAB_2, 1);
		BankList l = list(game, new Tracker(made("", "")), new Take("Law rune", new int[]{LAW}, 3, "teleports", false), new Take("Coins", new int[]{COINS}, 1200, "a fare", true),
			new Take("Fire rune", new int[]{554}, 1, "teleports", false));
		assertEquals("tab 2", l.rows().get(0).place);
		assertEquals("main tab", l.rows().get(1).place);
		assertNull("the bank has none", l.rows().get(2).place);
		assertEquals(Arrays.asList("Take along, not on this screen:", "3 x Law rune (tab 2)", "~1200 x Coins (main tab)"), BankNote.lines(l.rows(), r -> false));
		assertEquals(Collections.emptyList(), BankNote.lines(l.rows(), r -> true));
		assertEquals("only what the bank has", "2", BankOverlay.label(new BankList.Row("Law rune", new int[]{LAW}, 5, 0, 2, 5, "", false)));
	}

	@Test
	public void nothingWithoutARoute()
	{
		MadeUp game = new MadeUp();
		BankList l = new BankList(() -> null, game.client, BANKS);
		l.start(game.bag);
		l.add((t, s) -> Collections.singletonList(new Take("Law rune", new int[]{LAW}, 3, "teleports", false)));
		assertTrue(l.rows().isEmpty());
		assertNull(l.stretch());
		assertNull(l.mark(LAW));
	}

	/** A picture of a bank with two marks and the note beside it, for a look without the game. */
	@Test
	public void drawsAMarkedBank() throws Exception
	{
		BufferedImage picture = new BufferedImage(640, 300, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = picture.createGraphics();
		g.setColor(new Color(62, 53, 41));
		g.fillRect(0, 0, 640, 300);
		Rectangle bank = new Rectangle(20, 20, 400, 250);
		Rectangle list = new Rectangle(30, 60, 380, 180);
		g.setColor(new Color(73, 64, 52));
		g.fillRect(bank.x, bank.y, bank.width, bank.height);
		g.setColor(new Color(40, 34, 26));
		g.fillRect(list.x, list.y, list.width, list.height);
		for (int row = 0; row < 4; row++)
		{
			for (int col = 0; col < 8; col++)
			{
				g.setColor(new Color(120, 110, 90));
				g.fillOval(40 + col * 46 + 6, 68 + row * 44 + 6, 24, 20);
			}
		}
		ItemMark.draw(g, new Rectangle(40 + 2 * 46, 68, 36, 32), list, "2", BankOverlay.COLOUR, false);
		ItemMark.draw(g, new Rectangle(40 + 5 * 46, 68 + 44, 36, 32), list, "~1200", BankOverlay.COLOUR, true);
		// Half under the lower edge of the list: cut off there.
		ItemMark.draw(g, new Rectangle(40, 68 + 4 * 44 - 10, 36, 32), list, "1", BankOverlay.COLOUR, false);
		Rectangle note = BankNote.draw(g, Arrays.asList("Take along, not on this screen:", "1 x Ring of dueling (tab 3)", "3 x Air rune (main tab)"), bank, 640, 300);
		g.dispose();
		assertTrue("to the right of the bank", note.x >= bank.x + bank.width);
		int blue = BankOverlay.COLOUR.getRGB() & 0xffffff;
		assertEquals("the frame", blue, picture.getRGB(40 + 2 * 46 - 1, 68 + 10) & 0xffffff);
		assertEquals("nothing below the list", new Color(73, 64, 52).getRGB(), picture.getRGB(50, list.y + list.height + 3));
		String to = System.getProperty("pictures");
		if (to != null)
		{
			new File(to).mkdirs();
			ImageIO.write(picture, "png", new File(to, "bank-marks.png"));
		}
	}
}
