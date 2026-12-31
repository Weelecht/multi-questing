package com.osrsquestplanner;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Decides who guides the player inside a quest, and which quest the Quest Helper plugin should show. No RuneLite in here.
 *
 * Quest Helper guides every quest it has, from the first tick to the last: whether it has answered yet, answers late, closes and opens in
 * between, or never says a word, as the version on the Plugin Hub, where the player opens the quest by hand. Nothing that happens between
 * two steps of a quest changes who guides. Our own steps are for a missing Quest Helper, for what it has no guide for, and for the player
 * who chose them. A request without the right answer is repeated, with growing pauses, for as long as it takes.
 *
 * The route never waits by itself. A quest that the player picks in Quest Helper by their own hand is a look aside (aside): it stays, we
 * ask for nothing, and the Switch button draws the eye, for as long as the plan stands at the same part. When the plan moves on, the
 * player follows the route and Quest Helper goes with it, unless they are doing that other quest: see stands(). Who wants to do
 * something else for a while presses "Pause the route" (pause): only then Quest Helper is left alone altogether.
 *
 * Quest Helper is on the quest of the plan, or on none: while the plan does something else, such as a purchase, the quest that it still
 * shows is put away after a moment (close), and asked for again when the plan comes back to it. What the player opened there by their own
 * hand stays. Where Quest Helper cannot be told, the box asks once to close it by hand (toClose).
 *
 * The Switch button is the player's own way to the quest of the plan: press() asks at once. It draws the eye (flash) while Quest Helper is
 * not known to be on that quest. Where Quest Helper never says what it shows, the press counts as "it is open there".
 */
class Conductor
{
	/** Who guides inside a quest. */
	enum Guiding
	{
		/** Quest Helper wherever it has a guide; our own steps are only the fallback. */
		HELPER,
		/** Never Quest Helper. */
		OWN
	}

	/** Why our own steps are shown although Quest Helper should guide. */
	static final String NOT_THERE = "Quest Helper is not installed or is switched off, so these are our own steps.";
	static final String NO_GUIDE = "Quest Helper has no guide for this, so these are our own steps.";

	/** Ticks to wait for Quest Helper's first answer. */
	static final int PATIENCE = 5;
	/** Ticks to wait after each request before asking again; after the last one, see SLOW. */
	static final int[] PAUSES = {PATIENCE, 10, 20, 20};
	/** Ticks without a word, over two requests, after which the player is asked to open the quest by hand. */
	static final int UNHEARD = PAUSES[0] + PAUSES[1];
	/** Ticks between requests after that, for as long as it does not show the quest. Asking costs nothing, also when nobody listens. */
	static final int SLOW = 50;
	/**
	 * Ticks without the quest of the plan in a Quest Helper that listens, after which the Switch button draws the eye: a request and its
	 * repeat got no answer, or it shows something else for more than a moment.
	 */
	static final int LOST = PAUSES[0] + 2;
	/** Ticks after signing in during which Quest Helper opens and closes helpers by itself. */
	static final int SETTLE = 5;
	/** Ticks for which Quest Helper keeps a quest that the plan has left, before it is put away: the plan may be back at it at once. */
	static final int AWAY = 8;
	/** How often it is asked to close a quest that the plan does not need, with a pause before each repeat. Then it is left alone: no tug of war. */
	static final int STOPS = 3;
	/** Ticks for which the box asks to close a quest by hand, in a Quest Helper that cannot be told. */
	static final int CLOSE_LINE = 25;
	/** Ticks after the game said that a quest began, in which a helper that opens is Quest Helper's own doing: its "Auto start helper". */
	static final int BEGAN = 3;

	private Guiding guiding = Guiding.HELPER;
	private boolean there;
	/** We asked twice and it never said a word: it cannot be told which quest to show. Over as soon as it says anything. */
	private boolean deaf;
	private boolean heard;
	private String selected;
	private String asked;
	/** The quest we asked for last, how often since it last changed, and for how many ticks. */
	private String tried;
	private int tries;
	/** The part of the plan that is on screen. */
	private Object part;
	private int wait;
	private int settle = SETTLE;
	/** It showed our quest and closed by itself because the quest is finished: nothing more to ask, the route moves on. */
	private boolean closed;
	/** The quest it showed last, the one it showed when we first asked for ours, and whether it has shown ours since. */
	private String last;
	private String old;
	private boolean got;
	/** The player pressed "Pause the route": Quest Helper is left alone and nothing of ours shows, until they go on. */
	private boolean paused;
	/** The player looks at another quest in Quest Helper, picked by their own hand, and which one. */
	private boolean aside;
	private String chosen;
	/** Where the plan stood when that look began, and whether the player is doing that quest: it has moved on since. */
	private Object asideAt;
	private boolean doing;
	/** Where the plan stands and whether there is a fight, see stands(). */
	private Object place;
	private boolean fight;
	/** Done or Next was pressed during a look aside: it ends once the plan stands at its new place. */
	private boolean following;
	private List<String> wanted = Collections.emptyList();
	/**
	 * The quest that the player opened in Quest Helper by their own hand, as far as we can tell: they pressed Switch for it, or started it
	 * from the game's quest list. Where Quest Helper never says what it shows, that is all we know. Over when the plan wants another quest.
	 */
	private String pressed;
	/** Ticks in a row in which the plan wanted a quest that Quest Helper is not known to show. */
	private int off;
	/** The part of the plan for which Quest Helper's own page came up, and whether the last request asked for that page. */
	private Object paged;
	private boolean paging;
	/** Our path took the place of Quest Helper's own: the next request asks it to draw its path again, and whether the last one did. */
	private boolean repath;
	private boolean pathing;
	/** The quest that the plan had Quest Helper on last. */
	private String had;
	/** Ticks in a row in which the plan needs no quest while Quest Helper has one open, as far as we know. */
	private int idle;
	/** The quest to ask Quest Helper to close at this tick, how often that was asked since it last had none in the way, and the wait before the next time. */
	private String closing;
	private int stops;
	private int stopWait;
	/** The quest that we asked it to close: when it closes, that is our doing and not the player's. */
	private String stopped;
	/** For a Quest Helper that cannot be told: the quest to close there by hand, for how many more ticks, and whether that was said for this change. */
	private String toClose;
	private int closeFor;
	private boolean told;
	/** Ticks left in which a helper that opens is Quest Helper's own doing, see BEGAN. */
	private int began;

	/** there: whether Quest Helper is installed and switched on. */
	void setup(Guiding guiding, boolean there)
	{
		if (this.guiding != guiding || this.there != there)
		{
			this.guiding = guiding;
			this.there = there;
			aside = false;
			doing = false;
			asked = null;
			tried = null;
			heard = false;
			deaf = false;
			closed = false;
			pressed = null;
			off = 0;
			calm();
			had = null;
			if (!there)
			{
				selected = null;
			}
		}
	}

	/** Signed out or changed to another account: Quest Helper closes its helper then. */
	void restart()
	{
		selected = null;
		last = null;
		asked = null;
		tried = null;
		closed = false;
		pressed = null;
		paged = null;
		off = 0;
		calm();
		had = null;
		began = 0;
		settle = SETTLE;
		// What Quest Helper opens again after signing in is its own doing, not a look of the player.
		aside = false;
		doing = false;
	}

	/** Nothing is being put away. */
	private void calm()
	{
		idle = 0;
		stops = 0;
		stopWait = 0;
		closing = null;
		stopped = null;
		toClose = null;
		closeFor = 0;
		told = false;
	}

	/** The player pressed "Pause the route": to do something else for a while. Quest Helper is left alone until resume(). */
	void pause()
	{
		paused = true;
		aside = false;
		doing = false;
		following = false;
		asked = null;
		calm();
	}

	/** The player pressed "Go on with the route": Quest Helper is asked for the quest of the plan at the next tick. */
	void resume()
	{
		paused = false;
		back();
	}

	/** The player pressed Done or Next: they go on with the route, and Quest Helper goes with them once the plan stands at its new place. */
	void follow()
	{
		following = aside;
	}

	/** The look aside is over: Quest Helper is asked for the quest of the plan at the next tick. */
	private void back()
	{
		aside = false;
		doing = false;
		following = false;
		asked = null;
		tries = 0;
	}

	/**
	 * Once a tick, before tick(), for the look aside. It lasts while the plan stands at the same part. When the plan has moved on, by
	 * the game or by a button, the player follows the route: the look is over, and Quest Helper goes to the quest of the new part. Not
	 * in the middle of a fight. And not when the player is doing the quest they picked: then it stays, and the Switch button draws the eye.
	 * place: stands for the part of the plan, also where that is no quest
	 * fight: there is a fight now
	 * busy: the quest that the player looks at has moved on since they picked it
	 */
	void stands(Object place, boolean fight, boolean busy)
	{
		this.place = place;
		this.fight = fight;
		doing |= aside && busy;
	}

	/** In look() and tick(), once it is known what the plan wants now: whether the look aside is over. See stands(). */
	private void arrive()
	{
		if (!aside)
		{
			following = false;
			return;
		}
		if (selected != null && wanted.contains(selected))
		{
			// The route has come to the quest that the player looks at: it is open already, nothing to ask.
			aside = false;
			doing = false;
			following = false;
			asked = wanted.get(0);
			return;
		}
		if (following || (!doing && !fight && !Objects.equals(place, asideAt)))
		{
			back();
		}
		following = false;
	}

	/** Ask again for the same quest, for example because our own path replaced that of Quest Helper. Nothing on screen changes by it. */
	void again()
	{
		if (!paused && !aside)
		{
			asked = null;
			tries = 0;
			repath = true;
		}
	}

	/**
	 * Where the route stands, without a tick: after a button, and before signing in. Quest Helper is asked at the next tick of the game,
	 * which alone counts the waiting. wanted, part: as for tick.
	 */
	void look(List<String> wanted, Object part)
	{
		this.wanted = wanted;
		this.part = part;
		forget();
		arrive();
	}

	/** The player's own opening of a quest counts until the plan wants another one. */
	private void forget()
	{
		if (pressed != null && !wanted.isEmpty() && !wanted.contains(pressed))
		{
			pressed = null;
		}
	}

	/** As below, for a route where every quest is one part. */
	String tick(List<String> wanted)
	{
		return tick(wanted, wanted.isEmpty() ? null : wanted.get(0));
	}

	/** As below, without Quest Helper's own page. */
	String tick(List<String> wanted, Object part)
	{
		return tick(wanted, part, false);
	}

	/**
	 * Once a tick. wanted: Quest Helper's names for the quest of the current line, empty when it has none.
	 * part: stands for the part of a quest that is on screen, null when the current line is something else, such as an item to get
	 * pages: Quest Helper's own page of the quest may come up now: the player wants that, and there is no fight
	 * @return the name to ask Quest Helper for, or null. page() says whether to ask for its page as well.
	 */
	String tick(List<String> wanted, Object part, boolean pages)
	{
		this.wanted = wanted;
		this.part = part;
		forget();
		arrive();
		closing = null;
		began = Math.max(0, began - 1);
		if (settle > 0)
		{
			settle--;
			off = 0;
			idle = 0;
			return null;
		}
		away();
		off = toSwitch() != null && !shows() && !over() ? off + 1 : 0;
		if (!there || guiding == Guiding.OWN || paused || aside || wanted.isEmpty())
		{
			return null;
		}
		String name = wanted.get(0);
		if (!name.equals(tried))
		{
			tried = name;
			tries = 0;
			closed = false;
			old = last;
			got = false;
			asked = name.equals(asked) ? asked : null;
			// Another quest than a moment ago: its request goes out now, and the count begins again.
			off = 1;
		}
		boolean page = pages && part != null && !part.equals(paged);
		if (name.equals(asked))
		{
			if (shows() && page)
			{
				// It shows the quest already, from the part before this one. Only its page is still to come up, one time.
				paged = part;
				paging = true;
				pathing = false;
				return name;
			}
			if (shows() || closed || (wait > 0 && --wait > 0))
			{
				return null;
			}
			// No answer, or not the right one, in time. One lost request says little: only after two it counts as a Quest Helper that
			// cannot be told, so that the request to open the quest by hand does not flash up for a moment.
			deaf |= !heard && tries >= 2;
		}
		asked = name;
		wait = patience();
		tries++;
		paging = page;
		pathing = repath;
		repath = false;
		return name;
	}

	/** Whether the request that tick() or press() returned last asks for Quest Helper's own page of the quest as well. */
	boolean page()
	{
		return paging;
	}

	/** Whether that request asks Quest Helper to draw its own path again, because ours had taken its place: see again(). */
	boolean path()
	{
		return pathing;
	}

	/**
	 * Once a tick, in tick(): the plan does something that is not for Quest Helper, such as a purchase, a bank or a task of our own, and
	 * Quest Helper still has a quest open. It would go on pointing somewhere else. So after a moment that quest is put away, unless the
	 * player opened it there by their own hand: that one stays, see stands(). Not at once: the plan may be back at the quest right
	 * away, and then it never closed.
	 */
	private void away()
	{
		if (!wanted.isEmpty())
		{
			had = wanted.get(0);
			told = false;
			toClose = null;
			closeFor = 0;
		}
		else if (closeFor > 0 && --closeFor == 0)
		{
			toClose = null;
		}
		boolean free = there && guiding != Guiding.OWN && !paused && !aside && wanted.isEmpty();
		// Where it says what it shows, that quest is in the way. Where it never does: the one that the plan had it on last, said once.
		String extra = !free ? null : heard ? selected : deaf && !told ? had : null;
		if (extra == null)
		{
			idle = 0;
			stops = 0;
			stopWait = 0;
			return;
		}
		if (++idle <= AWAY)
		{
			return;
		}
		if (!heard)
		{
			// It cannot be told. The player closes it by hand, and will have to open it again: what they opened before counts no longer.
			toClose = extra;
			closeFor = CLOSE_LINE;
			told = true;
			pressed = null;
		}
		else if (stops < STOPS && (stopWait == 0 || --stopWait == 0))
		{
			closing = extra;
			stopped = extra;
			stopWait = PAUSES[Math.min(stops, PAUSES.length - 1)];
			stops++;
		}
	}

	/** The quest to ask Quest Helper to close at this tick, or null: see away(). Asked a few times at most, with pauses. */
	String close()
	{
		return closing;
	}

	/** For a Quest Helper that cannot be told: the quest to close there by hand because the plan does not need it now, or null. Said once, for a short while. */
	String toClose()
	{
		return toClose;
	}

	/** The game says that a quest began. Quest Helper may open that quest by itself now, if it has none open: its "Auto start helper". */
	void began()
	{
		began = BEGAN;
	}

	/** The player closed the quest in Quest Helper by their own hand, where we can see that: from the game's quest list. Only of use where it never says what it shows. */
	void shut()
	{
		if (!heard && there && guiding != Guiding.OWN)
		{
			pressed = null;
			toClose = null;
			closeFor = 0;
		}
	}

	/**
	 * The player pressed Switch: back to the quest of the plan, whatever Quest Helper shows now, also the quest that the player picked
	 * there by their own hand. Where Quest Helper never answers, the press counts as "the player has it open".
	 * @return the name to ask Quest Helper for at once, with its page, or null when there is nothing to switch to
	 */
	String press()
	{
		String name = toSwitch();
		if (name == null)
		{
			return null;
		}
		if (!name.equals(tried) || aside)
		{
			// What it shows now is not a choice of the player any more, should it come up again.
			old = last;
			got = false;
		}
		aside = false;
		doing = false;
		closed = false;
		pressed = name;
		tried = name;
		asked = name;
		tries = 0;
		wait = patience();
		tries = 1;
		paging = true;
		pathing = false;
		return name;
	}

	/**
	 * The player started a quest in Quest Helper by their own hand, where we can see that: from the game's quest list. Only of use where
	 * Quest Helper itself never says what it shows; there it is all we know.
	 */
	void opened(String quest)
	{
		if (!heard && there && guiding != Guiding.OWN)
		{
			pressed = quest;
			forget();
		}
	}

	private int patience()
	{
		return tries < PAUSES.length ? PAUSES[tries] : SLOW;
	}

	/**
	 * Quest Helper says which quest it shows; null for none.
	 * finished: the quest it showed before is finished, so it closed by itself
	 */
	void answered(String quest, boolean finished)
	{
		String before = selected;
		selected = quest;
		last = quest != null ? quest : last;
		heard = true;
		deaf = false;
		if (settle > 0 || !there || guiding == Guiding.OWN || paused)
		{
			// While the route is paused Quest Helper is the player's alone: whatever they open there says nothing about the route.
			return;
		}
		if (quest != null && wanted.contains(quest))
		{
			aside = false;
			doing = false;
			closed = false;
			got = true;
			stopped = null;
			asked = wanted.get(0);
			tried = asked;
			wait = 0;
			if (paging)
			{
				paged = part;
			}
			return;
		}
		// Now we know that it is not on the quest of the plan, whatever the player pressed before.
		pressed = null;
		boolean ours = quest == null && before != null && before.equals(stopped);
		stopped = null;
		if (ours)
		{
			// It closed because we asked, see away(): not the player's doing, and not the end of the quest. Asked for at once when the plan is back at it.
			asked = null;
			wait = 0;
			return;
		}
		if (quest == null)
		{
			if (aside)
			{
				// The player closed the quest that they looked at, or it is finished: nothing is open, and the plan has it again.
				back();
				wait = 0;
			}
			else if (wanted.isEmpty())
			{
				// Nothing to do with where the route is now, such as at something to get. Ask again when a quest comes up.
				asked = null;
			}
			else if (finished && before != null && wanted.contains(before))
			{
				closed = true;
			}
			else if (wait == 0)
			{
				// It closed in the middle of the quest: by itself for a moment, or by the player's hand. The plan stays on screen, and
				// tick() asks again after a pause that grows each time.
				wait = patience();
			}
			return;
		}
		if (!got && quest.equals(old))
		{
			// The quest it had before we asked, opened again, and ours not shown once since: our request was lost, and it opened its old
			// quest by itself. Not a choice of the player. Asked again at once the first time, after that with the growing pauses.
			asked = tries <= 1 ? null : asked;
			return;
		}
		if (began > 0)
		{
			// The game just said that a quest began, and Quest Helper opened it by itself. Not a choice of the player: the plan's quest is
			// asked for again, or this one is put away after a moment.
			asked = null;
			return;
		}
		if (!quest.equals(asked))
		{
			// The player's own hand. A look aside from where the plan stands now; the same quest said again begins nothing new.
			if (!aside || !quest.equals(chosen))
			{
				asideAt = place;
				doing = false;
			}
			aside = true;
			chosen = quest;
		}
	}

	/** The helper that Quest Helper showed last, or null. */
	String selected()
	{
		return selected;
	}

	/** It told us that it shows the quest of the current line. */
	boolean shows()
	{
		return selected != null && wanted.contains(selected);
	}

	/** Whether Quest Helper has said anything at all. The one on the Plugin Hub never does. */
	boolean heard()
	{
		return heard;
	}

	/**
	 * Quest Helper's name for the quest that the Switch button goes to: the quest of the plan, when Quest Helper is there, has it, and the
	 * player lets it guide. Also while the player looks at another quest there. Null when there is nothing to switch to, and while the
	 * route is paused.
	 */
	String toSwitch()
	{
		return there && guiding != Guiding.OWN && !paused && !wanted.isEmpty() ? wanted.get(0) : null;
	}

	/** Quest Helper closed the quest of the plan by itself because it is finished: nothing to switch to any more, the route moves on. */
	private boolean over()
	{
		return closed && !wanted.isEmpty() && wanted.get(0).equals(tried);
	}

	/**
	 * Whether the Switch button should draw the eye: the plan is at a quest and Quest Helper is not known to be on it. It shows another
	 * quest or none for more than a moment, or it never says what it shows and the player has not opened the quest by their own hand
	 * yet. At once while the player looks at another quest there: we know where it stands, and do not switch back by ourselves. Over
	 * with a press, and when Quest Helper says that it shows the quest.
	 */
	boolean flash()
	{
		return toSwitch() != null && !shows() && !over() && !wanted.contains(pressed) && (deaf || (heard && (aside || off > LOST)));
	}

	/**
	 * Whether Quest Helper guides the quest of the current line, so that we mark nothing in it and show the plan alone. It does whenever
	 * it is there and has a guide for the quest: what it says or does not say in between changes nothing.
	 */
	boolean guides()
	{
		return ready() && !wanted.isEmpty();
	}

	/** Whether Quest Helper would be asked now if the plan had a quest for it: it is there, the player lets it guide, and the route is not paused. */
	boolean ready()
	{
		return there && guiding != Guiding.OWN && !paused;
	}

	/** Quest Helper's name for the quest that it guides now, or null. */
	String quest()
	{
		return guides() ? wanted.get(0) : null;
	}

	/**
	 * Quest Helper cannot be told which quest to show, so the player opens it there by hand: the name to open, or null. Until the player
	 * has done so as far as we can see: they pressed Switch for this quest, or started it from the game's quest list. We cannot look
	 * into Quest Helper, so the line stays for the player who has not done it yet.
	 */
	String toOpen()
	{
		return guides() && deaf && !shows() && !wanted.contains(pressed) ? wanted.get(0) : null;
	}

	/** Why our own steps are shown where Quest Helper should guide, in words for the player; null when it guides or is not wanted. */
	String fallback()
	{
		return guiding == Guiding.OWN || paused ? null : !there ? NOT_THERE : wanted.isEmpty() ? NO_GUIDE : null;
	}

	/** The player paused the route, see pause(). With or without Quest Helper. */
	boolean paused()
	{
		return paused;
	}

	/** The player looks at another quest in Quest Helper, picked there by their own hand: chosen() says which. The route goes on. */
	boolean aside()
	{
		return aside && there && guiding != Guiding.OWN && !paused;
	}

	/** The quest that the player looks at, or looked at last. */
	String chosen()
	{
		return chosen;
	}
}
