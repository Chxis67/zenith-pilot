# Our bot and Baritone in the nether: full review

_Tested on 31 December 2026 on a local server. Whole trips with fortresses, flown on a second test server the same evening, still found faults of our own in low caves with piglins; those are being fixed for v1.0._

**In short:** in 46 pairs over the same land, our bot arrived 46 times and Baritone 32 times, with 7 deaths. When both arrive they are about equally fast and use about the same number of rockets. I recommend copying nothing from Baritone's steering. One of its ideas is worth building: remembering land on disk.

All numbers were recounted from the raw flight files. 

## 1. How it was tested
- **Server:** Paper 1.21.4 with GrimAC 2.3.75 on this PC, hard, normal mobs, view distance 8 chunks. Every flight got a fresh copy of the same world, so all land was new.
- **Ours:** the plugin at commit 8a053ee, with only a test command added and the flight code unchanged. It ran without a screen.
- **Baritone:** 1.5.0 for Minecraft 1.21.11, joining through ViaFabricPlus, at a steady 59 to 60 FPS.
- **Lag:** about 100 ms ping for both, and one row without lag. Server ticks took 1 to 6 ms.
- **Kit:** 5 elytras, 5 stacks of rockets, 4 totems (1 in the offhand), apples, food, netherite armour.
- **Places:** 42 different starts and goals, 401 to 2,995 blocks apart. Arrived means within 48 blocks.
- **Measuring:** my own server plugin logged every tick the same way for both.

**Baritone's settings**

| Setting | Careful (46 flights) | The user's own (8 flights) |
|---|---|---|
| elytraAutoJump | on | off |
| elytraFireworkSpeed | 1.2 | 1.0 |
| elytraConserveFireworks | off | on |
| Terrain prediction | off | off |
| elytraMinimumAvoidance | 0.2 | 0.2 |

**What makes it unfair**
- *Against Baritone:* it doesn't refill the offhand totem. In all 7 deaths it still had 3 totems in the bag, so an auto-totem mod would have saved some. It also played through a version translator.
- *Against Baritone:* I let it start by itself. With the user's settings it began in the air instead.
- *For Baritone:* its takeoff was free of other players, and I counted it as arrived before its landing.
- *Limits for both:* this is not 2b2t's land, anti-cheat or load.

## 2. Results (ours / Baritone, careful settings)

| Kind of flight | Pairs | Arrived | Deaths | Totems used | Wall hits | Wall and fall damage | Flights touching lava | Lava and fire damage |
|---|---|---|---|---|---|---|---|---|
| Mixed land | 8 | 8 / 6 | 0 / 0 | 0 / 2 | 0 / 17 | 0 / 52 | 0 / 1 | 0 / 9 |
| Basalt deltas | 6 | 6 / 6 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 |
| Lava seas | 6 | 6 / 6 | 0 / 0 | 0 / 0 | 0 / 3 | 0 / 5 | 0 / 0 | 0 / 0 |
| 8x lava springs | 6 | 6 / 5 | 0 / 1 | 0 / 1 | 0 / 18 | 0 / 39 | 0 / 4 | 0 / 61 |
| Narrow starts | 7 | 7 / 3 | 0 / 2 | 0 / 2 | 4 / 36 | 11 / 97 | 0 / 1 | 0 / 16 |
| Ghasts near | 5 | 5 / 3 | 0 / 1 | 0 / 2 | 0 / 9 | 0 / 30 | 0 / 2 | 0 / 24 |
| Late land | 4 | 4 / 2 | 0 / 1 | 0 / 1 | 0 / 30 | 0 / 64 | 0 / 1 | 0 / 4 |
| No lag | 4 | 4 / 1 | 0 / 2 | 0 / 2 | 0 / 30 | 0 / 49 | 0 / 1 | 0 / 11 |
| **Total** | **46** | **46 / 32** | **0 / 7** | **0 / 10** | **4 / 143** | **11 / 337** | **0 / 10** | **0 / 125** |

Damage is in health points (20 is a full bar).

| Kind of flight | Median time (s) | Detour | Rockets per 1,000 blocks | Durability per 1,000 blocks |
|---|---|---|---|---|
| Mixed land | 105 / 94 | 1.30 / 1.27 | 9.5 / 10.3 | 9.4 / 10.9 |
| Basalt deltas | 38 / 38 | 1.23 / 1.34 | 11.9 / 10.4 | 10.2 / 10.8 |
| Lava seas | 90 / 83 | 1.25 / 1.24 | 9.3 / 9.1 | 10.5 / 8.7 |
| 8x lava springs | 106 / 112 | 1.37 / 1.25 | 10.5 / 11.1 | 12.4 / 10.7 |
| Narrow starts | 32 / 38 | 1.51 / 1.29 | 14.1 / 22.7 | 10.5 / 18.8 |
| Ghasts near | 105 / 98 | 1.18 / 1.08 | 9.4 / 9.0 | 10.8 / 9.9 |
| Late land | 340 / 185 | 1.68 / 2.54 | 17.9 / 16.2 | 43.2 / 21.7 |
| No lag | 103 / 68 | 1.19 / 1.07 | 10.1 / 10.2 | 9.9 / 11.3 |

Times and detours only cover flights that arrived, and Baritone's failed ones were often the long or hard ones. So the fair comparison is pair by pair.

**The 30 pairs where both arrived, without late land:**
- Ours was quicker in 17 of 30, typically by 2 seconds. That is a tie.
- Added up, ours flew 5% farther (71,886 against 68,487 blocks) and took 2% longer.
- Rockets 516 / 511 and durability 548 / 533: no real difference.

**Move-backs and anti-cheat:** none on ours. Baritone was moved back 18 times, all in late land. GrimAC flagged it 123 times for its way of turning (AimModulo360), twice for Simulation and once for AntiKB.

**The user's own settings (first 8 mixed places):** 5 of 8 arrived, no deaths, 1 totem used, 22 wall hits, 1 lava touch. The careful settings got 6 of 8 there and ours 8 of 8.

**How sure is it?**
- *Arriving:* very sure. In 14 pairs only ours arrived, in none only Baritone. By chance that would happen about once in 8,000 times. Two of its failures repeat a place, but 12 different places against 0 is still about 1 in 2,000.
- *Baritone's true rate* in this mix of land is somewhere between 54% and 82%. Ours is probably above 93%, not certainly 100%.
- *Speed, rockets, durability:* no difference shown, except in late land (only 4 pairs).
- *Each single kind of land:* too few flights to stand alone.
- *User's settings against careful:* 5 of 8 against 6 of 8 says nothing.

## 3. Who does what better

**Baritone**
- **Late land, when it survives:** place mixed 28 took it 101 s, ours 228 s. Ours stands still until land arrives, which costs time and about twice the durability. But Baritone only arrived in 2 of 4.
- **Sometimes a shorter way:** at place basalt 5 it flew a detour of 1.43, ours 2.77.

**Ours**
- **Getting out of tight caves:** 7 of 7 against 3 of 7. At narrow 1 ours arrived in 32 s, while Baritone died after 10 s.
- **Falling lava:** in the spring row ours never touched any, Baritone did in 4 of 6 flights. Example: springs 5.
- **Dead ends:** at mixed 6 ours arrived in 124 s. Baritone failed there with both settings.
- **Starting:** about 0.6 s to take off against about 2.3 s, and it never refused.

**The one weak spot I saw in ours:** in 4 of the 7 narrow starts it bumped a wall once in the first 4 seconds, for 1 to 3 health points. Not dangerous.

## 4. The user's three claims

**"It lands by accident and just stands there": true.**
- 12 unplanned landings in 8 of 46 flights. In 3 of them it never got away, even with careful settings. With the user's settings it happened in 2 of 8.
- **Why it comes down:** mostly it finds no way on ("Failed to compute next segment"), hits walls, loses speed and falls.
- **Why it stays:** with elytraAutoJump off (the default, and the user's setting) it only waits for the player to fall. With it on, it can still fail when there is no room above.

**What helps, 28 landings forced by my test:**

| | Goes on by itself | Typing `#elytra` again | Jumping by hand |
|---|---|---|---|
| elytraAutoJump off | 0 of 15 | 0 of 15 | 15 of 15 |
| elytraAutoJump on | 13 of 13 | not needed | not needed |

- **At once:** press space, and space again while falling. Baritone then takes over.
- **For good:** `#set elytraAutoJump true`. But in a tight cave it took off once and killed itself on the walls. Walk or dig into the open first.
- **"Failed to compute path to destination" (3 places):** typing it again never helped, 5 tries each. Turning elytraAutoJump off and jumping by hand worked at 2 of 3 places. Starting 12 to 24 blocks away worked in 5 of 9 tries.
- My landings mostly had plenty of room above. Real ones are often tighter.

**"It flies into lava": true.** 10 of 46 flights, 6 of them among the 40 in normal land.

**"Lava from the roof": supported.** In 8 of those 10 flights the lava was well above the lava sea (y 40 to 84). I didn't record whether it was flowing at that moment.

**How the 7 deaths happened**

| Flight | After | What happened |
|---|---|---|
| Narrow 1 | 10 s | Took off in a tight cave and hit the walls until dead |
| No lag, mixed 23 | 16 s | The same, right after the start |
| Springs 0 | 80 s | Two lava touches, burning, then walls in a dead end |
| Ghasts, mixed 21 | 88 s | Fell into the lava sea after 17 s, later hit walls |
| No lag, mixed 21 | 96 s | Same lava sea, then landed and was killed by a piglin |
| Narrow 0 | 113 s | Lava five times, three landings, walls |
| Late land, mixed 26 | 212 s | Walls and falls 76 blocks from the goal |

The other 7 failures were 3 landings for good (mixed 6, narrow 2, late mixed 25) and 4 refused starts at 3 places (mixed 7, narrow 4, mixed 22 twice).

## 5. What we can learn

**Why our way is sometimes much longer.** I saved the land around four of the long detours and ran our real route search on it:

| Place | Ours flew | Baritone flew | Safe short way that existed | Our search, seeing 8 chunks | Our search, knowing all land |
|---|---|---|---|---|---|
| Lava 3 | 2,984 | 2,067 | 1,831 | 3,338 | 2,127 |
| Basalt 5 | 2,384 | 1,233 | 1,160 | 2,591 | 1,334 |
| Mixed 0 | 3,194 | 2,690 | 2,581 | 3,707 | 2,778 |
| Springs 1 | 4,793 | 3,401 | 2,820 | 12,054 | 2,396 |

"Safe" means at least 4 blocks from walls and 6 from lava; for springs 1 only 2 and 5 was possible. The search columns are blocks along its 4-block grid, so a bit longer than real flight.

- In the first three places the short way costs **no** safety. Our caution isn't the reason; the bot simply can't see the dead end yet.
- Baritone didn't know more either: its cache was wiped and it saw equally far. It took a luckier fork, and flew closer to walls and lava.
- In lava 3 and basalt 5, other costs in our search changed little (8% at most).

**Worth doing, in order**
1. **Remember seen land on disk** (Baritone has such a cache). Our route search starts empty each flight. *Gain:* large on ways flown before, such as the way back or after a restart; none on new land. *Size:* medium. *Test:* fly the same routes twice.
2. **Make low flight cheaper in the search.** *Gain:* unsure. In mixed 0 the way fell from 3,707 to 2,876, but closer to lava, and the other two places didn't change. *Size:* small. *Test:* only in the simulator over many random places, with lava and wall contacts staying at zero.
3. **Fly slower towards missing land instead of standing still.** This is my own idea from the late-land row, not Baritone's. *Gain:* unknown. *Size:* medium.

**Don't take over**
- Flying on into land that hasn't loaded: that is where its 18 move-backs came from.
- Its steering near walls, and its handling of lava only once it's there.
- Its rocket saving: rocket use is already equal.
- Terrain prediction from the seed: Baritone's own help says it doesn't work for new nether land on 2b2t.

## 6. Not tested, mistakes and corrections

**Not tested:** 2b2t itself, flights over 3,000 blocks, other players, little gear or no armour, Baritone with auto-totem, and Baritone with a cache of known land. The planned second round was dropped.

**Flights left out**
- Our basalt 4: my setup let the bot stand beside a skeleton before the order came, and it logged out. The repeat arrived.
- Our late mixed 26 and 27: cut off by my own time limit while still getting nearer. I raised the limit and both repeats arrived. Late mixed 26 was also cut once by the pause.
- All tries before our proxy got a fresh copy for each flight.

**Corrections to my earlier messages**
- The ping was about 100 ms, not 120.
- I first wrote that Baritone was quicker. Pair by pair it is a tie.
- "No damage on our side" was wrong once the narrow starts were flown.
- Early on I stopped processes by name instead of by id. By their files, nobody else's work was running then.
