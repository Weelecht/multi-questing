package com.osrsquestplanner;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import net.runelite.api.Skill;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;
import org.junit.Before;
import org.junit.Test;
import static com.osrsquestplanner.TestData.GSON;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Whether the teleports on the way have their runes and items, with a made-up client: only what it shows counts. */
public class TeleportItemsTest
{
	private static final Teleports DATA = new Teleports(GSON);
	private static final Banks BANKS = Banks.load(GSON);
	private static final int AIR = 556;
	private static final int WATER = 555;
	private static final int EARTH = 557;
	private static final int FIRE = 554;
	private static final int LAW = 563;
	private static final int DUST = 4696;
	private static final int STAFF_OF_AIR = 1381;
	private static final int VARROCK_TABLET = 8007;
	private static final int RING1 = 2566;
	private static final int RING8 = 2552;
	private static final int DRAMEN = 772;
	private static final int CLOAK1 = 13121;
	/** The easy Ardougne diary, which the cloak's teleport to the monastery asks for. */
	private static final int ARDOUGNE_EASY = 4458;
	/** As the planner writes it: by cloak to the monastery, 52 tiles to the fairy ring DJP, and the ring to CKS. */
	private static final String BOARD = "\"board\":{\"teleport\":\"Ardougne cloak: Monastery\",\"net\":\"Fairy ring\",\"stop\":\"DJP\",\"at\":[2658,3230,0],\"tiles\":52},";
	private static final Spot FIELD = new Spot(3150, 3340, 0);
	private static final Spot DRAYNOR_BANK = new Spot(3093, 3243, 0);

	private final MadeUp game = new MadeUp();
	private final TestData.Game facts = new TestData.Game();
	private List<Ride> rides = Collections.emptyList();
	private Tracker tracker;
	private Spot here = FIELD;
	private boolean on = true;
	private BankList list;
	private TeleportItems items;

	@Before
	public void start()
	{
		game.levels.put(Skill.MAGIC, 50);
		list = new BankList(() -> tracker, game.client, BANKS);
		list.start(game.bag);
		items = new TeleportItems(() -> rides, () -> tracker, () -> here, () -> facts, () -> on, game.client, list, DATA);
		// At stop 1 of a route whose next stop has a bank and is walked to: no journey of the route asks for anything.
		tracker = new Tracker(BankListTest.made("", ""));
	}

	/** What Shortest Path tells of a way: one ride after the other. A name with a slash is a thing to click and what it shows, as for a fairy ring. */
	private void box(String... names)
	{
		List<Map<String, Object>> hops = new ArrayList<>();
		List<WorldPoint> path = new ArrayList<>();
		path.add(new WorldPoint(3000, 3000, 0));
		for (int i = 0; i < names.length; i++)
		{
			String[] n = names[i].split("/");
			WorldPoint to = new WorldPoint(3100 + 300 * i, 3100, 0);
			Map<String, Object> hop = new HashMap<>();
			hop.put("origin", path.get(path.size() - 1));
			hop.put("destination", to);
			hop.put("objectInfo", n.length > 1 ? n[0] : "");
			hop.put("displayInfo", n[n.length - 1]);
			hops.add(hop);
			path.add(to);
		}
		rides = Ride.of(hops, path);
		assertEquals(names.length, rides.size());
	}

	private String word(int ride)
	{
		TeleportCheck.Result r = items.word(rides.get(ride));
		return r == null ? null : r.word;
	}

	private TeleportCheck.State state(int ride)
	{
		return items.word(rides.get(ride)).state;
	}

	/** What the bank overlay would mark: "3 x Air rune". */
	private List<String> marks()
	{
		return list.rows().stream().filter(r -> r.left > 0).map(r -> r.left + " x " + r.name).collect(Collectors.toList());
	}

	@Test
	public void theTableIsRead()
	{
		assertTrue(DATA.size() > 300);
		assertEquals(2, DATA.ways("Varrock Teleport").size());
		assertEquals("teleport", DATA.kind("Ring of dueling: Ferox Enclave"));
		assertEquals("what the route adds in brackets is left out", 1, DATA.ways("Kharedst's memoirs: Lunch by the Lancalliums (Arceuus)").size());
		assertEquals("ring", DATA.kind("Fairy ring: DLQ"));
		assertEquals("ring", DATA.kind("Fairy ring D L S"));
		assertEquals("free", DATA.kind("Minigame teleport: Fishing Trawler"));
		assertEquals("other", DATA.kind("Charter ship: Port Sarim to Catherby"));
		assertNull(DATA.kind("Something nobody knows"));
		assertEquals(8, DATA.uses(RING8));
		assertEquals(1, DATA.uses(RING1));
		assertEquals("Law rune", DATA.item(LAW));
	}

	@Test
	public void runesWithAStaff()
	{
		box("Varrock Teleport");
		game.inventory(FIRE, 1, LAW, 1).worn(STAFF_OF_AIR, 1);
		assertEquals("ready", word(0));
		// In the bag the staff does nothing yet.
		game.worn().inventory(FIRE, 1, LAW, 1, STAFF_OF_AIR, 1);
		assertEquals("wield staff", word(0));
		assertEquals(TeleportCheck.State.WIELD, state(0));
		// Neither staff nor air runes, and the bank has only a staff: that is what to take.
		game.inventory(FIRE, 1, LAW, 1).bank(STAFF_OF_AIR, 1, AIR, 2);
		assertEquals("in bank", word(0));
		assertEquals(Collections.singletonList("1 x Staff of air"), marks());
	}

	@Test
	public void combinationRunes()
	{
		// Lumbridge Teleport: 3 air, 1 earth, 1 law. A dust rune is air and earth at once.
		box("Lumbridge Teleport");
		game.inventory(DUST, 3, LAW, 1).bank();
		assertEquals("ready", word(0));
		game.inventory(DUST, 2, LAW, 1);
		assertEquals("missing 1 air rune", word(0));
		// Twice in a row: the dust runes of the first are gone for the second.
		box("Lumbridge Teleport", "Lumbridge Teleport");
		game.inventory(DUST, 5, LAW, 2);
		assertEquals("ready", word(0));
		assertEquals("missing 1 air rune", word(1));
		game.inventory(DUST, 6, LAW, 2);
		assertEquals("ready", word(1));
	}

	@Test
	public void runePouch()
	{
		box("Varrock Teleport");
		game.pouch(1, 5, LAW, 20).pouch(2, 1, AIR, 50).pouch(3, 4, FIRE, 9);
		game.inventory(Pouch.IDS[0], 1);
		assertEquals("ready", word(0));
		// The pouch is not with you: its runes are not either.
		game.inventory();
		assertEquals("bank not seen", word(0));
		// A divine pouch counts the same.
		game.inventory(Pouch.IDS[2], 1);
		assertEquals("ready", word(0));
	}

	@Test
	public void tabletInsteadOfRunes()
	{
		box("Varrock Teleport");
		game.inventory(VARROCK_TABLET, 1).bank(AIR, 100, FIRE, 100, LAW, 100);
		assertEquals("the way that is complete wins over the one that was named", "ready", word(0));
		assertEquals("Varrock tablet", items.word(rides.get(0)).way.name);
		assertTrue(marks().isEmpty());
		// Without the tablet the spell is the one named, and its runes are marked.
		game.inventory();
		assertEquals("in bank", word(0));
		assertEquals("Varrock Teleport", items.word(rides.get(0)).way.name);
		assertEquals(Arrays.asList("3 x Air rune", "1 x Fire rune", "1 x Law rune"), marks());
		// A tablet needs no spellbook and no level.
		facts.numbers.put(-TeleportCheck.SPELLBOOK, 2);
		game.levels.put(Skill.MAGIC, 1);
		game.inventory(VARROCK_TABLET, 1);
		assertEquals("ready", word(0));
	}

	@Test
	public void jewelleryWithOneCharge()
	{
		box("Ring of dueling: Ferox Enclave");
		game.inventory(RING1, 1).bank(RING8, 1);
		assertEquals("ready", word(0));
		assertTrue(marks().isEmpty());
		// Worn counts as well.
		game.inventory().worn(RING1, 1);
		assertEquals("ready", word(0));
		// Two teleports and one charge: the second needs another ring.
		box("Ring of dueling: Ferox Enclave", "Ring of dueling: Castle Wars");
		assertEquals("ready", word(0));
		assertEquals("in bank", word(1));
		assertEquals(Collections.singletonList("1 x Ring of dueling"), marks());
		assertNotNull("the ring in the bank, not the one on the finger", list.mark(RING8));
		assertNull(list.mark(RING1));
		game.bank();
		assertEquals("missing", word(1));
		assertEquals(TeleportCheck.State.MISSING, state(1));
	}

	@Test
	public void wrongSpellbook()
	{
		box("Varrock Teleport");
		game.inventory(AIR, 3, FIRE, 1, LAW, 1);
		assertEquals("ready", word(0));
		facts.numbers.put(-TeleportCheck.SPELLBOOK, 1);
		game.tick++;
		assertEquals("wrong spellbook", word(0));
		assertEquals(TeleportCheck.State.BLOCKED, state(0));
	}

	@Test
	public void levelTooLow()
	{
		box("Camelot Teleport");
		game.inventory(AIR, 5, LAW, 1);
		game.levels.put(Skill.MAGIC, 44);
		assertEquals("Magic 45", word(0));
		// A boost is enough for a spell.
		game.levels.put(Skill.MAGIC, 45);
		game.tick++;
		assertEquals("ready", word(0));
	}

	@Test
	public void aQuestThatIsNotDone()
	{
		box("Ardougne Teleport");
		game.levels.put(Skill.MAGIC, 60);
		game.inventory(WATER, 2, LAW, 2);
		assertEquals("quest needed", word(0));
		facts.finished.add("PLAGUE_CITY");
		facts.numbers.put(165, 30);
		game.tick++;
		assertEquals("ready", word(0));
	}

	@Test
	public void bankNotYetSeen()
	{
		box("Varrock Teleport");
		game.inventory(AIR, 3, FIRE, 1);
		assertEquals("bank not seen", word(0));
		assertEquals(TeleportCheck.State.UNSEEN, state(0));
		assertTrue("nothing to mark in a bank nobody saw", marks().isEmpty());
		game.bank(AIR, 10);
		assertEquals("missing 1 law rune", word(0));
	}

	@Test
	public void itemTakenOutAndPutBack()
	{
		box("Varrock Teleport");
		game.inventory(AIR, 1).bank(AIR, 100, FIRE, 100, LAW, 100);
		assertEquals("in bank", word(0));
		assertEquals("the amount still to take", Arrays.asList("2 x Air rune", "1 x Fire rune", "1 x Law rune"), marks());
		assertEquals(2, list.mark(AIR).left);
		// Taken out: the marks go at once.
		game.inventory(AIR, 3, FIRE, 1, LAW, 1).bank(AIR, 98, FIRE, 99, LAW, 99);
		assertEquals("ready", word(0));
		assertTrue(marks().isEmpty());
		assertNull(list.mark(LAW));
		// Put back: there again.
		game.inventory(AIR, 3, FIRE, 1).bank(AIR, 98, FIRE, 99, LAW, 100);
		assertEquals("in bank", word(0));
		assertEquals(Collections.singletonList("1 x Law rune"), marks());
	}

	@Test
	public void notedItem()
	{
		box("Ring of dueling: Ferox Enclave");
		game.inventory(RING8 + MadeUp.NOTE, 5).bank();
		assertEquals("a note is no ring", "missing", word(0));
		game.inventory(RING8 + MadeUp.NOTE, 5, RING8, 1);
		assertEquals("ready", word(0));
	}

	@Test
	public void placeholder()
	{
		box("Varrock Teleport");
		game.inventory(AIR, 3, FIRE, 1).bank(LAW + MadeUp.PLACEHOLDER, 0, VARROCK_TABLET + MadeUp.PLACEHOLDER, 0);
		assertEquals("missing 1 law rune", word(0));
		assertNull(list.mark(LAW));
		assertNull(list.mark(LAW + MadeUp.PLACEHOLDER));
	}

	@Test
	public void twoTeleportsBeforeTheNextBank()
	{
		// At the bank of Draynor, stop 2. Then Varrock Teleport to stop 3 and a ring of dueling to stop 4, which has the next bank. Stop 5 is beyond it.
		Route route = BankListTest.made("", "");
		tracker = new Tracker(route);
		tracker.jump(route.firstLine(1));
		here = DRAYNOR_BANK;
		game.inventory(AIR, 3, FIRE, 1, LAW, 1).bank(RING8, 1, RING1, 1, LAW, 50, WATER, 50);
		TeleportItems.Along a = items.along();
		assertEquals("1 of 2 teleports ready", TeleportLines.count(a));
		assertEquals(1, a.open.size());
		assertEquals("Ring of dueling: Ferox Enclave", a.open.get(0).use.name);
		assertEquals("in bank", a.open.get(0).word);
		assertEquals("the Falador Teleport after the next bank is not packed for", Collections.singletonList("1 x Ring of dueling"), marks());
		assertNotNull("one teleport: the ring with one charge will do", list.mark(RING1));
		game.inventory(AIR, 3, FIRE, 1, LAW, 1, RING1, 1).bank(RING8, 1, LAW, 50, WATER, 50);
		assertEquals("2 of 2 teleports ready", TeleportLines.count(items.along()));
		assertTrue(items.along().open.isEmpty());
		assertTrue(marks().isEmpty());
		// Away from a bank nothing is said about packing; the box has the word for the walk of the moment.
		here = FIELD;
		game.tick++;
		assertNull(items.along());
	}

	@Test
	public void theRidesInTheBoxAndTheLaterJourneysShareTheRunes()
	{
		Route route = BankListTest.made("", "");
		tracker = new Tracker(route);
		// The line in the box is the journey to stop 3, and Shortest Path does it with the same spell: counted once.
		tracker.jump(route.firstLine(2));
		here = DRAYNOR_BANK;
		box("Varrock Teleport");
		game.inventory(AIR, 3, FIRE, 1, LAW, 1, RING8, 1).bank();
		assertEquals("ready", word(0));
		assertEquals("2 of 2 teleports ready", TeleportLines.count(items.along()));
		// Shortest Path goes there another way: that is the journey now, and the spell that the route names is not asked for as well.
		box("Lumbridge Teleport");
		game.inventory(AIR, 3, EARTH, 1, LAW, 1, RING8, 1).bank(LAW, 9, FIRE, 9);
		assertEquals("ready", word(0));
		assertEquals("2 of 2 teleports ready", TeleportLines.count(items.along()));
		assertEquals(Collections.emptyList(), marks());
		// Without a way from Shortest Path the route's own teleport stands for the journey.
		rides = Collections.emptyList();
		assertEquals("1 of 2 teleports ready", TeleportLines.count(items.along()));
		assertEquals("Varrock Teleport", items.along().open.get(0).use.name);
		assertEquals(Collections.singletonList("1 x Fire rune"), marks());
		// Two spells in a row, in the box and later: each needs its own law rune.
		tracker.jump(route.firstLine(1));
		box("Varrock Teleport");
		game.inventory(AIR, 6, FIRE, 2, LAW, 1, RING8, 1).bank(LAW, 9);
		assertEquals("ready", word(0));
		assertEquals("2 of 3 teleports ready", TeleportLines.count(items.along()));
		assertEquals(Collections.singletonList("1 x Law rune"), marks());
	}

	@Test
	public void aFairyRingWantsTheStaffInYourHand()
	{
		box("Configure Fairy ring 29495/D L S");
		assertEquals("Fairy ring D L S", rides.get(0).what);
		game.worn(DRAMEN, 1);
		assertEquals("ready", word(0));
		game.worn().inventory(Staff.LUNAR, 1);
		assertEquals("wield staff", word(0));
		game.inventory();
		assertEquals("bank not seen", word(0));
		game.bank(DRAMEN, 1);
		assertEquals("staff in bank", word(0));
		assertEquals(Collections.singletonList("1 x Dramen staff"), marks());
		game.bank();
		assertEquals("no staff", word(0));
		// The lunar staff while Lunar Diplomacy makes it works like a dramen staff (Staff.PARTS).
		game.worn(Staff.PARTS[1], 1);
		assertEquals("ready", word(0));
		game.worn().bank(Staff.PARTS[0], 1);
		assertEquals("staff in bank", word(0));
		assertEquals(Collections.singletonList("1 x Lunar staff - pt1"), marks());
		game.bank();
		// After the elite Lumbridge and Draynor diary no staff is needed.
		facts.numbers.put(-Staff.DIARY_DONE, 1);
		game.tick++;
		assertEquals("ready", word(0));
	}

	/** Stop 3 of the test route by cloak and fairy ring instead of the spell. */
	private static String boarded(String board)
	{
		String text = BankListTest.route("", "");
		String spell = "\"travel\":\"Varrock Teleport\"";
		assertTrue(text.contains(spell));
		return text.replace(spell, board + "\"travel\":\"Fairy ring: CKS\"");
	}

	@Test
	public void theRouteSaysWhichTeleportComesBeforeTheNetwork()
	{
		RouteFile f = RouteFile.parse(GSON, boarded(BOARD));
		RouteFile.Board b = f.stops.get(2).board;
		assertEquals("Ardougne cloak: Monastery", b.teleport);
		assertEquals("Fairy ring", b.net);
		assertEquals("DJP", b.stop);
		assertEquals(52, b.tiles);
		assertEquals(2658, b.at[0]);
		assertEquals("Fairy ring: CKS", f.stops.get(2).travel);
		assertNull("the other stops have none", f.stops.get(3).board);
		assertNull("an older route has none", RouteFile.parse(GSON, BankListTest.route("", "")).stops.get(2).board);
		assertNull("without a teleport it says nothing", RouteFile.parse(GSON, boarded("\"board\":{\"net\":\"Fairy ring\",\"stop\":\"DJP\"},")).stops.get(2).board);
		// The table knows the planner's name and Shortest Path's for it.
		assertEquals(1, DATA.ways("Ardougne cloak: Monastery").size());
		assertEquals(DATA.ways("Ardougne cloak: Monastery"), DATA.ways("Ardougne cloak: Kandarin Monastery"));
	}

	@Test
	public void aTeleportOfYourOwnBeforeTheNetworkIsAskedForToo()
	{
		// At the bank of Draynor, stop 2. Stop 3: by cloak to the monastery, then the fairy ring. Stop 4, with the next bank: a ring of dueling.
		Route route = Route.of(RouteFile.parse(GSON, boarded(BOARD)), TestData.GUIDE);
		tracker = new Tracker(route);
		tracker.jump(route.firstLine(1));
		here = DRAYNOR_BANK;
		facts.numbers.put(-ARDOUGNE_EASY, 1);
		game.inventory().bank(CLOAK1, 1, DRAMEN, 1, RING8, 1);
		TeleportItems.Along a = items.along();
		assertEquals("0 of 3 teleports ready", TeleportLines.count(a));
		assertEquals(Arrays.asList("Ardougne cloak: Monastery", "Fairy ring: CKS", "Ring of dueling: Ferox Enclave"), a.open.stream().map(r -> r.use.name).collect(Collectors.toList()));
		assertEquals(Arrays.asList("in bank", "staff in bank", "in bank"), a.open.stream().map(r -> r.word).collect(Collectors.toList()));
		assertEquals(Arrays.asList("1 x Ardougne cloak 1", "1 x Dramen staff", "1 x Ring of dueling"), marks());
		// Worn or in the bag, the cloak counts either way; the staff in the bag is with you.
		game.worn(CLOAK1, 1).inventory(DRAMEN, 1, RING8, 1).bank();
		assertEquals("3 of 3 teleports ready", TeleportLines.count(items.along()));
		assertTrue(marks().isEmpty());
		game.worn().inventory(CLOAK1, 1, DRAMEN, 1, RING8, 1);
		assertEquals("3 of 3 teleports ready", TeleportLines.count(items.along()));
		// Nobody has the cloak: the staff alone is not the way that the route planned.
		game.inventory(DRAMEN, 1, RING8, 1).bank();
		a = items.along();
		assertEquals("2 of 3 teleports ready", TeleportLines.count(a));
		assertEquals("Ardougne cloak: Monastery", a.open.get(0).use.name);
		assertEquals("missing", a.open.get(0).word);
		assertEquals(TeleportCheck.State.MISSING, a.open.get(0).state);
		// The bank was never opened: nothing is claimed.
		MadeUp unseen = new MadeUp().inventory(DRAMEN, 1, RING8, 1);
		BankList other = new BankList(() -> tracker, unseen.client, BANKS);
		other.start(unseen.bag);
		TeleportItems fresh = new TeleportItems(() -> rides, () -> tracker, () -> here, () -> facts, () -> on, unseen.client, other, DATA);
		assertEquals("bank not seen", fresh.along().open.get(0).word);
		// With the cloak but without the diary it does not take you there.
		facts.numbers.remove(-ARDOUGNE_EASY);
		game.inventory(CLOAK1, 1, DRAMEN, 1, RING8, 1);
		assertEquals("locked", items.along().open.get(0).word);
		facts.numbers.put(-ARDOUGNE_EASY, 1);
		// On the journey itself, without a way from Shortest Path, the route's own way stands: first the cloak, then the ring.
		tracker.jump(route.firstLine(2));
		game.tick++;
		List<TeleportCheck.Result> now = items.results();
		assertEquals(Arrays.asList("Ardougne cloak: Monastery", "Fairy ring: CKS", "Ring of dueling: Ferox Enclave"), now.stream().map(r -> r.use.name).collect(Collectors.toList()));
		assertEquals(Arrays.asList("ready", "wield staff", "ready"), now.stream().map(r -> r.word).collect(Collectors.toList()));
		// What Shortest Path shows is the journey of the moment: the route's own way is not asked for beside it.
		box("Lumbridge Teleport");
		assertEquals(Arrays.asList("Lumbridge Teleport", "Ring of dueling: Ferox Enclave"), items.results().stream().map(r -> r.use.name).collect(Collectors.toList()));
	}

	@Test
	public void whatIsNoTeleportGetsNoWord()
	{
		box("Pay-fare Captain Tobias/Musa Point", "Lumbridge Home Teleport", "Varrock Teleport");
		game.inventory(AIR, 3, FIRE, 1, LAW, 1);
		assertNull("a boat", items.word(rides.get(0)));
		assertNull("it has its waiting time", items.word(rides.get(1)));
		assertEquals("ready", word(2));
		on = false;
		assertNull("switched off", items.word(rides.get(2)));
		assertTrue(list.rows().isEmpty());
		assertNull(items.along());
	}

	@Test
	public void chargesNobodyCanCountAreNotPromisedTwice()
	{
		box("Teleport crystal: Lletya", "Teleport crystal: Lletya");
		game.inventory(6099, 1).bank();
		assertEquals("ready", word(0));
		assertEquals("check charges", word(1));
		assertEquals(TeleportCheck.State.UNSURE, state(1));
	}

	/** A picture of the transport part and of what to take along, with the lines the box uses. */
	private static final int BOOK = 21760;
	private static final int BOOK_OF_THE_DEAD = 25818;
	private static final int JUBILATION = 21768;
	private static final int JUBILATION_IN = 7801;
	private static final int HEARSAY_IN = 6359;
	private static final int BOOK_CHARGES = 6035;
	private static final String LOVAKENGJ = "Kharedst's memoirs: Jewellery of Jubilation (Lovakengj)";
	private static final String SHAYZIEN = "Kharedst's memoirs: History and Hearsay (Shayzien)";

	@Test
	public void theBookSaysHowManyChargesAreLeft()
	{
		facts.numbers.put(-JUBILATION_IN, 1);
		facts.numbers.put(-HEARSAY_IN, 1);
		facts.numbers.put(-BOOK_CHARGES, 40);
		box(LOVAKENGJ, SHAYZIEN);
		game.inventory(BOOK, 1);
		assertEquals("ready", word(0));
		facts.numbers.put(-BOOK_CHARGES, 2);
		game.inventory(BOOK_OF_THE_DEAD, 1);
		assertEquals("the same teleports after A Kingdom Divided", "ready, 2 left", word(0));
		assertEquals("ready, last charge", word(1));
		facts.numbers.put(-BOOK_CHARGES, 1);
		game.inventory(BOOK, 1);
		assertEquals("no charges", word(1));
		game.inventory().bank(BOOK, 1);
		facts.numbers.put(-BOOK_CHARGES, 20);
		game.tick++;
		assertEquals("in bank", word(0));
		assertEquals(Collections.singletonList("1 x Kharedst's memoirs"), marks());
	}

	@Test
	public void aPageHasToGoIntoTheBookFirst()
	{
		box(LOVAKENGJ);
		game.inventory(BOOK, 1).bank(JUBILATION, 1);
		assertEquals("page in bank", word(0));
		assertEquals("marked in the bank", Collections.singletonList("1 x Jewellery of Jubilation"), marks());
		assertNull(items.page());
		game.inventory(BOOK, 1, JUBILATION, 1).bank();
		assertEquals("its own charges come with it", "add the page", word(0));
		assertEquals("Use Jewellery of Jubilation on the book: it opens a new teleport.", items.page());
		facts.numbers.put(-JUBILATION_IN, 1);
		facts.numbers.put(-BOOK_CHARGES, 20);
		game.inventory(BOOK, 1);
		assertEquals("ready", word(0));
		assertNull(items.page());
		facts.numbers.clear();
		game.inventory(BOOK, 1);
		assertEquals("no page yet", word(0));
	}

	@Test
	public void aPageWithoutTheBookNamesTheBookInTheBank()
	{
		game.inventory(JUBILATION, 1).bank(BOOK, 1);
		assertEquals("The page Jewellery of Jubilation goes in Kharedst's memoirs: it is in your bank.", items.page());
		assertEquals(Collections.singletonList("1 x Kharedst's memoirs"), marks());
	}

	@Test
	public void drawsTheBox() throws Exception
	{
		Route route = BankListTest.made("", "");
		tracker = new Tracker(route);
		tracker.jump(route.firstLine(1));
		here = DRAYNOR_BANK;
		box("Lumbridge Teleport", "Pay-fare Captain Tobias/Musa Point", "Camelot Teleport", "Ring of dueling: Castle Wars");
		game.inventory(AIR, 8, EARTH, 1, LAW, 1).bank(LAW, 30, RING8, 1, FIRE, 20);
		PanelComponent panel = new PanelComponent();
		panel.setPreferredSize(new Dimension(240, 0));
		panel.getChildren().add(LineComponent.builder().left("Transport:").leftColor(new Color(230, 200, 120)).build());
		for (int i = 0; i < rides.size(); i++)
		{
			panel.getChildren().add(TeleportLines.ride(i + 1 + ". " + rides.get(i).what, "", items.word(rides.get(i))));
		}
		assertEquals("ready", word(0));
		assertNull(items.word(rides.get(1)));
		assertEquals("in bank", word(2));
		assertEquals("in bank", word(3));
		panel.getChildren().addAll(TeleportLines.along(items.along()));
		// The ring from the bank has charges for the later teleport too; the air runes are used up by then and the bank has none.
		assertEquals("2 of 5 teleports ready", TeleportLines.count(items.along()));
		assertEquals("missing 3 air runes", items.along().open.get(0).word);
		assertEquals(1, items.along().open.size());
		BufferedImage picture = new BufferedImage(260, 230, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = picture.createGraphics();
		g.setColor(new Color(90, 110, 80));
		g.fillRect(0, 0, 260, 230);
		g.translate(10, 10);
		g.setFont(FontManager.getRunescapeFont());
		// Twice, as RuneLite draws a part in the size of the time before.
		panel.render(g);
		g.setColor(new Color(90, 110, 80));
		g.fillRect(-10, -10, 260, 230);
		Dimension d = panel.render(g);
		g.dispose();
		assertTrue(d.height > 80);
		String to = System.getProperty("pictures");
		if (to != null)
		{
			new File(to).mkdirs();
			ImageIO.write(picture, "png", new File(to, "teleport-box.png"));
		}
	}
}
