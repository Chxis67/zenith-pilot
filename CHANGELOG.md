# Versions

Each version that flew on 2b2t for a longer time has a tag and a release with the finished jar. "Jar" is the start of its sha256.
How to go back to one of them: [docs/UPDATE-AND-ROLL-BACK.md](docs/UPDATE-AND-ROLL-BACK.md).

## Not out yet: v1.0, the nether

Branches `sky-portal` (joins everything), `monsters`, `climb`. Finds a place, builds a portal in the air or on the ground, flies through
the nether, comes out near the mark and flies on. It goes on the account when five whole test trips in a row are clean.

- Makes the obsidian for a trip by itself: it lands, mines some of the ender chests it carries and then begins the trip (`fly.enderChests`). Off at first, and not tried on a real server.
- One travel card on the website: overworld or nether, and what to do there. The nether trip starts from it, and "Automatic" chooses the way itself and says why.
- It shows what the way takes before the start, also for the overworld, and a realistic "usually" time for the nether. `.pilot goto` says it too, and it warns once when it probably won't last.
- The goal is on the map, with a line to it and what is left. A running nether trip can be ended from the website.
- "Current job" on the website: what the bot works on, how far that is, and the same on the map.
- A spiral, lanes or an unfinished box that something else replaces is kept with its spot. `.pilot saved` and the website list the last five, and `.pilot continue` or "Go on with it" goes on with one. It never goes back by itself. `.pilot continue [number] nether` goes there through the nether.
- New spirals, lanes and boxes leave out land that is already searched, as far as that makes the way shorter. It can be turned off for each one, for all new ones and for the one it flies now, and land stops counting as searched 12 months after it was seen first. What was started or kept before this version stays as it was.
- Every colour on the map can be changed, under "Layers".
- Nether portals are on the map, as purple chunks. The bot notes those it sees, and the ones XaeroPlus knows can be added.
- Changing between overworld and nether on the map goes to where the bot is.
- Saving the elytra with the chestplate and building portals in the air can be turned off, on the website and with `.pilot swap off` and `.pilot airplace off`. What a way takes counts with that.
- Splits of older trails aren't forgotten any more. `.pilot splits` and "Saved splits" on the website list them all, with how far away they are and when they were seen, and `.pilot splits follow <number>` or "Follow it" goes to one. One that was followed disappears. A trail that is left for something else is in the same list. By itself it only goes to an old one within 20,000 blocks, when its own trail has ended.
- "Followed trails" on the map: every trail it followed from this version on, which way, where it was found, which splits were taken, where it ended, and what is still open. A click on an open split can follow it. Of older trails it shows what their files still hold.
- It says what a find is: a stash, a base, a farm or a ruin, or "Unknown build" when that isn't clear. Each one big or not, as before.
- Each find has a score from 1 to 100 for how sure it is, with its points in the notes. Discord only hears about those from 40 on, which every big one gets. `.pilot finds discord <score>` or the website changes that. Everything is still on the website.
- What is probably natural is on the website too, as "Maybe a stash". Before this it was only in `finds.txt`.
- It flies once around each stash and base that it reports, adds what it saw to the notes, and goes on at the same spot. `.pilot circle off` or the website turns it off.
- "Earlier days" under "Today" on the website: blocks, finds, and elytras and rockets used on each day. Days are kept from this version on, for a year.
- A nether trip without a place for the second portal near the mark looks further out instead of flying back to the start, and flies the rest. When nothing works it lands in the nether, logs out and says where it stands.
- Low on rockets or elytras in the overworld it lands at a good place first and then logs out, with one message. Before this it left in the air when the last elytra was used up. Only with work on the ground turned on.
- It records bad moments: the 45 seconds before a kick, a danger log-out, lost health, a lost glide, a totem, or a landing or portal that failed, without coordinates and names. `.pilot moments` lists them, the website shows the newest, and `.pilot moments off` turns it off.
- One message when saving the elytra has clearly stopped working, instead of one for each long rest.
- It writes down the nether land it sees on a trip, and can choose its way by it on the next one. Using it is off at first (`.pilot remember on`, or on the website), because it has only flown in made-up worlds and made copies of the nether. "Remembered land" under "Layers" on the website shows it.
- What is saved of a task is always from one moment. Before this, Zenith stopping in the middle of an order could, very rarely, leave a mix of the old and the new one, such as a place in the wrong dimension, or a paused task that flew on.
- When the disk hangs, at most 5,000 pieces of work wait for it, and of whole files such as the task only the newest. Finds and notes beyond that are lost, and the log says so once. Before this it could fill the memory.
- For us: the build uses fixed versions, and the same code always gives the same jar: [how to build it](README.md#build-it).
- Out of a cave under the sea it can dig up to the water, swim to the top and take off there, instead of going back through the portal (`fly.seaUp` in the config file). Off at first, because it has only been flown on a local test server. Right before it opens the way into the water it eats an enchanted golden apple, if it has more than 8. With the extra hearts it goes on past a drowned, but not past a guardian, and may take a little damage from drowning.
- For us: `tools/compare-versions.sh` flies two versions through the same made-up worlds before an update and says whether the new one got worse: [how to use it](docs/COMPARE-VERSIONS.md).

## v0.11 (2027-01-01, jar d562fe7027fe7e41)

- The website draws where trails of old chunks likely run between the lanes. Only a picture, nothing flies by it.
- Tried by hiding every second lane of real land: 892 of 942 "likely" lines ran within 100 blocks of a real trail, and 58 of 83 "maybe" lines.
- Never opens the elytra in a hop, or with a ceiling right above it. In a small cave that ended in hits against the ceiling and a log-out.

Known problem: in a cave with a high ceiling it can still fly into it when it falls a long way.

## v0.10 (2026-12-31, jar 23e71fac78628b6b)

- Gains height along every line and in every direction, also while land comes slowly. Below coordinate 0 it looked at the wrong chunk before.
- In local tests v0.9 stood still on those lines for 53 to 150 of about 2,200 ticks, this version for none.
- 72 forced teleports on a local server: no kicks, no lost glides, and the elytra wears the same as in v0.9.

## v0.9 (2026-12-31, jar 032a029c95779c79)

- Starts the glide again when the server never confirmed it, so a stop doesn't end in a fall or a worn elytra.
- Never climbs into land that is too short. That got the account kicked for floating.
- Test with 32 stops in a row at 120 ms ping: 71 durability lost, v0.8 lost 940.

Known problem: along some lines below coordinate 0 it gains no height while land comes slowly. Fixed in v0.10.

## v0.8 (2026-12-30, jar 4a8b34f344bb36ac)

- A Discord ping before elytras, rockets or totems run out.
- `.pilot today` and a daily summary at 20:00.
- Looks around less often while standing still, which wears the elytra less.

## v0.7 (2026-12-30, jar a7e459116d841d8c)

- The new trail follower: stays on its own trail at crossings and turns back when it took the wrong one.
- Suggestions for where to search, on the website and with `.pilot suggest`.
- The inventory on the website looks like the game's own.
- Waits for land in climbs instead of wearing the elytra.

## Before that (2026-12-30)

The first flight, the elytra saving, the map website, the import of the Xaero map, the logout when strangers come close, and the first
fixes for being moved back by the server. No releases; everything is in the history.

## Taken back

`Don't start the glide while Zenith thinks it stands on the ground` flew on 2026-12-31 for less than half an hour. After a teleport in
the air the glide might never have started again.
