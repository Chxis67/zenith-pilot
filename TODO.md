# To do

What comes next, in this order. A ticked box is in `main` and in the code today. An open box isn't finished, and its text says what is there already.
No dates and no promises: this is a hobby project.

"Nether branches" means `sky-portal`, `piglins` and `climb`. They have only been tried on local servers.

## Now, before anything new: the nether trip

It builds a portal, flies through the nether, builds another one and goes on in the overworld. All steps are there, but it still fails in some places.

- [ ] **Tight caves.** Get out of, and through, places that are almost too narrow to fly. Begun: it can dig its way out and remembers bad places during a trip.
- [ ] **Monsters at the portal.** Arrive among piglins, get safe, and get away. Begun on `piglins`: it fights, closes itself in, or leaves for a while.
- [ ] **Always one portal to spare.** Never use the obsidian for the way out on something else. Begun: a trip only starts with obsidian for three portals, and only builds the first one with enough for two.
- [ ] **Up from under the sea.** When the portal comes out in a cave below the sea, dig and swim up. Written on `climb`, but off, and not shown on a server yet.
- [ ] **Five whole trips in a row** on a local server without a fault.
- [ ] **The first trip on 2b2t**, while the owner watches.

## Next: the owner's own ideas

- [ ] **Highways with elytra bounce.** Fast travel along the nether highways. Nothing there yet. Trips stay away from highways on purpose now, because that is where other players are, so this needs its own safety rules.
- [ ] **A base finder in the nether.** Follow trails there, and check the places where a portal was probably used to skip ahead: more land loaded around one spot, also when the trail goes on. The stash and base check already reads chunks in every dimension. Following a trail below the nether roof and checking portals are missing.
- [x] **Come back to split trails later.** It saves the other way at a split, keeps it over restarts, and flies there when its own trail ends.
- [ ] **Never forget a split.** When it is sent to a trail far away, the old splits stay in a file, but nothing reads that file again.
- [ ] **Remember nether land on disk.** Now it forgets what it saw when a new trip begins or the program stops. With the land saved, the way back and later trips could be shorter.
- [ ] **Get obsidian from ender chests.** When it runs low on obsidian and stands somewhere safe, it puts down an ender chest it carries, mines it without Silk Touch for 8 obsidian, picks that up, and does it again until it has enough for the next portals. The trip's list of what it needs should count the ender chests too. Nothing there yet.
- [ ] **Log out at a safe spot when supplies run low**, in the overworld too. Now Discord gets a warning, and it logs out in the air when the elytras are used up. The nether branches already land first, but only in the nether.

## Later

Sorted by use: first what keeps the account alive, then what helps to find mistakes, then more independence.

### Staying alive

- [x] Goes on with its task after a kick, a server restart or a crash. ZenithProxy does the reconnecting.
- [x] Eats, changes elytras, and logs out on low health, a used totem or a fall.
- [x] Pings the owner on Discord before elytras, rockets or totems run out.
- [ ] Land by itself when it can't fly on in the overworld, instead of only logging out.
- [ ] Fill up from the shulker boxes it carries. Now it can count what is in them, but not take it out.

### Recording

- [x] A test recorder for being moved back by the server: the last 15 seconds, without coordinates. Off at first (`fly.recordMoveBacks`).
- [ ] Record every bad moment the same way: kicks, lost glides, damage, danger log-outs, with what it was trying to do. Keep coordinates out of it.
- [ ] Play such a recording back in a test, so the same mistake can't come back.
- [ ] Run the unit tests on GitHub at each change. There are over 230 in `main`, but they only run by hand.

### Trails and finds

- [x] Follows trails over crossings, gaps and zigzags, and turns back when it took the wrong one.
- [x] Suggests places to search from the map, with reasons, and marks what may only be a highway.
- [x] Doesn't report the same place twice, and leaves out what villages and other structures explain.
- [ ] Look round at a find: circle it once, see all of it, then go on with the task.
- [ ] Tell more kinds of finds apart, such as a farm, a ruin or a big base. Now there are stashes and bases, each normal or big, with the reasons.
- [ ] Mark a find as visited or wrong on the website.
- [ ] Note nether portals that it flies past, and show them on the map.

### Hunting by itself

- [ ] Pick the next suggestion by itself when a task is done, as long as the supplies are enough for it. The suggestions and the supply numbers are there, but a person has to choose.
- [ ] A list of tasks, one after the other. Now there is one at a time.
- [ ] One map of all trails: splits, ends, portals and what was already looked at. Now it has a list of splits for one trail, and the flown route.

### Website

- [x] Live position, map with chunk ages, flown and planned route, finds, suggestions, inventory, and tasks.
- [ ] Filter the finds.
- [ ] Older days and not only today: blocks, finds, elytras and rockets.

## Probably not

- **Comparing old and new chunks to see what changed:** it hunts for land it hasn't seen, so it rarely comes back to compare.
- **Changing its own strategy from statistics:** big finds are too rare to learn from, so it would mostly learn luck.
- **Several accounts sharing one hunt:** there is one account that hunts. Each account can already have its own folder and website.
- **Supply stations:** a bot that flies to the same chests again and again leads others there. Filling up from its own shulker boxes comes first.
- **One flight controller with eight modes:** each way of flying has its own code and tests, and a new one is easier to trust that way.
- **Heatmaps and flight playback on the website:** nice to look at, but they find nothing. Recordings for tests are worth more.
