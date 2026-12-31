# Change log

## 1.3, 31 December 2026

**Quest Helper**

- New button in the side panel: "Pause the route" and "Go on with the route". The route never pauses by itself.
- A quest that you open in Quest Helper by hand stays open while the route goes on. **Switch** takes you back. So does the next step of the route, but not in a fight and not while you make progress in that quest.

**Items**

- What you have made is known. With the Ardougne knight helm in hand, nothing asks for the steel full helm and the red dye again. The same for 92 steps of 62 quests.
- Something to wear says "wearing" or "put it on". Things worn together are one line.
- A tool in your bank is taken out, not bought. Any pickaxe or axe counts, and so does any lantern, bow, crossbow or kind of nails where the quest takes any.
- Gathering says which tool to use and what to wear. Fishing spots and patches with weeds are outlined.
- What the route has no way planned for is a step of its own, "Not planned", with what is known about getting it.

**Bank and inventory**

- "Does not fit in one go" is said less often and is right more often. Copy the route to the plugin again to get this.
- What the route puts away at a bank is marked to go, also when its quest is still open. Tools that the route keeps for later are not.
- More of one thing than an inventory holds, such as 40 pots, is said where you pick it up.
- A teleport item for the way to a fairy ring, such as the Ardougne cloak, is checked and marked in the bank like the others.

**Fixed**

- Steps that were ticked too early in 13 quests: Ernest the Chicken, Hazeel Cult, Temple of Ikov, A Shell of a Friend, A Night at the Theatre, In Search of the Myreque, Enlightened Journey, Beneath Cursed Sands, Rune Mysteries, What Lies Below, The Path of Glouphrie, Perilous Moons and Enakhra's Lament.

**README and test route**

- New pictures: the order of the tasks, and the box going from quest to quest.
- The list of features is shorter, with about how much time a route saves.
- A new test route.

## 1.2, 31 December 2026

**Quest Helper**

- New **Switch** button: takes Quest Helper to the quest of the route. It pulses when it is time to press it, never in a fight. With the Quest Helper on the Plugin Hub it copies the quest's name for the search box.
- The box says when to open a quest in Quest Helper, from the start of the journey to it, and when to close it because the route does something else.
- Miniquests are guided by Quest Helper too, and so are diary tasks that it can show.
- New setting "Open Quest Helper's page". Like opening and closing quests by itself, it needs a Quest Helper that listens to this plugin. The one on the Plugin Hub does not do that yet.
- A right click on **Switch** copies a short report for finding faults, with nothing of your account in it.

**Progress**

- Quest steps and diary tasks that the game shows as done are ticked, and a quest that is under way goes on from where you are. "I am here" on a step sets it by hand.
- Many more parts of quests end by themselves.
- Fixed: some steps were ticked too early in Desert Treasure II, Dragon Slayer II, Sins of the Father, Temple of the Eye, The Fremennik Isles, Monkey Madness I and One Small Favour.
- Goblin Diplomacy: each goblin mail is counted when you take it, in any order.

**Bank and inventory**

- New **Items** part in the side panel: what you need now, what you need later and in how many steps, what can be banked and what you are done with.
- With the bank open, what can be put away has an orange frame.
- Bank visits are steps of their own, with what to take out and what to put away.
- What you own is not asked for again. With 3 of 5 in the bank, only 2 are asked for.
- The box says how many places to keep free, and warns when a stretch does not fit in one go.

**Getting and making items**

- Making an item is a step of its own, with which item to use on which. Both are outlined.
- Crates, bushes and farming patches are outlined, with what to do and the tool needed.
- For an item from a monster, the monsters that drop it are outlined, and so is the drop on the floor.

**Travel and marks**

- Our path is an orange line, in the world and on both maps. The colour is a setting.
- Who or what to travel with is outlined, with the destination to choose.
- Where a quest starts, the person or place is outlined in blue.
- What the next steps need has a thin grey outline when it is near.
- Teleports say whether their runes or item are with you, in the bank or missing.
- The box says when to take a dramen or lunar staff for fairy rings.

## 1.1, 30 December 2026

**Quest Helper leads inside a quest**

- The box shows one part of a quest, "Until: ...", and stays the same until that part is over. It no longer changes to our own steps in between when Quest Helper does not answer.
- The sentence "Quest Helper does not show this quest, so these are our own marks" is gone.
- When you look at another quest in Quest Helper, the route waits and still shows the part you were on.
- Each diary task is a step of its own, with its own words and place.
- What a quest hands out on the spot is left to Quest Helper and is no longer on the list to bring.

**Buying and getting items**

- Buy first: what a step needs is bought or picked up before it. The path leads to the shop and the seller is outlined. The way to the step itself shows once you carry the item.
- In a shop, the items to buy are outlined with how many more you need. It says when the shop has too few.
- What you already have in the bank is taken out, not bought again.
- Coins: the box says about how many coins the coming purchases, fares and fees take before the next bank. In the bank the coins are marked until you carry enough.
- Prices and fares are in routes copied from now on. Older routes, the test route in this repository among them, still work, without them.

**Side panel**

- A long route scrolls inside the panel. It no longer changes the size of the RuneLite window.

**Other**

- New logo and a shorter description.
- The About page lists the licence of Shortest Path, for the data on teleports.

## 1.0, 30 December 2026

- First version: follow one planned route through many quests, with a box, marks in the game, numbers on the maps and a list of steps.
