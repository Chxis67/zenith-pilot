# To do

What comes next. The owner went through the whole list on 1 January 2027. A ticked box works today. An open box isn't finished, and its text says what is there already.
No dates and no promises: this is a hobby project.

## Done: the nether trip

It builds a portal, flies through the nether, builds another one and goes on in the overworld. It is in the branch `sky-portal` and comes into `main` next.

- [x] Get out of tight caves, and dig when there is no other way.
- [x] Get away from monsters at the portal.
- [x] Five whole trips in a row, and 32 more, on local servers.
- [x] The first trips on 2b2t, while the owner watched: three of three, up to 55,000 blocks, without losing health.
- [ ] Bring `sky-portal` into `main`.

## First: the website

- [ ] **One simple travel menu.** Click a place on the map, choose how to get there (overworld or nether) and what to do there (spiral, circle or straight on), and press Start. Now the "Nether trip" button only counts.
- [ ] **Choose the way by itself.** Give it only a place: a long way goes through the nether when it has what that takes, a short one over land, and it says which and why. The owner can still choose. Now the command has to say `nether`.
- [ ] **The current job.** See what it is working on, in words and on the map: a marked box with how much is done, a spiral, a trail it follows, or a place it flies to.
- [ ] **What it takes, before it starts.** The same menu shows how many rockets, elytras and other things the whole way needs, next to what the account has. That exists for nether trips, but not for long flights and spirals. Discord shows it too, and warns when it probably won't be enough.
- [ ] **The goal on the map.** A marker, a line from the bot to it, also while it is in the nether, and how far and how long is left.
- [ ] **Change every colour.** New, old and 1.12 chunks, trails, routes, finds and everything else on the map.
- [ ] **Older days**, not only today: blocks, finds, elytras and rockets.

## Nether trips

- [ ] **Save the spiral.** A trip replaces the task that was flown before. It should be kept, with a command and a button to go on with it.
- [ ] **Get obsidian from ender chests.** When a trip is started with too little obsidian, it lands in the overworld, puts down an ender chest it carries, mines it for 8 obsidian, and does that again until it has enough. The list of what a trip needs should count the ender chests too. Nothing there yet.
- [ ] **Look further out, never fly back to the start.** When there is no good place for the second portal near the mark, it tries places further away and flies the rest. When none works, it logs out. Now it can fly all the way back.
- [ ] **Up from under the sea.** When the portal comes out in a cave below the sea, first dig up, swim to the top and take off. Written on `climb`, but off, and not tested enough.
- [ ] **Remember nether land on disk**, use it for better ways, and show it on the website. Now it forgets what it saw when a new trip begins or the program stops.

## Hunting

- [ ] **A base finder in the nether.** Follow trails there, and check the places where a portal was probably used to skip ahead: more land loaded around one spot, also when the trail goes on. It notes what it finds and goes on.
- [ ] **Circle around a find once**, to see all of it, and then go on.
- [ ] **Say what a find is**: a farm, a ruin, a stash or a big base. Now there are stashes and bases, each normal or big, with the reasons.
- [ ] **Never forget a split.** When it is sent to a trail far away, the old splits stay in a file, but nothing reads that file again.
- [ ] **One map of all trails**: splits, ends, portals and what was already looked at.
- [ ] **Show nether portals** that it flies past on the map.
- [ ] **A list of tasks**, one after the other. Now there is one at a time.
- [ ] **Pick the next place by itself** when a task is done and the supplies are enough. Mostly it decides itself, and it asks on Discord when it is stuck.

## Travel

- [ ] **Highways with elytra bounce.** Fast travel along the nether highways. Trips stay away from highways on purpose now, because that is where other players are, so this needs its own safety rules.

Whether the base finder or the highways come first is decided later.

## Staying alive

- [ ] **Switches for the tricks a server may stop.** Turn saving the elytra with the chestplate, and portals in the air, on and off from the website and Discord. Now that is only in the config file. Say it once on Discord when one of them has stopped working, and count the estimates without it.
- [ ] **Low supplies in the overworld:** land somewhere safe, log out, and say so on Discord. Now Discord gets a warning, and it logs out in the air when the elytras are used up. In the nether it already lands first.
- [ ] **Record every bad moment**: kicks, lost glides, damage and danger log-outs, with what it was trying to do. Without coordinates. Being moved back by the server is recorded already.
- [ ] Play such a recording back in a test, so the same mistake can't come back.

## Low priority

- [ ] **From a review by a visitor, January 2027:** fixed versions for the build instead of "the newest" and snapshots, so the same code always gives the same file. Save a task from one moment, all its values together. Split the biggest files (`GroundWork`, `TrailBrain`) when they are changed anyway. A limit for the queue of work on the disk.
- [ ] Fill up from the shulker boxes it carries. Now it can count what is in them, but not take it out.
- [ ] Several accounts that hunt together, and that can also be controlled one by one. Each account can already have its own folder and website, but it has only been used with one.
- [ ] Run the unit tests on GitHub at each change. Now they only run by hand.

## Works already

- [x] Goes on with its task after a kick, a server restart or a crash. ZenithProxy does the reconnecting.
- [x] Eats, changes elytras, and logs out on low health, a used totem or a fall.
- [x] Pings the owner on Discord before elytras, rockets or totems run out.
- [x] Follows trails over crossings, gaps and zigzags, and turns back when it took the wrong one.
- [x] Saves the other way at a split, keeps it over restarts, and flies there when its own trail ends.
- [x] Suggests places to search from the map, with reasons, and marks what may only be a highway.
- [x] Doesn't report the same place twice, and leaves out what villages and other structures explain.
- [x] Website: live position, map with chunk ages, flown and planned route, finds, suggestions, inventory, and tasks.

## Probably not

- **Filtering the finds and marking them as visited:** the owner doesn't need it.
- **Comparing old and new chunks to see what changed:** it hunts for land it hasn't seen, so it rarely comes back to compare.
- **Changing its own strategy from statistics:** big finds are too rare to learn from, so it would mostly learn luck.
- **Supply stations:** a bot that flies to the same chests again and again leads others there. Filling up from its own shulker boxes comes first.
- **One flight controller with eight modes:** each way of flying has its own code and tests, and a new one is easier to trust that way.
- **Heatmaps and flight playback on the website:** nice to look at, but they find nothing. Recordings for tests are worth more.
