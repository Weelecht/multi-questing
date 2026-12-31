<p align="center"><img src="docs/logo.svg" width="112" alt="Multi questing logo: one bright route through a web of places"></p>
<h1 align="center">Multi questing</h1>
<p align="center">Multi-questing in RuneLite, together with Quest Helper: do several quests at the same time, along one planned route.</p>

Quest Helper takes you through one quest, then the next. This plugin is for **multi-questing**: it follows a route that has the steps of many quests in one order, so that one trip serves several quests and you travel less.

**It works together with [Quest Helper](https://github.com/Zoinkwiz/quest-helper).** Quest Helper guides you inside each quest. Multi questing tells you which quest to open now, how far to do it, when to switch to another one, what to bring and how to get there.

The plugin shows where you are in the route, which quest to do now and up to which point, what to bring and what comes next. It is for **ironmen and main accounts**.

## From quest to quest

Stop 196 of the [test route](demo/README.md) is one trip to Rellekka that serves three quests. You do the first part of *Olaf's Quest*, go to the iceberg with Larry for *Cold War*, and then start *The Fremennik Isles*. One quest at a time, you would go there at least once for each.

<img src="docs/switch.png" alt="The box on screen in four pictures: Olaf's Quest up to a point, the Switch button lit because it is time for Cold War, Cold War with its items in the bag, then The Fremennik Isles">

The box says how far to go in each quest, with the place and the person in cyan. When it is time for another one, **Switch** lights up. At other times that button is **Stuck**: it finds your place again when the route is not where you are.

### The folded box

Press **-** and the box becomes one line, so that you see more of the game. Press **+** to open it again.

<img src="docs/folded.png" alt="The box on screen in three pictures: open, folded to one line with the quest's name and two buttons, and folded with a red border at a dangerous step">

- One line has the quest's name, **Stuck** or **Switch**, and **+**.
- The route goes on as usual: steps are ticked, and the path and the outlines stay.
- **Stuck** and **Switch** still glow when they need you.
- **A red border means that the current step is dangerous.** Open the box to see why. The border goes away after that step.
- It stays folded until you open it. You can choose a key for it in the settings: "Key to fold the box".

### The order of the tasks

The side panel has everything in the order to do it: how to get there, what to buy or make first, the bank, and then the steps of each quest.

<p align="center"><img src="docs/order.png" alt="The side panel at stop 196: travel, buy first, make first, bank, Olaf's Quest, then Cold War"></p>

## What it does

**Do several quests at once, on one route.** The route can hold every quest in the game, over 200, in an order that saves travel and training. Do them all, or only the ones you choose.

- **Quests:** which quest to do now, how far, and when to switch
- **Quest Helper:** guides you inside each quest; **Switch** takes it to the right one
- **Progress:** follows the game and moves on by itself; **Stuck** finds your place when it does not
- **Small on screen:** the box folds to one line, with a red border at a dangerous step
- **Path:** an orange line to the next step, with who to travel with outlined
- **Items:** what to buy, gather or make first, and where
- **Bank:** what to take out, what to put away, what you need later. The bank opens with only the things to take out (needs RuneLite's Bank Tags)
- **Before you go:** coins, teleports and free inventory places
- **Marks:** where quests start, what to use, and what comes next

### About how much time it saves

A new account doing every quest, against the same quests one at a time in the wiki's recommended order:

| | Ironman | Main |
|---|---|---|
| **Questing only** (you have the levels) | about 10 hours of travel, 34% | about 4 hours of travel, 22% |
| **Complete** (with the training quests need) | about 35 hours of travel and training, 10% | about 16 hours of travel and training, 8% |

These are estimates from a simple model, not real play time. Talking and cutscenes are not counted. An account with quests already done saves less.

## What it does not do

It only shows information. It never clicks, types or changes a menu. In the fights of a quest it marks nothing and gives no advice: it only says beforehand which monsters a quest asks you to face. Where the route sends you to kill a monster for an item, it outlines the monsters that drop it, and the item once it lies on the floor; how to fight is left to you. It contacts no server.

## How it works, from your account to your route

The route is made outside the game, by a planner.

> **The planner is not public yet.** It is a separate tool, meant to be open source, and will be linked here once it is public. Until then, use the [test route](#try-it-with-the-test-route).

1. In RuneLite, open your bank once, so that the plugin knows what is in it. Then open **Multi questing** in the side bar and press **Copy my account**.
2. Paste that text into the planner.
3. The planner makes a route for that character: the quests you have left, from the levels and items you have.
4. Copy the route in the planner.
5. Back in RuneLite, press **Load route**.
6. Follow the box. **Done** (or **Next**), **Skip**, **Back** and **Undo** are there when you need them, and you can click a line in the list to jump to it.
7. For another route: copy it and press **Load route** again. It takes the place of the old one and keeps the ticks that fit. To start clean, press **Remove this route** on the **About** tab first.

**Copy my account** puts your quests, skills, diaries, items, position and character name on your own clipboard. It happens only when you press the button, and the plugin sends it nowhere.

The planner tries many orders and keeps the shortest route it finds. That is a good route, not a proven best one. Its times are estimates from a simple model, not real play time.

### Ironmen and mains

- **Ironman:** nothing comes from the Grand Exchange. The planner looks for each item on the ground, in shops, from monsters or by making it, and uses a teleport item only once you can make it or have it in your bank.
- **Main:** what is not close to the route can come from the Grand Exchange, and the planner counts on you having the usual teleport items.

## Try it with the test route

This is the way to try the plugin today. The folder [`demo`](demo/README.md) has a **test route, for demonstration only**. It was planned for a **mock account**: a made up, mid-level ironman with half of the quests done. It is not a real player.

Open [`demo/test-route.txt`](demo/test-route.txt), press **Copy raw file**, and then **Load route** in the plugin.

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

To report a fault: a right click on **Switch** or **Stuck** copies the last requests to Quest Helper and its answers. No name and nothing of your account is in them.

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
