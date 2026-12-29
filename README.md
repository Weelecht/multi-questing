<p align="center"><img src="docs/logo.svg" width="112" alt="Planner Route logo: a route from point to point"></p>
<h1 align="center">Planner Route</h1>
<p align="center">Follow one planned route through many quests, step by step, inside RuneLite.</p>

Quest guides show you one quest at a time. This plugin follows a **route**: an order in which many quests are done together, so that you walk less and pick things up on the way. It shows where you are in the route, what to do now, what to bring and what comes next, and it moves on when the game shows that a step is done.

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

## How to use it

1. Copy a route made with the OSRS quest planner to your clipboard.
2. Open **Planner Route** in the side bar and press **Load route from clipboard**.
3. Follow the box. **Done** (or **Next**), **Skip**, **Back** and **Undo** are there when you need them, and you can click a line in the list to jump to it.

**Copy my account** puts your quests, skills, diaries and items on your own clipboard, so that the planner can make a route that fits. It happens only when you press the button, and the plugin sends it nowhere.

## Try it with the test route

No planner? The folder [`demo`](demo/README.md) has a **test route, for demonstration only**. It was planned for a **mock account**: a made up, mid-level ironman with half of the quests done. It is not a real player.

Open [`demo/test-route.txt`](demo/test-route.txt), press **Copy raw file**, and then **Load route from clipboard** in the plugin.

## Works well with

- [Quest Helper](https://github.com/Zoinkwiz/quest-helper): this plugin leads the route, and Quest Helper can show the steps within a quest, if its version listens to other plugins.
- [Shortest Path](https://github.com/Skretzo/shortest-path): draws the way to each step.

Both are optional.

## Development

Java 11. `./gradlew test` runs the tests, `./gradlew run` starts a developer RuneLite with the plugin.

## Licence and credit

- The code is under the [BSD 2-Clause licence](LICENSE).
- The quest texts are shortened and adapted from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki), [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/). That licence, not BSD, applies to those texts.
- Some places, ids and progress numbers come from [Quest Helper](https://github.com/Zoinkwiz/quest-helper), BSD 2-Clause.

The notices are in `src/main/resources/com/osrsquestplanner` and on the plugin's About page. This plugin was made with the help of Claude Code. It is not made or endorsed by Jagex, RuneLite or the wiki.
