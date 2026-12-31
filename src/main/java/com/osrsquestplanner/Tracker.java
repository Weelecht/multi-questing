package com.osrsquestplanner;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/** Your place in the route and what is ticked. No RuneLite in here, so it can be tested without the game. */
class Tracker
{
	enum Tick
	{
		OPEN, DONE, SKIPPED
	}

	/** You have arrived when you are this close to the middle of a stop, or to one of its steps. */
	static final int ARRIVED = 20;
	/** Further than this from a shop or an item's place, the player has left it: what was got there is not asked for again. */
	static final int LEFT = 15;
	private static final int UNDO = 100;
	private static final String VERSION = "1";

	final Route route;
	private final Tick[] ticks;
	private int at;
	/** Set when the player goes back: the game would pass a finished line again at once, so wait there for the player. */
	private boolean held;
	private boolean inside;
	/** How far the game's signs reached a tick ago. A sign counts only when it is still there the next tick. */
	private int reach = -1;
	/** How many of the items to pick up were carried when this line came up, or -1. */
	private int before = -1;
	/** Whether the bank was part of that count. */
	private boolean beforeBank;
	/** Pickups further on that the player needs no more: what they are for is there already. */
	private final BitSet spare = new BitSet();
	/** Open things to get that lie in the bank, in the amount needed, as look() last saw it: nothing is bought, marked or signed for them. */
	private final BitSet inBank = new BitSet();
	/** A trip for things that the player has by now, and a journey to a stop where nothing is left to do: passed over, and left unticked. */
	private final BitSet idle = new BitSet();
	private boolean guided;
	private Banks banks;
	/** For each pickup, whether it is needed before the next bank; worked out when asked. */
	private Boolean[] soon;
	/** Whether the route marks its own bank visits. */
	private Boolean marksBanks;
	/** Lines that were passed without the game's own word for it. Quest Helper may bring these back. */
	private final BitSet guessed = new BitSet();
	/** Lines that Quest Helper brought back: what we see ourselves is not enough for these any more. */
	private final BitSet doubted = new BitSet();
	/** Ticked because the game's own numbers showed it: see catchUp. Kept apart from what the player ticked. */
	private final BitSet game = new BitSet();
	/** Ticked by the player, with a button or in the list. Nothing but the player takes these back. */
	private final BitSet hand = new BitSet();
	/** Opened again by the player after the game had them ticked: left alone from then on. */
	private final BitSet reopened = new BitSet();
	/** What the last look at the whole route found: a sign counts when it is there in two looks in a row. */
	private BitSet seenDone = new BitSet();
	private BitSet seenNot = new BitSet();
	/** Quests in which the last look saw such a sign for the first time: the quest list is asked about them once more, at the next look. */
	private Set<String> askAgain = new HashSet<>();
	/** The quests of the route that the plugin has steps for, by the name on their lines. */
	private final Map<String, Guide.Quest> questOf = new LinkedHashMap<>();
	/** The progress number of each of them at the last look. */
	private final Map<String, Integer> numbers = new HashMap<>();
	/** Quests whose number rose, and to what: when it is still that at the next look, the player goes on with that quest. */
	private final Map<String, Integer> rising = new HashMap<>();
	/** For each quest, the number at which the plan last turned for it. It does not turn again without a new number from the game. */
	private final Map<String, Integer> turned = new HashMap<>();
	private final Set<String> doubtSaid = new HashSet<>();
	/** For the lines of achievement diaries: what the game said at the last look, done or open. */
	private final BitSet diaryDone = new BitSet();
	/** Just after signing in the game's numbers still arrive: a number that rises then is not the player going on with that quest. */
	private boolean settling;

	void settling(boolean now)
	{
		settling = now;
	}

	/** Whether a step of the route only gathers something: then what the player carries is something to look at as well, see Gather. */
	boolean gathers()
	{
		if (gathers == null)
		{
			gathers = questOf.values().stream().anyMatch(q -> q.all().stream().anyMatch(Gather::tells));
		}
		return gathers;
	}

	private Boolean gathers;

	/**
	 * The numbers of the game that say something about this route, for the plugin to listen to: a varbit as minus its id, a varp as its
	 * id. diary: the same for the mark of a diary task or, by the name of a tier, of its reward; 0 when it is not known.
	 */
	Set<Integer> numbers(java.util.function.ToIntFunction<String> diary)
	{
		Set<Integer> out = new HashSet<>();
		for (Guide.Quest q : questOf.values())
		{
			out.add(q.varbit != null ? -q.varbit : q.varp != null ? q.varp : 0);
			for (Guide.Step s : q.all())
			{
				for (List<Guide.Test> all : QuestProgress.proofs(s))
				{
					for (Guide.Test t : all == null ? Collections.<Guide.Test>emptyList() : all)
					{
						out.add(t == null ? 0 : t.b != null ? -t.b : t.p != null ? t.p : 0);
					}
				}
				for (Guide.Gathered g : s.gather == null ? Collections.<Guide.Gathered>emptyList() : s.gather)
				{
					for (Guide.Test t : g.when)
					{
						out.add(t == null ? 0 : t.b != null ? -t.b : t.p != null ? t.p : 0);
					}
				}
			}
		}
		for (Line l : route.lines)
		{
			out.add(l.task == null ? 0 : diary.applyAsInt(l.task));
			out.add(l.tier == null ? 0 : diary.applyAsInt(l.tier));
		}
		out.remove(0);
		return out;
	}
	private boolean diaryLooked;
	private int turn;
	/** Where the plan stood before it followed the player to another quest, or -1. It goes back there when that part is over. */
	private int detour = -1;
	private int detourStart;
	private int detourEnd;
	/** What was corrected last, in a few words for the player, or null. */
	private String corrected;
	private Past snapshot;
	/** Pickups that the game itself ticked, because the items were there. Such a line comes back when they are gone again before the player leaves. */
	private final BitSet fetched = new BitSet();
	/** The pickup that fell short a tick ago, or -1. It comes back only when that is still so the next tick. */
	private int fell = -1;
	private final Deque<Past> history = new ArrayDeque<>();

	private static class Past
	{
		private final int at;
		private final Tick[] ticks;
		/** Whose ticks they were, and what the player had opened again. */
		private final BitSet game;
		private final BitSet hand;
		private final BitSet reopened;
		/** Kept by the standing check before it went somewhere else by itself, not before something the player did. */
		private final boolean look;

		private Past(int at, Tick[] ticks, BitSet game, BitSet hand, BitSet reopened, boolean look)
		{
			this.at = at;
			this.ticks = ticks.clone();
			this.game = (BitSet) game.clone();
			this.hand = (BitSet) hand.clone();
			this.reopened = (BitSet) reopened.clone();
			this.look = look;
		}
	}

	Tracker(Route route)
	{
		this.route = route;
		ticks = new Tick[route.lines.size()];
		Arrays.fill(ticks, Tick.OPEN);
		for (Line l : route.lines)
		{
			if (l.kind == Line.Kind.STEP && l.quest != null)
			{
				questOf.putIfAbsent(l.title, l.quest);
			}
		}
	}

	/** The line to do now, or null at the end. */
	Line current()
	{
		return at < ticks.length ? route.lines.get(at) : null;
	}

	/** The open line after this one, or null. */
	Line next()
	{
		int i = at >= ticks.length ? at : todo(at + 1);
		return i < ticks.length ? route.lines.get(i) : null;
	}

	/** The next open lines after the one at this index, at most n. */
	List<Line> ahead(int from, int n)
	{
		List<Line> out = new ArrayList<>();
		for (int i = from < ticks.length ? todo(from + 1) : from; i < ticks.length && out.size() < n; i = todo(i + 1))
		{
			// Not what lies in the bank: no sign stands at its shop, and no journey is planned to it.
			if (!inBank.get(i))
			{
				out.add(route.lines.get(i));
			}
		}
		return out;
	}

	/**
	 * As ahead, but for the plan alone: what comes after this part of a quest, and of each later part only the line where it begins.
	 * The steps inside a part are for Quest Helper to show.
	 */
	List<Line> aheadParts(int n)
	{
		List<Line> out = new ArrayList<>();
		for (int i = at < ticks.length ? todo(route.endOfRun(at)) : at; i < ticks.length && out.size() < n; i = todo(route.endOfRun(i)))
		{
			if (!inBank.get(i))
			{
				out.add(route.lines.get(i));
			}
		}
		return out;
	}

	/**
	 * The one answer to "what is the goal right now", for the box, the path, the list of transport, Quest Helper and what comes next: the
	 * current line. Something to buy or pick up stands in the route before the step it is for, and is passed only when the player has it
	 * or presses Done or Skip. So while it is missing, the goal is the shop or the item's place, and helpers() names no quest.
	 */
	Line goal()
	{
		return current();
	}

	/**
	 * The thing to buy or pick up that comes before everything else, or null: the current line when it is one, and on a journey the first one
	 * that is still open at the stop it leads to, if we know where that is. Then the way leads to the shop or the item, not past it.
	 */
	Line toGetFirst()
	{
		Line l = current();
		if (l == null)
		{
			return null;
		}
		if (l.kind == Line.Kind.PICKUP)
		{
			return ticks[at] == Tick.OPEN ? l : null;
		}
		int after = todo(at + 1);
		Line first = l.kind == Line.Kind.TRAVEL && after < ticks.length ? route.lines.get(after) : null;
		return first != null && first.stop == l.stop && first.kind == Line.Kind.PICKUP && first.spot != null ? first : null;
	}

	/** The first open line after this one that is not something to get, or null: what the player goes on with once they have it. */
	Line after(Line get)
	{
		for (int i = todo(route.lines.indexOf(get) + 1); i < ticks.length; i = todo(i + 1))
		{
			if (route.lines.get(i).kind != Line.Kind.PICKUP)
			{
				return route.lines.get(i);
			}
		}
		return null;
	}

	/**
	 * What the goal is for. A journey is for the first thing to do after it, also when more journeys come first. Every other line is for
	 * itself. Null at the end of the route.
	 */
	Line target()
	{
		int i = targetAt();
		return i < ticks.length ? route.lines.get(i) : null;
	}

	/** The place of target() in the route; past the last line when there is none. */
	int targetAt()
	{
		int i = at;
		while (i < ticks.length && route.lines.get(i).kind == Line.Kind.TRAVEL)
		{
			i = todo(i + 1);
		}
		return i;
	}

	/**
	 * Stands for the part of the plan that the goal belongs to: the line where this part of a quest begins. On the journey to a quest it
	 * is that same line already, so that arriving there begins nothing new. Null when the goal is for something else, such as an item
	 * to get.
	 */
	Line part()
	{
		int i = targetAt();
		return i >= ticks.length || route.lines.get(i).kind != Line.Kind.STEP ? null : route.lines.get(route.startOfRun(i));
	}

	/** The task of a diary that Quest Helper shows and that is to do at this stop, see diary. With the line it was worked out for. */
	private Line led;
	private Line ledFor;

	/**
	 * Once a tick, before helpers(). A line with our own words only, such as a task of a diary, is Quest Helper's to lead only where it
	 * shows that very task, or first another one that is still to do at this same stop. Its helper for a diary shows the first task in
	 * its own order that the game does not mark as done: order has that order, marks what the plan knows of the game's marks.
	 * facts: null where the game cannot be asked. Then, and with marks that know nothing, the task stays ours.
	 */
	void diary(DiaryOrder order, DiaryOrder.Marks marks, Facts facts)
	{
		int from = targetAt();
		Line l = from < ticks.length ? route.lines.get(from) : null;
		ledFor = l;
		led = null;
		String task = l == null || !l.diary || facts == null ? null : marks.task(l);
		String shown = task == null ? null : order.shown(task, t -> marks.done(t, facts));
		for (int i = from; shown != null && i < route.endLine(l.stop); i = todo(i + 1))
		{
			Line x = route.lines.get(i);
			if (x.diary && shown.equals(marks.task(x)))
			{
				led = x;
				return;
			}
		}
	}

	/** The line of the task that Quest Helper shows, when it can lead there: see diary. Null when our own mark leads, and for a quest. */
	Line led()
	{
		return ledFor != null && ledFor == target() ? led : null;
	}

	/**
	 * Quest Helper's names for what the goal is for: the quest, miniquest or diary of the line itself, or of the first thing to do after
	 * a journey, so that Quest Helper is open from the start of the journey. None while something to get or to train comes first: Quest
	 * Helper is asked for the quest once the player has it, so that its arrow and path do not lead past the shop. None either for a line
	 * with our own words only, unless Quest Helper shows that very task (see diary): its arrow would point somewhere else.
	 */
	List<String> helpers()
	{
		Line l = target();
		if (l == null || l.kind != Line.Kind.STEP || (l.step == null && led() == null))
		{
			return Collections.emptyList();
		}
		return l.helpers;
	}

	int position()
	{
		return at;
	}

	Tick tick(int line)
	{
		return ticks[line];
	}

	boolean canUndo()
	{
		return !history.isEmpty();
	}

	int count(Tick t)
	{
		return (int) Arrays.stream(ticks).filter(x -> x == t).count();
	}

	void done()
	{
		leave(Tick.DONE);
	}

	/** Tick everything up to the end of this run of steps in one quest, and go on with what comes after it. */
	void finishRun()
	{
		leaveRun(Tick.DONE);
	}

	/** As finishRun, but the steps stay marked as skipped. */
	void skipRun()
	{
		leaveRun(Tick.SKIPPED);
	}

	private void leaveRun(Tick t)
	{
		if (at >= ticks.length)
		{
			return;
		}
		remember();
		int end = route.endOfRun(at);
		for (int i = at; i < end; i++)
		{
			if (ticks[i] == Tick.OPEN)
			{
				ticks[i] = t;
				hand.set(i);
			}
		}
		go(open(end), false);
		comeBack();
	}

	/** As finishRun, but because Quest Helper has gone on. Not while the player looks back at something. @return whether it moved */
	boolean passRun()
	{
		if (held || at >= ticks.length || route.lines.get(at).kind != Line.Kind.STEP)
		{
			return false;
		}
		// Not the player's own tick: the game may still take it back, see catchUp.
		BitSet own = (BitSet) hand.clone();
		finishRun();
		hand.clear();
		hand.or(own);
		return true;
	}

	/**
	 * The player closed the bank at a bank visit. With everything that they take there in the pack the visit is over, also when they came to
	 * this line by hand, and also when they keep something that the plan would put away.
	 * @return whether it moved
	 */
	boolean leaveBank(Facts facts)
	{
		if (at >= ticks.length || ticks[at] != Tick.OPEN || route.lines.get(at).kind != Line.Kind.BANK || !Needs.of(this, Needs.have(facts), at, null).taken())
		{
			return false;
		}
		remember();
		ticks[at] = Tick.DONE;
		go(open(at + 1), false);
		comeBack();
		return true;
	}

	/** Whether something in these lines is still to do. */
	boolean anyOpen(int from, int to)
	{
		return open(from) < to;
	}

	/**
	 * The player says that the plan is not where they are (Stuck): from now on the game's word goes before their own ticks. What they ticked
	 * and the game shows as not done can open again, what they opened again can be ticked, and nothing waits for them to look back.
	 */
	void trust(Facts facts)
	{
		held = false;
		inside = false;
		reopened.clear();
		turned.clear();
		for (int i = hand.nextSetBit(0); i >= 0; i = hand.nextSetBit(i + 1))
		{
			Line l = route.lines.get(i);
			Guide.Quest q = l.kind == Line.Kind.STEP ? questOf.get(l.title) : null;
			if (q != null && !QuestProgress.finished(q, facts) && (QuestProgress.disproven(q, l.step, facts) || (q.id != null && QuestProgress.number(q, facts) == 0 && facts.untouched(q.id))))
			{
				hand.clear(i);
			}
		}
	}

	/**
	 * To another step because the character is there: sure by the game (Stuck), or the player chose it. Steps of the same quest before it
	 * that are certainly done are ticked; chosen: all of them, by the player's word. Steps of other quests that this passes stay open, and
	 * the plan comes back to them after this part, as when it follows the player.
	 * @return whether it moved
	 */
	boolean move(int line, int certain, boolean chosen)
	{
		if (line < 0 || line >= ticks.length || (line == at && ticks[at] == Tick.OPEN))
		{
			return false;
		}
		remember();
		Line l = route.lines.get(line);
		for (int i = 0; i < line; i++)
		{
			Line x = route.lines.get(i);
			if (x.kind == Line.Kind.STEP && x.title.equals(l.title) && ticks[i] == Tick.OPEN && (chosen || (x.step != null && x.step.n < certain)))
			{
				ticks[i] = Tick.DONE;
				(chosen ? hand : game).set(i);
			}
		}
		if (ticks[line] != Tick.OPEN)
		{
			ticks[line] = Tick.OPEN;
			game.clear(line);
			hand.clear(line);
		}
		int from = at;
		boolean leaves = false;
		for (int i = from; i < line && !leaves; i++)
		{
			leaves = ticks[i] == Tick.OPEN && route.lines.get(i).kind == Line.Kind.STEP;
		}
		if (leaves)
		{
			detour = detour < 0 || detour > from ? from : detour;
			detourStart = line;
			detourEnd = route.endOfRun(line);
		}
		else
		{
			detour = -1;
		}
		go(line, false);
		return true;
	}

	/** The quest of the route whose number rose last while the plugin looked, or null. */
	String moved()
	{
		return moved;
	}

	/** How often that happened. */
	int rises()
	{
		return rises;
	}

	private String moved;
	private int rises;

	/** Whether the quest's number says that this run is probably over. */
	boolean runProbablyOver(Facts facts)
	{
		return at < ticks.length && QuestProgress.probablyOver(route, at, facts);
	}

	static int number(Line l, Facts facts)
	{
		return QuestProgress.number(l.quest, facts);
	}

	void skip()
	{
		leave(Tick.SKIPPED);
	}

	private void leave(Tick t)
	{
		if (at >= ticks.length)
		{
			return;
		}
		remember();
		ticks[at] = t;
		hand.set(at);
		game.clear(at);
		go(open(at + 1), false);
		comeBack();
	}

	/**
	 * One line back, to look at it again. Its tick stays. After the plan followed the player to another quest, it is the way back to
	 * where the plan stood: the quest is not followed again until the game gives it a new number.
	 */
	void back()
	{
		if (detour >= 0 && detour < ticks.length && detour != at)
		{
			remember();
			int to = detour;
			detour = -1;
			go(to, false);
			corrected = null;
			return;
		}
		if (at > 0)
		{
			remember();
			detour = -1;
			go(at - 1, true);
		}
	}

	/**
	 * Turn to the next or previous line in the box, without ticking anything. Forward leaves out what is ticked: nobody has to walk
	 * through what is done to come to what is next. Back shows every line.
	 */
	void page(boolean forward)
	{
		int next = forward ? open(at + 1) : at - 1;
		jump(forward && next >= ticks.length ? at + 1 : next);
	}

	/** By quest: every step before this one is done, by Quest Helper's own conditions. See Behind. */
	private Map<String, Integer> behind = Collections.emptyMap();

	void behind(Map<String, Integer> behind)
	{
		this.behind = behind;
	}

	Collection<Guide.Quest> quests()
	{
		return questOf.values();
	}

	/** Whether this step lies before the place in its quest that Behind is certain of. The part that Quest Helper guides now is left to advance. */
	private boolean passed(int line, Guide.Quest q, Facts facts)
	{
		Line l = route.lines.get(line);
		if (l.step == null || l.step.n >= behind.getOrDefault(q.name, 0) || QuestProgress.disproven(q, l.step, facts))
		{
			return false;
		}
		return !(guided && at < ticks.length && route.lines.get(at).kind == Line.Kind.STEP && line >= route.startOfRun(at) && line < route.endOfRun(at));
	}

	/** Whether the player turned to one step inside a part of a quest, and not just to that part. */
	boolean inside()
	{
		return inside;
	}

	void jump(int line)
	{
		if (line >= 0 && line < ticks.length && line != at)
		{
			remember();
			int start = route.startOfRun(line);
			boolean step = line > start || (at < ticks.length && route.startOfRun(at) == start);
			detour = -1;
			go(line, true);
			inside = step;
		}
	}

	/** Tick a line in the list, or take its tick away. */
	void toggle(int line)
	{
		if (line < 0 || line >= ticks.length)
		{
			return;
		}
		remember();
		boolean open = ticks[line] == Tick.OPEN;
		ticks[line] = open ? Tick.DONE : Tick.OPEN;
		// The player's own word: the game's ticks stay away from this line from now on.
		hand.set(line, open);
		reopened.set(line, !open && game.get(line));
		game.clear(line);
		if (line == at)
		{
			go(open ? open(at + 1) : at, !open);
		}
	}

	/**
	 * Take back the last thing the player did, or the last time the plan went somewhere else by itself. What the game has shown to be
	 * done since then stays ticked: that is no choice of anybody (Mark as not done opens such a line). After taking back that the plan
	 * went back, the lines it had opened are the player's own ticks, so it does not open them a second time.
	 */
	void undo()
	{
		Past p = history.pollLast();
		if (p != null)
		{
			BitSet since = (BitSet) game.clone();
			since.andNot(p.game);
			Tick[] now = ticks.clone();
			System.arraycopy(p.ticks, 0, ticks, 0, ticks.length);
			game.clear();
			game.or(p.game);
			hand.clear();
			hand.or(p.hand);
			reopened.clear();
			reopened.or(p.reopened);
			for (int i = since.nextSetBit(0); i >= 0; i = since.nextSetBit(i + 1))
			{
				if (i < now.length && now[i] == Tick.DONE)
				{
					ticks[i] = Tick.DONE;
					game.set(i);
					hand.clear(i);
				}
			}
			for (int i = 0; p.look && i < ticks.length; i++)
			{
				if (ticks[i] == Tick.DONE && now[i] == Tick.OPEN && !game.get(i))
				{
					hand.set(i);
				}
			}
			detour = -1;
			corrected = null;
			go(p.at, true);
		}
	}

	private void remember()
	{
		history.addLast(new Past(at, ticks, game, hand, reopened, false));
		if (history.size() > UNDO)
		{
			history.removeFirst();
		}
	}

	private int open(int from)
	{
		int i = from;
		while (i < ticks.length && ticks[i] != Tick.OPEN)
		{
			i++;
		}
		return i;
	}

	/** As open, but without what the player has already. */
	int todo(int from)
	{
		int i = open(from);
		while (i < ticks.length && spare.get(i))
		{
			i = open(i + 1);
		}
		return i;
	}

	/** Whether Quest Helper guides the quests it has. Then what a quest hands out at its own stop is not fetched first: see Route.findHandedOut. */
	void guided(boolean guided)
	{
		this.guided = guided;
	}

	/** Where the banks are, to know at which stops the route passes one. Without them only the route's own marks count. */
	void banks(Banks banks)
	{
		if (this.banks != banks)
		{
			this.banks = banks;
			soon = null;
		}
	}

	/** Whether the route passes a bank at this stop: its own mark, or in a route without any mark a bank close to the stop. */
	boolean bankAt(int stop)
	{
		if (marksBanks == null)
		{
			marksBanks = route.file.stops.stream().anyMatch(s -> s.bank);
		}
		RouteFile.Stop s = route.file.stops.get(stop);
		return marksBanks ? s.bank : banks != null && banks.near(s.spot(), BankStretch.NEAR);
	}

	/** On the journey to the stop of this pickup, and the route passes a bank there: what lies in the bank is taken out on arrival. */
	boolean bankOnTheWay(Line get)
	{
		Line l = current();
		return l != null && get != null && l.kind == Line.Kind.TRAVEL && l.stop == get.stop && bankAt(get.stop);
	}

	/**
	 * Whether what this pickup gets is needed before the route next passes a bank. The first step that asks for it, or the first thing
	 * made from it, says when: at the pickup's own stop, or before the next stop with a bank. When the plugin knows of nobody who asks,
	 * a step at the pickup's own stop counts, since a pickup stands before the step it is for. If it is not needed, it may lie in the
	 * bank: the route passes one before it is used.
	 */
	boolean neededBeforeBank(int line)
	{
		if (line < 0 || line >= ticks.length || route.lines.get(line).kind != Line.Kind.PICKUP)
		{
			return true;
		}
		if (soon == null)
		{
			soon = new Boolean[ticks.length];
		}
		if (soon[line] == null)
		{
			soon[line] = asked(line);
		}
		return soon[line];
	}

	private boolean asked(int line)
	{
		Line p = route.lines.get(line);
		int end = BankStretch.of(route, line, banks).end;
		// The pickup stands before the step it is for: without knowing better, a step at its own stop needs it.
		boolean ownStep = false;
		for (int i = line + 1; i < ticks.length; i++)
		{
			Line l = route.lines.get(i);
			boolean own = l.stop == p.stop;
			if (l.kind == Line.Kind.PICKUP)
			{
				// Made from it, here or on the way.
				if (l.uses.stream().anyMatch(u -> !u.tool && (u.name.equalsIgnoreCase(p.item) || overlap(u.ids, p.ids))) || p.parts.stream().anyMatch(x -> overlap(x.ids, l.ids)))
				{
					return own || i <= end;
				}
				if (!own && (l.item.equalsIgnoreCase(p.item) || overlap(l.ids, p.ids)))
				{
					// The route gets it again before anybody asks: what this one was for is not known.
					break;
				}
				continue;
			}
			if (l.kind != Line.Kind.STEP)
			{
				continue;
			}
			RouteFile.Stop stop = route.file.stops.get(l.stop);
			boolean trip = l.visit >= 0 && l.visit < stop.visits.size() && "prep".equals(stop.visits.get(l.visit).kind);
			ownStep |= own && !trip;
			for (Guide.Item item : l.step == null || l.step.items == null ? java.util.Collections.<Guide.Item>emptyList() : l.step.items)
			{
				if (!item.here && (p.item.equalsIgnoreCase(item.name) || (item.ids != null && overlap(item.ids, p.ids))))
				{
					// The first step that asks for it says when it is needed.
					return own || i <= end;
				}
			}
		}
		return ownStep;
	}

	/**
	 * The one place to say "the plan now stands at this line", for whoever keeps it in step with the game's own quest progress and with
	 * Quest Helper. Nothing is ticked by it, and Undo takes it back.
	 */
	void standAt(int line)
	{
		if (line >= 0 && line <= ticks.length && line != at)
		{
			remember();
			go(line, false);
		}
	}

	/** Once a game tick: what is needless with what the player has and has done now. It comes back when that changes. */
	void look(Facts facts)
	{
		spare.clear();
		inBank.clear();
		idle.clear();
		boolean far = farFromBanks(facts);
		Made made = made(facts);
		for (int i = 0; i < ticks.length; i++)
		{
			Line l = route.lines.get(i);
			boolean banked = l.banked(facts);
			inBank.set(i, banked && ticks[i] == Tick.OPEN);
			// A step that the game shows to be behind you, wherever it stands in the route: when a quest is finished, all its lines are
			// closed at once, and nothing of it comes up as what is next.
			// In the bank is not enough: then the line stays, and says to take it out.
			// Nor is it asked for when the route passes a bank before it is used: it is taken out there.
			// With no bank within reach it cannot be taken out now, and it is not bought again either: the look ahead keeps saying it.
			// Nor a step whose product is there already, or what was to get for it: see Made.
			if (l.got(facts) || (banked && (far || !neededBeforeBank(i))) || (guided && l.inQuest) || (l.kind == Line.Kind.STEP && stepProven(l, facts)) || made.proven(l) || made.needless(l))
			{
				spare.set(i);
			}
		}
		// A trip for things that the player has by now, and the journey to a stop where nothing is left to do or to get: nobody is sent
		// there. They stay unticked, and come back when what the player has changes.
		for (int i = 0; i < ticks.length; i++)
		{
			Line l = route.lines.get(i);
			if (ticks[i] == Tick.OPEN && !spare.get(i) && !(i == at && held) && idleNow(i, facts))
			{
				spare.set(i);
				idle.set(i);
			}
		}
	}

	/**
	 * Whether nothing is left to do at this line with what the player has now: it is ticked, it is a thing to get that they have, with
	 * them or in the bank, it is a trip for such things only, or it is a step that the game shows to be done.
	 */
	private boolean had(int i, Facts facts)
	{
		if (ticks[i] != Tick.OPEN)
		{
			return true;
		}
		Line l = route.lines.get(i);
		if (l.kind == Line.Kind.PICKUP)
		{
			return l.got(facts) || l.banked(facts) || (guided && l.inQuest);
		}
		if (l.kind != Line.Kind.STEP)
		{
			return false;
		}
		if (l.trip == null)
		{
			return stepProven(l, facts);
		}
		for (int x : l.trip)
		{
			if (!had(x, facts))
			{
				return false;
			}
		}
		return l.trip.length > 0;
	}

	/**
	 * A trip for things that the player has, or a journey to a stop where the only things left are such trips and things that lie in the
	 * bank. Not what the game proves to be done, as a journey to a stop where every step is behind the player: that is ticked, as before.
	 */
	private boolean idleNow(int i, Facts facts)
	{
		Line l = route.lines.get(i);
		return l.kind == Line.Kind.TRAVEL ? forNothing(i, facts) && !stepsProven(l.stop, facts) : l.trip != null && had(i, facts) && !tripOver(l);
	}

	/** A journey to a stop where nothing is left to do or to get. Not one that is the only line of its stop: that leads on. */
	private boolean forNothing(int travel, Facts facts)
	{
		int stop = route.lines.get(travel).stop;
		boolean others = false;
		for (int i = route.firstLine(stop); i < route.endLine(stop); i++)
		{
			if (i == travel)
			{
				continue;
			}
			others = true;
			if (!had(i, facts))
			{
				return false;
			}
		}
		return others;
	}

	/** No bank is within reach of the player, as far as the plugin knows where the banks are: what lies in one cannot be taken out here. */
	private boolean farFromBanks(Facts facts)
	{
		Spot here = facts.here();
		return banks != null && banks.size() > 0 && here != null && banks.nearest(here) == null;
	}

	/** An open thing to get that lies in the bank in the amount needed, as the last look saw it: it is taken out, never got again. */
	boolean inBank(int line)
	{
		return inBank.get(line);
	}

	/** A trip or a journey that is passed over because the player has what it is for: see look. */
	boolean idle(int line)
	{
		return idle.get(line);
	}

	/** Whether Quest Helper gets this line's item in the quest, so that it is not fetched or bought first. */
	boolean inQuest(int line)
	{
		return guided && route.lines.get(line).inQuest;
	}

	/** Whether the current line is something that Quest Helper gets in the quest: then there is nothing to do at it. */
	boolean leftToQuestHelper()
	{
		return at < ticks.length && guided && route.lines.get(at).inQuest && ticks[at] == Tick.OPEN;
	}

	/** Everything still to get at the stop of the current line. */
	List<Line> toGet()
	{
		List<Line> out = new ArrayList<>();
		for (int i = at < ticks.length ? route.firstLine(route.lines.get(at).stop) : at; i < ticks.length && route.lines.get(i).stop == route.lines.get(at).stop; i++)
		{
			// Not what lies in the bank: it is not marked at its shop or on the ground.
			if (route.lines.get(i).kind == Line.Kind.PICKUP && ticks[i] == Tick.OPEN && !spare.get(i) && !inBank.get(i))
			{
				out.add(route.lines.get(i));
			}
		}
		return out;
	}

	private void go(int line, boolean hold)
	{
		at = line;
		held = hold;
		inside = false;
		reach = -1;
		before = -1;
	}

	/**
	 * Once a game tick: pass every line, from the current one on, that the game shows to be done. A line that it cannot show stops this:
	 * only the player knows. Every sign has to be there two ticks in a row.
	 * @return whether the place in the route changed
	 */
	boolean advance(Facts facts)
	{
		return advance(facts, -1, false);
	}

	/**
	 * theirs: the line that Quest Helper is at for certain, or -1. Every line before it is done.
	 * seen: whether we saw the player do what the current line asks for
	 */
	boolean advance(Facts facts, int theirs, boolean seen)
	{
		if (at >= ticks.length)
		{
			return false;
		}
		int back = held ? -1 : fallen(facts);
		if (back >= 0 && back == fell)
		{
			// Dropped, sold back or banked before leaving: it is to get again.
			remember();
			ticks[back] = Tick.OPEN;
			fetched.clear(back);
			fell = -1;
			go(back, false);
			return true;
		}
		fell = back;
		Line now = route.lines.get(at);
		if (!held && leftToQuestHelper() && todo(at + 1) < ticks.length)
		{
			// It stays unticked, like something that the player has already.
			remember();
			go(todo(at + 1), false);
			return true;
		}
		if (!held && now.kind == Line.Kind.PICKUP && ticks[at] == Tick.OPEN && now.banked(facts) && (farFromBanks(facts) || !neededBeforeBank(at)) && todo(at + 1) < ticks.length)
		{
			// It lies in the bank and the route passes a bank before it is used: not asked for now, and left unticked. The same with
			// no bank within reach: the player is never kept at a line that has no way to go.
			remember();
			go(todo(at + 1), false);
			return true;
		}
		if (!held && ticks[at] == Tick.OPEN && idle.get(at) && idleNow(at, facts) && todo(at + 1) < ticks.length)
		{
			// A trip for things that the player has by now, or the journey to it: not asked for, and left unticked.
			remember();
			go(todo(at + 1), false);
			return true;
		}
		boolean picked = false;
		if (now.step != null && now.step.take.length > 0)
		{
			int carried = facts.carried(now.step.take);
			picked = before >= 0 && carried > before;
			before = before < 0 ? carried : Math.min(before, carried);
		}
		if (now.kind == Line.Kind.PICKUP && now.stock > 0 && now.has().length > 0)
		{
			// Got here, also when we do not know what else there is, such as a bank that was not opened yet.
			int owned = facts.owned(now.has());
			if (beforeBank != facts.bankSeen())
			{
				before = -1;
				beforeBank = facts.bankSeen();
			}
			picked = before >= 0 && owned >= before + now.quantity;
			before = before < 0 ? owned : Math.min(before, owned);
		}
		boolean did = picked || (seen && !doubted.get(at));
		if (held)
		{
			// Free again as soon as the line is really open, so that finishing it a second time counts.
			held = ticks[at] != Tick.OPEN || proven(now, facts) || did || theirs > at;
			return false;
		}
		// A later step of this part of the quest that the game shows to be done: the steps before it are behind you too, also those
		// that have no number of their own.
		int through = at;
		for (int i = now.kind == Line.Kind.STEP ? route.endOfRun(at) - 1 : at; i > at; i--)
		{
			if (ticks[i] == Tick.OPEN && stepProven(route.lines.get(i), facts))
			{
				through = i;
				break;
			}
		}
		int end = at;
		while (end < ticks.length && (ticks[end] != Tick.OPEN || (end == at && did) || end < theirs || end < through || proven(route.lines.get(end), facts)))
		{
			end++;
		}
		int sure = Math.min(end, reach);
		if (sure <= at)
		{
			reach = end;
			return false;
		}
		remember();
		for (int i = at; i < sure; i++)
		{
			if (ticks[i] == Tick.OPEN)
			{
				ticks[i] = Tick.DONE;
				guessed.set(i, !proven(route.lines.get(i), facts));
				game.set(i, i < through || !guessed.get(i)); // before a later step that the game proves: proven as well
				fetched.set(i, route.lines.get(i).kind == Line.Kind.PICKUP);
			}
		}
		go(sure, false);
		reach = end;
		comeBack();
		return true;
	}

	/**
	 * A pickup right before the current line that the game ticked, and of which the player has too few again while they still stand where it
	 * was got. Not when the step that comes next is at that same place: it may have used the item up. Not after Done or Skip.
	 * @return its line, or -1
	 */
	/** Whether a later pickup of the same stop, up to the line in the box, is made from this one. */
	private boolean usedToMake(int line)
	{
		Line l = route.lines.get(line);
		for (int i = line + 1; i <= at && i < ticks.length && route.lines.get(i).stop == l.stop; i++)
		{
			for (Line.Use u : route.lines.get(i).uses)
			{
				if (!u.tool && (u.name.equalsIgnoreCase(l.item) || overlap(u.ids, l.ids)))
				{
					return true;
				}
			}
		}
		return false;
	}

	private static boolean overlap(int[] a, int[] b)
	{
		for (int x : a)
		{
			for (int y : b)
			{
				if (x == y)
				{
					return true;
				}
			}
		}
		return false;
	}

	private int fallen(Facts facts)
	{
		Spot here = facts.here();
		Line now = route.lines.get(at);
		if (now.kind == Line.Kind.BANK)
		{
			// At a bank visit things are put away, as the plan says: that is not lost.
			return -1;
		}
		int found = -1;
		for (int i = at - 1; here != null && i >= 0 && route.lines.get(i).kind == Line.Kind.PICKUP; i--)
		{
			Line l = route.lines.get(i);
			if (!fetched.get(i))
			{
				continue;
			}
			if (ticks[i] != Tick.DONE || l.spot == null || l.spot.distance(here) > LEFT)
			{
				fetched.clear(i);
				continue;
			}
			// What goes into something that is made right after it is used up there, not lost.
			boolean usedHere = (now.kind == Line.Kind.STEP && (now.spot == null || now.spot.distance(l.spot) <= ARRIVED)) || usedToMake(i);
			// Only what is carried counts here: the line may have been passed without knowing the bank. Put in the bank and still owned
			// is not lost, unless it is needed before the route passes a bank again.
			boolean kept = l.has().length > 0 && facts.owned(l.has()) >= Math.max(l.stock, l.toCarry()) && !neededBeforeBank(i);
			if (!usedHere && !kept && !l.made(facts) && facts.carried(l.has()) < l.toCarry())
			{
				found = i;
			}
		}
		return found;
	}

	/**
	 * Quest Helper is at a line that was ticked too soon, or that has to be done again, such as after leaving a cave: go back to it. Not when
	 * the player ticked it, looks at something else, or the game itself says that it is done.
	 * @return whether it moved
	 */
	boolean putBack(int line, Facts facts)
	{
		if (held || line < 0 || line >= at || !guessed.get(line) || ticks[line] != Tick.DONE || open(line) < at || proven(route.lines.get(line), facts))
		{
			return false;
		}
		remember();
		ticks[line] = Tick.OPEN;
		guessed.clear(line);
		doubted.set(line);
		go(line, false);
		return true;
	}

	/** Whether the game shows that this line is behind you. */
	boolean proven(Line l, Facts facts)
	{
		switch (l.kind)
		{
			case TRAVEL:
				return near(l, facts.here()) || stepsProven(l.stop, facts) || wentOn(l, facts);
			case PICKUP:
				// Also when it went into something that is made already: see Made.
				return (l.stock > 0 ? l.got(facts) : l.has().length > 0 && facts.carried(l.has()) >= l.quantity) || made(facts).needless(l);
			case TRAIN:
				return l.level > 0 && facts.level(l.skill) >= l.level;
			case BANK:
				// Everything that the bank has for the lines up to the next visit is with the player: see Needs.
				return Needs.of(this, Needs.have(facts), route.lines.indexOf(l), null).done();
			default:
				// A step that makes something is behind the player when the thing is there. That proves this step alone.
				return stepProven(l, facts) || tripOver(l) || made(facts).proven(l);
		}
	}

	/** A trip that the planner put in to get things is over when each of those things is ticked as got. */
	private boolean tripOver(Line l)
	{
		if (l.trip == null || l.trip.length == 0)
		{
			return false;
		}
		for (int x : l.trip)
		{
			if (ticks[x] != Tick.DONE)
			{
				return false;
			}
		}
		return true;
	}

	private Made made(Facts facts)
	{
		return Made.of(route, Needs.have(facts));
	}

	private static boolean stepProven(Line l, Facts facts)
	{
		return QuestProgress.stepProven(l, facts);
	}

	private boolean near(Line l, Spot here)
	{
		if (here == null)
		{
			return false;
		}
		for (int i = route.firstLine(l.stop); i < route.endLine(l.stop); i++)
		{
			Spot s = route.lines.get(i).spot;
			if (s != null && s.distance(here) <= ARRIVED)
			{
				return true;
			}
		}
		return false;
	}

	/** A journey with nothing else left at its stop and another journey right after it is over when that one is: the player went straight on. */
	private boolean wentOn(Line l, Facts facts)
	{
		int end = route.endLine(l.stop);
		for (int i = route.firstLine(l.stop); i < end; i++)
		{
			if (route.lines.get(i) != l && ticks[i] == Tick.OPEN && !spare.get(i))
			{
				return false;
			}
		}
		return end < ticks.length && route.lines.get(end).kind == Line.Kind.TRAVEL && proven(route.lines.get(end), facts);
	}

	/** Travelling to a stop where everything is done already has no use. */
	private boolean stepsProven(int stop, Facts facts)
	{
		boolean any = false;
		Made made = made(facts);
		for (int i = route.firstLine(stop); i < route.endLine(stop); i++)
		{
			Line l = route.lines.get(i);
			if (l.kind == Line.Kind.TRAVEL)
			{
				continue;
			}
			if (l.kind == Line.Kind.TRAIN || (ticks[i] == Tick.OPEN && !(l.kind == Line.Kind.PICKUP ? l.got(facts) || made.needless(l) : l.kind == Line.Kind.BANK ? proven(l, facts) : stepProven(l, facts) || made.proven(l))))
			{
				return false;
			}
			any = true;
		}
		return any;
	}

	/**
	 * Keep the ticks of an older route: a step or a training with the same name stays ticked. You start at the first line that is not.
	 * A journey or a pickup is named after its place only, and a new route can go to the same place for something else. So those are only
	 * kept in the same route, and at a stop where all steps are behind you.
	 */
	void takeOver(Tracker old)
	{
		boolean same = route.lines.size() == old.route.lines.size() && IntStream.range(0, ticks.length).allMatch(i -> route.lines.get(i).key.equals(old.route.lines.get(i).key));
		Map<String, Tick> known = new HashMap<>();
		Set<String> theirs = new HashSet<>();
		for (int i = 0; i < old.ticks.length; i++)
		{
			if (old.ticks[i] != Tick.OPEN)
			{
				known.put(old.route.lines.get(i).key, old.ticks[i]);
			}
			if (old.byGame(i))
			{
				theirs.add(old.route.lines.get(i).key);
			}
		}
		for (int i = 0; i < ticks.length; i++)
		{
			if (same || lasting(route.lines.get(i)))
			{
				ticks[i] = known.getOrDefault(route.lines.get(i).key, ticks[i]);
			}
		}
		for (int s = 0; s < route.stops(); s++)
		{
			int from = route.firstLine(s);
			int to = route.endLine(s);
			if (IntStream.range(from, to).anyMatch(i -> lasting(route.lines.get(i))) && IntStream.range(from, to).allMatch(i -> !lasting(route.lines.get(i)) || ticks[i] != Tick.OPEN))
			{
				for (int i = from; i < to; i++)
				{
					ticks[i] = known.getOrDefault(route.lines.get(i).key, ticks[i]);
				}
			}
		}
		for (int i = 0; i < ticks.length; i++)
		{
			// What the game showed stays the game's; every other tick that is kept counts as the player's own.
			game.set(i, ticks[i] == Tick.DONE && theirs.contains(route.lines.get(i).key));
			hand.set(i, ticks[i] == Tick.DONE && !game.get(i));
		}
		go(open(0), false);
	}

	/** Once done it is done, wherever it stands in a route. */
	private static boolean lasting(Line l)
	{
		return l.kind == Line.Kind.STEP || l.kind == Line.Kind.TRAIN;
	}

	/** Whether this line was ticked by the game's own numbers, and not by the player. */
	boolean byGame(int line)
	{
		return ticks[line] == Tick.DONE && game.get(line);
	}

	/** Whether the player ticked this line. */
	boolean byHand(int line)
	{
		return ticks[line] == Tick.DONE && hand.get(line);
	}

	/** For a line of an achievement diary, once the game was looked at: whether it marks the task as done. Null for every other line. */
	Boolean diary(int line)
	{
		return diaryLooked && route.lines.get(line).task != null ? diaryDone.get(line) : null;
	}

	/** For the side panel: that the plan follows the game, or what was corrected last. */
	String sync()
	{
		return corrected == null ? IN_STEP : corrected;
	}

	/** Whether the last look left a sign that has to be seen once more before it counts: then look again at the next tick. */
	boolean waiting()
	{
		return !seenDone.isEmpty() || !seenNot.isEmpty() || !rising.isEmpty() || !askAgain.isEmpty();
	}

	/** After signing in, hopping or changing the account: what was seen before says nothing about now. */
	void lookAfresh()
	{
		seenDone = new BitSet();
		seenNot = new BitSet();
		askAgain = new HashSet<>();
		numbers.clear();
		rising.clear();
	}

	static final String IN_STEP = "In step with the game";

	/** What a look at the whole route changed. */
	static class Look
	{
		/** Lines that the game showed to be done, and lines that have no use any more because of that. */
		int ticked;
		/** Lines that were passed on a guess and that the game shows as not done: open again. */
		int reopened;
		/** Lines that the player ticked and that the game shows as not done. They stay as the player left them. */
		int doubtful;
		/** The quest that the plan went to because the player goes on with it, or null. */
		String followed;
		/** Where the plan stood before and after. */
		int from;
		int to;
		/** For the player and the log: what was corrected and why, or null when nothing was. */
		String words;

		boolean changed()
		{
			return ticked > 0 || reopened > 0 || followed != null || from != to;
		}
	}

	/**
	 * The standing check that keeps the plan in step with the game. It looks at every line of the route, not only at the current one:
	 * a step that the quest's numbers show to be over is ticked, every line of a finished quest closes, training for a level that is
	 * reached is ticked, and so is what has no use any more: things to get for quests whose steps are all closed, and journeys to stops
	 * where nothing is open. A line that was passed on a guess opens again when the game lists its quest as not started. When the number
	 * of another quest of the route rises, the player goes on with that quest: the plan goes to its first open step, leaves what it skips
	 * open, and comes back when that part is over.
	 *
	 * Every sign has to be there in two looks in a row. Nothing that the player ticked or opened is changed, and for each quest the plan
	 * turns once only until the game gives a new number.
	 * all: ask the quest list about every quest, as after signing in or loading a route; otherwise only about quests whose number changed,
	 * the current one, and one more in turn. move: the place in the route may change; without it lines are only ticked.
	 */
	Look catchUp(Facts facts, boolean all, boolean move)
	{
		Look look = new Look();
		look.from = at;
		Line current = current();
		String here = current == null ? null : current.title;
		String asked = route.quests.isEmpty() ? null : route.quests.get(Math.floorMod(turn++, route.quests.size()));
		// Quests whose number rose at the last look and is still the same: the player goes on with them.
		Map<String, Integer> stable = new HashMap<>();
		for (Iterator<Map.Entry<String, Integer>> it = rising.entrySet().iterator(); it.hasNext(); )
		{
			Map.Entry<String, Integer> e = it.next();
			if (!all && QuestProgress.number(questOf.get(e.getKey()), facts) == e.getValue())
			{
				stable.put(e.getKey(), e.getValue());
			}
			it.remove();
		}
		Set<String> changed = new HashSet<>();
		for (Map.Entry<String, Guide.Quest> e : questOf.entrySet())
		{
			int n = QuestProgress.number(e.getValue(), facts);
			Integer old = numbers.put(e.getKey(), n);
			if (old != null && old != n)
			{
				changed.add(e.getKey());
				turned.remove(e.getKey());
				if (n > old && !all && !settling)
				{
					rising.put(e.getKey(), n);
					moved = e.getKey();
					rises++;
				}
			}
		}
		BitSet done = new BitSet();
		BitSet not = new BitSet();
		Set<String> again = askAgain;
		askAgain = new HashSet<>();
		Map<String, Boolean> finished = new HashMap<>();
		Map<String, Boolean> untouched = new HashMap<>();
		for (int i = 0; i < ticks.length; i++)
		{
			Line l = route.lines.get(i);
			if (l.kind == Line.Kind.TRAIN)
			{
				done.set(i, ticks[i] == Tick.OPEN && !reopened.get(i) && l.level > 0 && facts.level(l.skill) >= l.level);
				continue;
			}
			if (l.kind == Line.Kind.STEP && l.task != null)
			{
				// A diary task: the game's own mark for it is exact, both ways.
				boolean mark = QuestProgress.taskDone(l, facts);
				diaryDone.set(i, mark);
				done.set(i, mark && ticks[i] == Tick.OPEN && !reopened.get(i) && !(i == at && held));
				not.set(i, !mark && ticks[i] == Tick.DONE && !game.get(i));
				continue;
			}
			Guide.Quest q = l.kind == Line.Kind.STEP ? questOf.get(l.title) : null;
			if (q == null)
			{
				continue;
			}
			boolean ask = q.id != null && (all || changed.contains(l.title) || l.title.equals(here) || l.title.equals(asked) || again.contains(l.title));
			if (ticks[i] == Tick.OPEN)
			{
				done.set(i, !reopened.get(i) && !(i == at && held)
					&& (QuestProgress.shown(q, l.step, facts) || passed(i, q, facts) || (ask && finished.computeIfAbsent(q.id, facts::finished))));
			}
			else if (ticks[i] == Tick.DONE && !game.get(i))
			{
				// Not done after all: the quest is listed as not started, or the step has a number of its own that the game has not reached.
				not.set(i, (ask && QuestProgress.number(q, facts) == 0 && untouched.computeIfAbsent(q.id, facts::untouched))
					|| (QuestProgress.disproven(q, l.step, facts) && !(q.id != null && finished.computeIfAbsent(q.id, facts::finished))));
			}
			if ((done.get(i) && !seenDone.get(i)) || (not.get(i) && !seenNot.get(i)))
			{
				askAgain.add(l.title);
			}
		}
		diaryLooked = true;
		BitSet sure = (BitSet) done.clone();
		sure.and(seenDone);
		seenDone = done;
		BitSet back = (BitSet) not.clone();
		back.and(seenNot);
		seenNot = not;
		for (int i = sure.nextSetBit(0); i >= 0; i = sure.nextSetBit(i + 1))
		{
			ticks[i] = Tick.DONE;
			game.set(i);
			look.ticked++;
		}
		int first = -1;
		String doubt = null;
		for (int i = back.nextSetBit(0); i >= 0; i = back.nextSetBit(i + 1))
		{
			if (hand.get(i))
			{
				look.doubtful++;
				doubt = route.lines.get(i).title;
				continue;
			}
			touch();
			ticks[i] = Tick.OPEN;
			guessed.clear(i);
			look.reopened++;
			first = first < 0 ? i : first;
		}
		look.ticked += needless(facts);
		String words = null;
		if (move && !held)
		{
			String title = first < 0 ? null : route.lines.get(first).title;
			if (first >= 0 && first < at && !Integer.valueOf(0).equals(turned.get(title)))
			{
				touch();
				turned.put(title, 0);
				detour = -1;
				go(first, false);
				words = "Went back: the game does not show " + title + " as done.";
			}
			else if (at < ticks.length && ticks[at] != Tick.OPEN)
			{
				Line left = route.lines.get(at);
				int end = route.endOfRun(at);
				int next = todo(at);
				Guide.Step last = next > 0 && next <= ticks.length ? route.lines.get(next - 1).step : null;
				boolean goesOn = left.kind == Line.Kind.STEP && next < end && last != null;
				// The player went on with this very quest past the place where the plan leaves it, and the game shows steps of a later part
				// as done: stay with them. Back, or the end of that part, leads to where the plan itself goes on.
				boolean past = false;
				for (int i = left.kind == Line.Kind.STEP && stable.containsKey(left.title) ? sure.nextSetBit(end) : -1; i >= 0 && !past; i = sure.nextSetBit(i + 1))
				{
					past = route.lines.get(i).title.equals(left.title);
				}
				int on = past ? firstOpen(left.title) : -1;
				go(next, false);
				if (on > next)
				{
					touch();
					turned.put(left.title, stable.get(left.title));
					detour = detour < 0 ? next : detour;
					detourStart = on;
					detourEnd = route.endOfRun(on);
					go(on, false);
					look.followed = left.title;
					words = "Now at " + left.title + ": you went on with it. What was skipped stays open. Back returns to the plan.";
				}
				else
				{
					words = goesOn ? "Moved on: " + left.title + " is done up to step " + last.n + "." : "Moved on: " + what(left) + " done.";
				}
			}
			else if (at < ticks.length)
			{
				String quest = follow(stable, changed, here);
				int line = quest == null ? -1 : firstOpen(quest);
				if (line >= 0 && line != at)
				{
					touch();
					turned.put(quest, stable.get(quest));
					detour = detour < 0 ? at : detour;
					detourStart = line;
					detourEnd = route.endOfRun(line);
					go(line, false);
					look.followed = quest;
					words = "Now at " + quest + ": you went on with it. What was skipped stays open. Back returns to the plan.";
				}
			}
			if (look.followed == null && comeBack())
			{
				words = (words == null ? "" : words + " ") + "Back to the plan.";
			}
		}
		if (words == null && look.ticked > 0)
		{
			words = look.ticked == 1 ? "1 line is done already: the game shows it." : look.ticked + " lines are done already: the game shows it.";
		}
		if (words == null && doubt != null && doubtSaid.add(doubt))
		{
			words = "You ticked " + doubt + ", but the game does not show it as done. To open it again, right-click it and choose Mark as not done.";
		}
		if (snapshot != null)
		{
			history.addLast(snapshot);
			if (history.size() > UNDO)
			{
				history.removeFirst();
			}
			snapshot = null;
		}
		corrected = words == null ? corrected : words;
		look.words = words;
		look.to = at;
		return look;
	}

	/** Before a look goes somewhere else by itself or opens a line again: keep how it was, for Undo. Ticks that the game proves are not kept for Undo. */
	private void touch()
	{
		snapshot = snapshot == null ? new Past(at, ticks, game, hand, reopened, true) : snapshot;
	}

	/** Ticks what has no use any more: things to get for quests whose later steps are all closed, and journeys to stops where nothing is open. */
	private int needless(Facts facts)
	{
		int n = 0;
		Set<String> open = new HashSet<>();
		Set<String> any = new HashSet<>();
		for (int i = ticks.length - 1; i >= 0; i--)
		{
			Line l = route.lines.get(i);
			if (l.kind == Line.Kind.STEP)
			{
				any.add(l.title);
				if (ticks[i] == Tick.OPEN)
				{
					open.add(l.title);
				}
			}
			else if (l.kind == Line.Kind.PICKUP && ticks[i] == Tick.OPEN && !reopened.get(i) && !l.quests.isEmpty() && l.quests.stream().allMatch(q -> any.contains(q) && !open.contains(q)))
			{
				ticks[i] = Tick.DONE;
				game.set(i);
				n++;
			}
		}
		for (int s = 0; s < route.stops(); s++)
		{
			int travel = -1;
			boolean others = false;
			boolean closed = true;
			for (int i = route.firstLine(s); i < route.endLine(s); i++)
			{
				Line l = route.lines.get(i);
				if (l.kind == Line.Kind.TRAVEL)
				{
					travel = ticks[i] == Tick.OPEN && !reopened.get(i) && !(i == at && held) ? i : travel;
					continue;
				}
				others = true;
				// What Quest Helper gets inside its quest is nothing to go there for: as in look(). What the player has just now is not
				// counted, because it can be gone again by the time the plan gets there; advance passes such a journey on arrival.
				closed &= ticks[i] != Tick.OPEN || (guided && l.inQuest);
			}
			if (travel >= 0 && others && closed)
			{
				ticks[travel] = Tick.DONE;
				game.set(travel);
				n++;
			}
		}
		return n;
	}

	/**
	 * The one quest that the player goes on with by themselves, or null: its number rose and stayed, it is not the quest of the current
	 * line, and that one did not move. Not when two quests share the number that rose, and not twice for the same number.
	 */
	private String follow(Map<String, Integer> stable, Set<String> changed, String here)
	{
		if (stable.isEmpty() || (here != null && (changed.contains(here) || stable.containsKey(here))))
		{
			return null;
		}
		String found = null;
		for (Map.Entry<String, Integer> e : stable.entrySet())
		{
			Guide.Quest q = questOf.get(e.getKey());
			boolean shared = questOf.values().stream().anyMatch(o -> o != q && java.util.Objects.equals(o.varbit, q.varbit) && java.util.Objects.equals(o.varp, q.varp));
			if (shared || e.getValue().equals(turned.get(e.getKey())) || firstOpen(e.getKey()) < 0)
			{
				continue;
			}
			if (found != null)
			{
				return null;
			}
			found = e.getKey();
		}
		return found;
	}

	/** The first open step of this quest anywhere in the route, or -1. */
	int firstOpen(String quest)
	{
		for (int i = 0; i < ticks.length; i++)
		{
			Line l = route.lines.get(i);
			if (l.kind == Line.Kind.STEP && ticks[i] == Tick.OPEN && l.title.equals(quest))
			{
				return i;
			}
		}
		return -1;
	}

	/** After a part that the plan followed the player to: back to where it stood before, when something there is still open. */
	private boolean comeBack()
	{
		if (detour >= 0 && (at >= detourEnd || at < detourStart))
		{
			int back = todo(detour);
			detour = -1;
			if (back < at)
			{
				go(back, false);
				return true;
			}
		}
		return false;
	}

	private String what(Line l)
	{
		switch (l.kind)
		{
			case TRAVEL:
				return "the journey to " + route.stop(l).place + " is";
			case PICKUP:
				return l.item + " is";
			case TRAIN:
				return l.skill + " " + l.level + " is";
			case BANK:
				return "the bank visit is";
			default:
				return "this part of " + l.title + " is";
		}
	}

	/**
	 * The player says where they are in a quest, for a quest in which the game does not tell: every earlier step of that quest in the
	 * route is ticked, as the player's own ticks, and the place goes to this line.
	 */
	void here(int line)
	{
		if (line < 0 || line >= ticks.length)
		{
			return;
		}
		Line l = route.lines.get(line);
		remember();
		for (int i = 0; i < line && l.kind == Line.Kind.STEP; i++)
		{
			Line x = route.lines.get(i);
			if (x.kind == Line.Kind.STEP && x.title.equals(l.title) && ticks[i] == Tick.OPEN)
			{
				ticks[i] = Tick.DONE;
				hand.set(i);
				reopened.clear(i);
			}
		}
		if (ticks[line] != Tick.OPEN)
		{
			reopened.set(line, game.get(line));
			ticks[line] = Tick.OPEN;
			game.clear(line);
			hand.clear(line);
		}
		detour = -1;
		go(line, false);
	}

	/** Your place and ticks as one short line of text. The last two parts: which ticks are the game's, and which the player's own. */
	String save()
	{
		BitSet own = new BitSet();
		BitSet theirs = new BitSet();
		for (int i = 0; i < ticks.length; i++)
		{
			theirs.set(i, byGame(i));
			own.set(i, byHand(i));
		}
		return String.join(";", VERSION, String.valueOf(ticks.length), String.valueOf(at), bits(Tick.DONE), bits(Tick.SKIPPED),
			Base64.getEncoder().encodeToString(theirs.toByteArray()), Base64.getEncoder().encodeToString(own.toByteArray()));
	}

	private String bits(Tick t)
	{
		BitSet b = new BitSet();
		for (int i = 0; i < ticks.length; i++)
		{
			b.set(i, ticks[i] == t);
		}
		return Base64.getEncoder().encodeToString(b.toByteArray());
	}

	/** @return false when the text is damaged or belongs to another route; nothing has changed then */
	boolean restore(String saved)
	{
		String[] p = saved == null ? new String[0] : saved.split(";", -1);
		// Seven parts; five in a place saved before the game's ticks were kept apart: every tick in it counts as the player's own.
		if ((p.length != 5 && p.length != 7) || !VERSION.equals(p[0]) || !String.valueOf(ticks.length).equals(p[1]))
		{
			return false;
		}
		int place;
		BitSet done;
		BitSet skipped;
		BitSet theirs = new BitSet();
		BitSet own = null;
		try
		{
			place = Integer.parseInt(p[2]);
			done = BitSet.valueOf(Base64.getDecoder().decode(p[3]));
			skipped = BitSet.valueOf(Base64.getDecoder().decode(p[4]));
			if (p.length == 7)
			{
				theirs = BitSet.valueOf(Base64.getDecoder().decode(p[5]));
				own = BitSet.valueOf(Base64.getDecoder().decode(p[6]));
			}
		}
		catch (IllegalArgumentException e)
		{
			return false;
		}
		if (place < 0 || place > ticks.length || done.length() > ticks.length || skipped.length() > ticks.length)
		{
			return false;
		}
		for (int i = 0; i < ticks.length; i++)
		{
			ticks[i] = done.get(i) ? Tick.DONE : skipped.get(i) ? Tick.SKIPPED : Tick.OPEN;
			game.set(i, ticks[i] == Tick.DONE && theirs.get(i));
			hand.set(i, ticks[i] == Tick.DONE && !theirs.get(i) && (own == null || own.get(i)));
			reopened.clear(i);
		}
		history.clear();
		go(place, place < ticks.length && ticks[place] != Tick.OPEN);
		return true;
	}
}
