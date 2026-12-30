<p align="center"><img src="docs/logo.svg" width="112" alt="Multi questing logo: a route from point to point"></p>
<h1 align="center">Multi questing</h1>
<p align="center">Multi-questing in RuneLite: do several quests at the same time, along one planned route.</p>

Most quest guides take you through one quest, then the next. This plugin is for **multi-questing**: it follows a route that has the steps of many quests in one order, so that one trip serves several quests and you travel less.

**An example**, stop 210 of the [test route](demo/README.md): one boat trip to Entrana, three quests. You see Mazion for *The Hand in the Sand*, get the fire feather for *Heroes' Quest*, and start *Enlightened Journey* with Auguste. One quest at a time, you would sail there at least once for each.

The plugin shows where you are in the route, what to do now, what to bring and what comes next. It is for **ironmen and main accounts**.

| The box on screen | The side panel |
|:---:|:---:|
| <img src="docs/box.png" alt="The box with the current step, the items it needs and the next step"> | <img src="docs/panel.png" alt="The side panel with the current stop and the list of steps"> |

## What it does

- **One step at a time.** A small box with the current step, the items for it, and whether you have them with you, in the bank or not yet.
- **Moves on by itself** when a quest's progress, a talk, a place or an item shows that the step is done. Next, Back, Skip and Undo are always there.
- **What comes next.** The next steps are numbers on the minimap and the world map.
- **Marks** the person, object, tile or item of the current step. Every kind of marking has its own switch.
- **Remembers** the route and your place in it for each account.

## What it does not do

It only shows information. It never clicks, types or changes a menu. In fights it marks nothing and gives no advice: it only says beforehand which monsters a quest asks you to face. It contacts no server.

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
| **Multi questing** | Leads the route: which quest is next, what to bring, when to go on to another quest | |
| [Quest Helper](https://github.com/Zoinkwiz/quest-helper) | Can show the steps within a quest | Multi questing shows and marks the steps itself |
| [Shortest Path](https://github.com/Skretzo/shortest-path) | Draws the way to each step, and tells which boats and teleports are on it | You still see the place on the maps and the game's arrow, but no path |

Both are optional. Shortest Path works as soon as you install it.

**Quest Helper does not follow the route yet.** For that it has to listen to other plugins, and the version on the Plugin Hub does not do so today (it is proposed in [2756](https://github.com/Zoinkwiz/quest-helper/pull/2756) and [2846](https://github.com/Zoinkwiz/quest-helper/pull/2846)). Until then Multi questing marks the steps itself, and you can open a quest in Quest Helper by hand.

## Development

Java 11. `./gradlew test` runs the tests, `./gradlew run` starts a developer RuneLite with the plugin.

## Licence and credit

- The code is under the [BSD 2-Clause licence](LICENSE).
- The quest texts are shortened and adapted from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki), [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/). That licence, not BSD, applies to those texts.
- Some places, ids and progress numbers come from [Quest Helper](https://github.com/Zoinkwiz/quest-helper), BSD 2-Clause.

The notices are in `src/main/resources/com/osrsquestplanner` and on the plugin's About page. This plugin was made with the help of Claude Code. It is not made or endorsed by Jagex, RuneLite or the wiki.
