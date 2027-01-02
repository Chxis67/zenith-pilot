# To do

What comes next. The owner went through the whole list on 1 January 2027. A ticked box works today. An open box isn't finished, and its text says what is there already.
No dates and no promises: this is a hobby project.

## Done: the nether trip

It builds a portal, flies through the nether, builds another one and goes on in the overworld. It is in the branch `sky-portal` and comes into `main` next.

- [x] Get out of tight caves, and dig when there is no other way.
- [x] Get away from monsters at the portal.
- [x] Five whole trips in a row, and 32 more, on local servers.
- [x] The first trips on 2b2t, while the owner watched: four of four, up to 105,000 blocks, without losing health.
- [ ] Bring `sky-portal` into `main`.

## Done: the website

In the branch `website`, which comes into `main` together with `sky-portal`.

- [x] One travel menu: click a place, choose how to get there and what to do there, and press Start.
- [x] It chooses between the nether and the overworld by itself, and says why.
- [x] What a way takes, next to what the account has, before it starts. Also in Discord, with a warning when it probably won't be enough.
- [x] The goal on the map, with what is left. Also during a nether trip, which the website can end now.
- [x] The current job in words and on the map, with how long a round or a lane takes.
- [x] Every colour on the map can be changed.
- [x] **Older days**, not only today: blocks, finds, elytras and rockets.

## Nether trips

- [x] **Save the spiral.** A trip replaces the task that was flown before. It should be kept, with a command and a button to go on with it.
- [x] **Get obsidian from ender chests.** When a trip is started with too little obsidian, it lands in the overworld, puts down an ender chest it carries, mines it for 8 obsidian, and does that again until it has enough. The list of what a trip needs should count the ender chests too. Nothing there yet.
- [x] **Look further out, never fly back to the start.** When there is no good place for the second portal near the mark, it tries places further away and flies the rest. When none works, it logs out. Now it can fly all the way back.
- [ ] **Up from under the sea.** When the portal comes out in a cave below the sea, first dig up, swim to the top and take off. Written on `under-sea`, but off. To add: eat an enchanted golden apple before it goes into the water. With the extra hearts it may take some damage from drowning, and it has more health against tridents.
- [x] **Remember nether land on disk**, use it for better ways, and show it on the website. Now it forgets what it saw when a new trip begins or the program stops.

## Hunting

- [ ] **A base finder in the nether.** Follow trails there, and check the places where a portal was probably used to skip ahead: more land loaded around one spot, also when the trail goes on. It notes what it finds and goes on.
- [x] **Skip what is already searched.** A new spiral, lanes or box leaves out the land it has searched before: it ends a lane early, or begins it later, when all of what is left there is known. Crossing a small known piece is fine when going around it would take longer. A narrow trail through unknown land doesn't count as searched. The time it says before the start counts only what is left, and a switch turns this off to search everything again. That matters when it comes back after a long time, because somebody may have built there since. So land that was seen too long ago should count as new again.
- [x] **Circle around a find once**, to see all of it, and then go on.
- [x] **Say what a find is**: a farm, a ruin, a stash or a big base. Now there are stashes and bases, each normal or big, with the reasons.
- [x] **Fewer false finds.** Each find gets a score for how sure it is, and Discord only hears about the surer ones. The rest stays on the website.
- [x] **Never forget a split.** When it is sent to a trail far away, the old splits stay in a file, but nothing reads that file again.
- [x] **One map of all trails**: splits, ends, portals and what was already looked at.
- [x] **Show nether portals** that it flies past on the map.
- [ ] **A queue of tasks**, one after the other, such as a box, then a spiral somewhere else, then a trail. Add, move and remove them on the website and with commands, also while it flies. Now there is one at a time, and a box that is done goes on with lanes beside it.
- [ ] **Pick the next place by itself** when a task is done, nothing waits in the queue and the supplies are enough. It can start from the suggestions it makes already, says on Discord what it chose and why, and can be turned off. Mostly it decides itself, and it asks on Discord when it is stuck.

## Travel

- [ ] **Highways with elytra bounce.** Fast travel along the nether highways. Trips stay away from highways on purpose now, because that is where other players are, so this needs its own safety rules.

Whether the base finder or the highways come first is decided later.

## Staying alive

- [x] **Switches for the tricks a server may stop.** Turn saving the elytra with the chestplate, and portals in the air, on and off from the website and Discord. Now that is only in the config file. Say it once on Discord when one of them has stopped working, and count the estimates without it.
- [x] **Low supplies in the overworld:** land somewhere safe, log out, and say so on Discord. Now Discord gets a warning, and it logs out in the air when the elytras are used up. In the nether it already lands first.
- [x] **Record every bad moment**: kicks, lost glides, damage and danger log-outs, with what it was trying to do. Without coordinates. Being moved back by the server is recorded already.
- [ ] Play such a recording back in a test, so the same mistake can't come back.

## Testing

- [x] **Compare versions.** Before an update, measure on the same made-up worlds whether it flies and follows trails better or worse than the version before.

## Control from other programs

- [ ] **An API**, so that another program can read what the bot sees and give it tasks. An AI agent could then plan where to search. It gets its own key with its own rights, for reading only at first. The bot keeps flying and staying safe by itself, and no order from outside can turn its safety rules off.

## Low priority

- [ ] **From a review by a visitor, January 2027:** fixed versions for the build instead of "the newest" and snapshots, so the same code always gives the same file. Save a task from one moment, all its values together. Split the biggest files (`GroundWork`, `TrailBrain`) when they are changed anyway. A limit for the queue of work on the disk.
- [ ] Fill up from the shulker boxes it carries. Now it can count what is in them, but not take it out.
- [ ] Several accounts that hunt together, and that can also be controlled one by one. Each gets its own area, and they tell each other what was searched, so that nobody searches the same land twice. Each account can already have its own folder and website, but it has only been used with one.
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
- **Graphs of the server over time (Prometheus):** made for people who run many bots.
- **Heatmaps and flight playback on the website:** nice to look at, but they find nothing. Recordings for tests are worth more.
