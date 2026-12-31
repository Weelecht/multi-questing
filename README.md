<p align="center"><img src="docs/logo.svg" width="112" alt="Multi questing logo: one bright route through a web of places"></p>
<h1 align="center">Multi questing</h1>
<p align="center">Multi-questing in RuneLite, together with Quest Helper: do several quests at the same time, along one planned route.</p>

Quest Helper takes you through one quest, then the next. This plugin is for **multi-questing**: it follows a route that has the steps of many quests in one order, so that one trip serves several quests and you travel less.

**It works together with [Quest Helper](https://github.com/Zoinkwiz/quest-helper).** Quest Helper guides you inside each quest. Multi questing tells you which quest to open now, how far to do it, when to switch to another one, what to bring and how to get there.

**An example**, stop 210 of the [test route](demo/README.md): one boat trip to Entrana, three quests. You see Mazion for *The Hand in the Sand*, get the fire feather for *Heroes' Quest*, and start *Enlightened Journey* with Auguste. One quest at a time, you would sail there at least once for each.

The plugin shows where you are in the route, which quest to do now and up to which point, what to bring and what comes next. It is for **ironmen and main accounts**.

| The box on screen | The side panel |
|:---:|:---:|
| <img src="docs/box.png" alt="The box with the quest to do now, what to bring and what comes next"> | <img src="docs/panel.png" alt="The side panel with the current stop and the list of steps"> |

## What it does

- **One part of a quest at a time.** A small box names the quest to follow in Quest Helper and how far to go before you leave: "Until: ...". It stays the same from the first step of that part to the last.
- **When to switch.** The route leaves a quest where another one can be served on the same trip, and comes back to it later.
- **What to bring.** Only what you have to bring: for this part of the quest, and for everything at the stop that comes next, of all quests together. It says whether you have it with you, in the bank or not yet. What a quest hands out on the spot is left to Quest Helper.
- **Moves on by itself** when a quest's progress, a talk, a place or an item shows that the part is done. Next, Back, Skip and Undo are always there.
- **Switch.** One button takes Quest Helper to the quest of the route. It pulses when it is time to press it.
- **What comes next.** The next stops of the plan are numbers on the minimap and the world map.
- **Where a quest starts.** Who gives a quest of the plan is outlined in blue, with "Start:" and the quest's name, from the journey there until the game lists the quest as started. Also beside Quest Helper's own mark.
- **An orange path.** The path that the plugin asks Shortest Path for is an orange line, in the world and on both maps. The colour is a setting, and a switch gives back the look you chose in Shortest Path, whose settings are never changed.
- **Travel, shopping and training between quests** are steps of their own, marked in the game. Every kind of marking has its own switch.
- **Who to travel with.** On a journey the captain, pilot, quetzal, rug merchant, fairy ring, spirit tree or whatever takes you there is outlined in green, with what to choose: "Captain Tobias: Musa Point". Also without Shortest Path.
- **What comes after this, around you.** The person, object or item you need now is outlined in green, and so is the door or ladder that is next on the way. What the next steps need has a thin light grey outline when it is near, so you see where you will go after this: blue where a quest starts, red-orange where monsters are. Nothing leads to these outlines, and they never cover what Quest Helper marks.
- **Buy first.** What a step needs is bought or picked up before it: the path leads to the shop, the seller is outlined, and the way to the step itself only shows once you carry the item. What you have in the bank is taken out, not bought again: nothing is marked, signed or said for it at its shop, and with 3 of 5 in the bank only 2 are asked for. A shopping trip for things you already have is passed over. Open your bank once so that the plugin knows what is in it; it remembers the last look.
- **Make first.** Something to make is a step of its own, and the box says how in one sentence: "Use the Weeds on the Pot to make a Pot of weeds", "Use the Flax on the Spinning wheel to make 2 Bow string". Both items are outlined in your inventory, the first with a 1 and the second with a 2. The path leads to the furnace, wheel or anvil, which is outlined, and the box lists what it is made from and what of that you miss. Where more than two things go together, it names what you need and no order.
- **Crates, bushes and patches.** Where an item comes out of a thing that stands there, the box says what to do with it, "Search the Crate for 6 Goblin mail" or "Rake the patch for Weeds. You need the Rake", and the thing is outlined.
- **Bank first.** Each visit to a bank that the planner made is a step of its own, with the way to that bank and a list of what to take out and what to put away. Between the visits the box says ahead of time what the coming steps need that is not with you: "Take before you go: ...". In the open bank those items have a frame with the number still to take. Paint only.
- **What to keep, what to bank.** The part "Items" of the side panel lists what you carry, wear and have in the bank by when the route next needs it, in how many steps and at which stop, and what you are done with. With the bank open, an orange frame is on everything in your pack that can go, and a short list says how many places that frees. Tools that several quests use stay with you.
- **Room in the pack.** Before a stretch without a bank the box says how many places to keep free for what the quests hand out and what is picked up, and says so ahead when it cannot fit in one go.
- **Coins.** The box says about how many coins the coming purchases, fares and fees take before the next bank, and how many more to take. In the bank the coins are marked until you carry enough.
- **In a shop** it outlines what the route wants bought, with how many more, until you have them. It says when the shop has too few or your coins will not reach. It never buys anything.
- **Teleports ready?** Each teleport on the way says whether its runes or its item are with you, in the bank or missing. At a bank the box lists what the next teleports still need, and the open bank shows a frame around those items. Paint only.
- **Remembers** the route and your place in it for each account.
- **Without Quest Helper** it shows and marks every step of a quest itself. That is the fallback, and a setting for those who want it.

## What it does not do

It only shows information. It never clicks, types or changes a menu. In the fights of a quest it marks nothing and gives no advice: it only says beforehand which monsters a quest asks you to face. Where the route sends you to kill a monster for an item, it outlines the monsters that drop it, and the item once it lies on the floor; how to fight is left to you. It contacts no server.

## How it works, from your account to your route

The route is made outside the game, by a planner.

> **The planner is not public yet.** It is a separate tool, meant to be open source, and will be linked here once it is public. Until then, use the [test route](#try-it-with-the-test-route).

1. In RuneLite, open your bank once, so that the plugin knows what is in it. Then open **Multi questing** in the side bar and press **Copy my account**.
2. Paste that text into the planner.
3. The planner makes a route for that character: the quests you have left, from the levels and items you have.
4. Copy the route in the planner.
5. Back in RuneLite, press **Load route from clipboard**.
6. Follow the box. **Done** (or **Next**), **Skip**, **Back** and **Undo** are there when you need them, and you can click a line in the list to jump to it.

**Copy my account** puts your quests, skills, diaries, items, position and character name on your own clipboard. It happens only when you press the button, and the plugin sends it nowhere.

The planner tries many orders and keeps the shortest route it finds. That is a good route, not a proven best one. Its times are estimates from a simple model, not real play time.

### Ironmen and mains

- **Ironman:** nothing comes from the Grand Exchange. The planner looks for each item on the ground, in shops, from monsters or by making it, and uses a teleport item only once you can make it or have it in your bank.
- **Main:** what is not close to the route can come from the Grand Exchange, and the planner counts on you having the usual teleport items.

## Try it with the test route

This is the way to try the plugin today. The folder [`demo`](demo/README.md) has a **test route, for demonstration only**. It was planned for a **mock account**: a made up, mid-level ironman with half of the quests done. It is not a real player.

Open [`demo/test-route.txt`](demo/test-route.txt), press **Copy raw file**, and then **Load route from clipboard** in the plugin.

## With Quest Helper and Shortest Path

| Plugin | What it does | Without it |
|---|---|---|
| **Multi questing** | The plan: which quest now, up to which point, when to switch, what to bring, how to get there | |
| [Quest Helper](https://github.com/Zoinkwiz/quest-helper) | Guides you inside each quest: who to talk to, what to answer, what to pick up there | Multi questing shows and marks the steps itself |
| [Shortest Path](https://github.com/Skretzo/shortest-path) | Draws the way to each step, and tells which boats and teleports are on it | You still see the place on the maps and the game's arrow, but no path |

Install Quest Helper with it: this plugin is made to be used together with it. Shortest Path is optional and works as soon as you install it.

**For now you open each quest in Quest Helper yourself.** The box says which one, from the start of the journey to it: "Quest Helper: open Waterfall Quest", and the **Switch** button in the box pulses slowly. There are two ways:

- Right-click the quest in the game's quest list and choose **Start Quest Helper**. For a diary: **Start Helper** in the list of diaries.
- Or press **Switch**. It copies the quest's name. Paste it in Quest Helper's search box and click the quest.

After either one the line is calm until the route comes to another quest. The pulse stops during a fight, and you can switch it off in the settings.

When the route does something that is not a quest, such as a purchase, Quest Helper would go on pointing at the quest you left. The box says so for a short while: "Quest Helper: close Waterfall Quest". The X on its page closes it. Back at a quest, the box says which one to open.

Another plugin cannot tell Quest Helper which quest to show yet; that is proposed in [2756](https://github.com/Zoinkwiz/quest-helper/pull/2756) and [2846](https://github.com/Zoinkwiz/quest-helper/pull/2846). **Switch** already sends that request. Once Quest Helper listens, each quest opens by itself, and **Switch** takes it back to the quest of the route whenever you looked at another one.

To report a fault: a right click on **Switch** copies the last requests to Quest Helper and its answers. No name and nothing of your account is in them.

While Quest Helper guides a quest, Multi questing puts no mark on what Quest Helper marks. It only adds thin grey outlines on what comes later; "Coming targets" in the settings turns them off. To see its own steps instead, choose "Our own steps" under "Guide inside a quest" in the settings.

## What is new

See the [change log](CHANGELOG.md).

## Development

Java 11. `./gradlew test` runs the tests, `./gradlew run` starts a developer RuneLite with the plugin.

## Licence and credit

- The code is under the [BSD 2-Clause licence](LICENSE).
- The quest texts are shortened and adapted from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki), [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/). That licence, not BSD, applies to those texts.
- Some places, ids and progress numbers come from [Quest Helper](https://github.com/Zoinkwiz/quest-helper), BSD 2-Clause.
- What each teleport needs, and who or what to travel with, comes from [Shortest Path](https://github.com/Skretzo/shortest-path), BSD 2-Clause.

The notices are in `src/main/resources/com/osrsquestplanner` and on the plugin's About page. This plugin was made with the help of Claude Code. It is not made or endorsed by Jagex, RuneLite or the wiki.
