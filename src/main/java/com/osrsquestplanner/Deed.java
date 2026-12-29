package com.osrsquestplanner;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What finishes a step, read from its words: a talk, reaching a place, or an item that comes or goes. Of a step that asks for several
 * things it is the last one. Null for everything we cannot be sure about: the player, the quest's number or Quest Helper has to say it then.
 * No RuneLite in here.
 */
class Deed
{
	enum Kind
	{
		TALK, GO, GET, USE
	}

	private static final Pattern ASIDE = Pattern.compile("\\s*[(\\[][^()\\[\\]]*[)\\]]");
	private static final Pattern PARTS = Pattern.compile("[.!?;:]+(?:\\s|$)|,? (?:and then |and |then )|, ");
	private static final Pattern FILLER = Pattern.compile("^(?:then|now|next|again|finally|once more|also|quickly) ", Pattern.CASE_INSENSITIVE);
	private static final Pattern TALK = verbs("talk|speak|chat");
	private static final Pattern GO = verbs("go|head|walk|run|return(?! (?:the|his|her|their|your|its|it|them|all|both|a|an|this|that|these|those|\\d+)\\b)|travel|proceed|continue|enter|climb|descend|ascend|exit|leave|cross|teleport|make your way");
	private static final Pattern GET = verbs("take|pick|get|grab|collect|obtain|buy|purchase|retrieve|steal|search|mine|catch|make|loot");
	private static final Pattern USE = verbs("use|give|hand|put|place|add|pour|plant|deliver|return");
	/** Doing one of these last means that nothing we watch for ends the step. */
	private static final Pattern OTHER = verbs("kill|defeat|fight|attack|open|close|pull|push|turn|inspect|investigate|read|equip|wear|wield|remove|unequip|jump|click|right-click|left-click|interact"
		+ "|operate|wait|repeat|follow|light|burn|bury|cook|smelt|smith|craft|dig|cast|pray|solve|choose|select|say|ask|tell|answer|board|sail|swim|drink|eat|drop|hide|sneak|squeeze|knock|ring|listen|look|watch|check"
		+ "|study|touch|tie|swing|step|stand|move|complete|finish|start|begin|do|be|try|keep|let|set|combine|mix|grind|chop|cut|fill|empty|activate|escape|break|smash|destroy|free|rescue|untie|feed|trap|capture|shoot"
		+ "|blow|play|dance|perform|bow|log|bank|deposit|withdraw|prepare|gather|note|enchant|charge|repair|fix|build|construct|exchange|trade|sell|pay|claim|bring|show|find|input|avoid");
	/** Through something: over when you are suddenly somewhere else. */
	private static final Pattern PASSAGE = Pattern.compile("^(?:enter|climb|descend|ascend|exit|leave|cross|(?:go|head|continue|proceed) (?:back )?(?:up|down|through|inside|into|in|out))\\b", Pattern.CASE_INSENSITIVE);
	private static final Pattern SEVERAL = Pattern.compile("^\\w+ (?:to|with) (?:both|all|each|every|everyone|any|the (?:two|three|four|other)|two|three|four)\\b", Pattern.CASE_INSENSITIVE);
	private static final Pattern HIM = Pattern.compile("^\\w+ (?:to|with) (?:him|her|them|it)\\b", Pattern.CASE_INSENSITIVE);
	/** What may follow a talk without being another thing to do: "who will give you a certificate". */
	private static final Pattern STORY = Pattern.compile("^(?:who|which|he|she|they|it|you|this|there)\\b", Pattern.CASE_INSENSITIVE);
	private static final Pattern MORE = Pattern.compile("\\b(?:another|more|again|extra)\\b", Pattern.CASE_INSENSITIVE);
	private static final String[] NUMBERS = {"one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"};
	private static final String BEFORE = "(?:^|\\s)(?:(\\d+|one|two|three|four|five|six|seven|eight|nine|ten)|an?|the|some|his|her|their|your|another|take|get|grab|buy|for|obtain|find|collect|up|retrieve|steal|make|mine|catch|use|give|hand|put|place|add|pour|plant|deliver|him|them|it)\\s+";
	private static final String AFTER = "(s|es)?(?=$|\\s+(?:from|in|into|on|onto|at|inside|off|out|for|with|under|near|next|behind|by|around|lying|located|using|again|there|here)\\b)";
	private static final String TO = "(s|es)?(?=$|\\s+(?:in|into|on|onto|at|inside|with|to|there|for|again)\\b)";

	final Kind kind;
	/** The words about it. */
	final String words;
	final boolean passage;
	/** Whom to talk to, in small letters without signs. */
	final String who;
	/** "Take another egg": what you have already does not count. */
	final boolean fresh;

	private Deed(Kind kind, String words, String who)
	{
		this.kind = kind;
		this.words = words;
		this.who = who;
		passage = PASSAGE.matcher(words).find();
		fresh = MORE.matcher(words).find();
	}

	private static Pattern verbs(String all)
	{
		return Pattern.compile("^(?:" + all + ")\\b", Pattern.CASE_INSENSITIVE);
	}

	/** Whether the game may show something in between: not when it says exactly when this step is over, and never in a fight. */
	static boolean open(Line l)
	{
		return l != null && l.kind == Line.Kind.STEP && l.step != null && !Next.dangerous(l) && !l.step.finish && (l.step.done <= 0 || l.step.later);
	}

	static Deed of(Line l)
	{
		return open(l) ? of(l.text, l.step.npc) : null;
	}

	static Deed of(String text, String npc)
	{
		String s = text;
		for (int i = 0; i < 2; i++)
		{
			s = ASIDE.matcher(s).replaceAll("");
		}
		String last = null;
		Kind kind = null;
		String tail = null;
		for (String part : PARTS.split(s.replaceAll("\\s+", " ").trim()))
		{
			String p = FILLER.matcher(part.trim()).replaceFirst("");
			if (p.isEmpty())
			{
				continue;
			}
			boolean other = OTHER.matcher(p).find();
			Kind k = other ? null : TALK.matcher(p).find() ? Kind.TALK : GO.matcher(p).find() ? Kind.GO : GET.matcher(p).find() ? Kind.GET : USE.matcher(p).find() ? Kind.USE : null;
			if (k != null || other)
			{
				last = p;
				kind = k;
				tail = null;
			}
			else if (last == null)
			{
				return null; // "Once grown, give them to Elstan": it starts with a condition
			}
			else
			{
				tail = tail == null ? p : tail;
			}
		}
		if (kind == null || (tail != null && !(kind == Kind.TALK && STORY.matcher(tail).find())) || last.toLowerCase().startsWith("make sure"))
		{
			return null;
		}
		if (kind != Kind.TALK)
		{
			return new Deed(kind, last, null);
		}
		String who = npc == null ? "" : plain(npc);
		// The step may name one person first and end with another.
		return who.length() < 3 || SEVERAL.matcher(last).find() || !(plain(last).contains(who) || HIM.matcher(last).find()) ? null : new Deed(kind, last, who);
	}

	static String plain(String s)
	{
		return s.replaceAll("<[^>]*>", "").toLowerCase().replaceAll("[^a-z0-9]", "");
	}

	/** How many of this item the words ask for, or 0 when they are not about it, or do not say how many. */
	int asks(String item)
	{
		Matcher m = Pattern.compile(BEFORE + Pattern.quote(item) + (kind == Kind.USE ? TO : AFTER), Pattern.CASE_INSENSITIVE).matcher(words);
		if (item.length() < 3 || !m.find())
		{
			return 0;
		}
		String n = m.group(1);
		if (n == null)
		{
			return m.group(2) != null ? 0 : 1;
		}
		for (int i = 0; i < NUMBERS.length; i++)
		{
			if (NUMBERS[i].equalsIgnoreCase(n))
			{
				return i + 1;
			}
		}
		return n.length() > 6 ? 0 : Integer.parseInt(n);
	}
}
