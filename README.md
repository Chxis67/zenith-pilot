# Zenith Pilot

A plugin for [ZenithProxy](https://github.com/rfresh2/ZenithProxy) that keeps an account on 2b2t flying by itself, without a game running.
It glides with an elytra (Pitch40), searches the land it flies over, and tells you on Discord what it finds.

**Use it at your own risk.** It's a hobby project, made for one account and still young: it first flew on 2b2t on 30 December 2026.
The account can be kicked, die and lose everything it carries, and a server may not allow bots. Try it with things you can afford to lose.

## What it does

- **Flies** in a spiral, in lanes, over an area between two corners, to a place, or straight on.
- **Saves the elytra:** it keeps the chestplate on and wears the elytra only for the moments when the glide is started again.
- **Follows trails** of old chunks, also over crossings and gaps.
- **Looks for stashes, bases, farms and ruins** in the chunks it passes, says how sure it is, and sends the surer ones to Discord. It flies once around each one and then goes on where it was.
- **Draws a map** on a website of its own, behind a password, where you can also give it tasks.
- **Logs out** when its health is low, a totem was used, it sinks too low or the elytras run out, and if you want also when a stranger comes close.

## How far it is

| Part | Where it has been tried |
|---|---|
| `main` and [release v0.10](https://github.com/Chxis67/zenith-pilot/releases) | Flies on 2b2t since 31 December 2026 |
| Trips through the nether: building portals, flying there, fighting | Only on local test servers. On other branches, not finished, not in any release |

In `main`, `.pilot nether` only counts what a trip would take. What changed in each version is in the [changelog](CHANGELOG.md), and what
comes next in the [to-do list](TODO.md).

## What you need

- ZenithProxy for Minecraft 1.21.4, in the Java version (release channel `java.1.21.4`). It's built against 3.8.4.
- Java 21 or newer.
- An account with an elytra or more, a chestplate, and rockets without stars. It keeps the last 16 rockets for emergencies, and taking off from
  the ground needs about one more for every 30 blocks up to Y 464. Totems and food are a good idea.
- Zenith's Discord bot, if you want messages. Everything else works without it.

## Install

1. Take the jar from the [releases](https://github.com/Chxis67/zenith-pilot/releases), or build it (below).
2. Put it in the `plugins` folder next to ZenithProxy and start ZenithProxy again.
3. Log in to the account and give it a task, for example `.pilot spiral`. `.pilot status` says what it does.

**It takes over by itself:** when the account is in the air and nobody plays on it, it flies, also without a task. On the ground it waits for
an order. While you play on the account it does nothing. `.pilot logout` takes it off the server and keeps it off.

The settings are in `plugins/config/zenith-pilot.json`, and everything it saves is in `plugins/config/zenith-pilot/`.
The website is at `http://127.0.0.1:8642` on the machine where the proxy runs. The first password is in
`plugins/config/zenith-pilot/website-password.txt` until you have logged in once. More in [How it is set up](docs/HOW-IT-IS-SET-UP.md).

## Build it

    ./gradlew build

The jar ends up in `build/libs`. It compiles with Java 25 for Java 21; Gradle is set up to fetch Java 25 when it isn't there.

Everything it is built with has a fixed version, so the same code gives the same jar, byte for byte, in any folder and on any day. Two things can
still change it: another Java 25 (the update, or who made it), and a folder that was checked out on Windows before this was added. There, clone it again.

To compare, run this in two fresh clones and look at the sha256 of the jars:

    ./gradlew assemble --no-build-cache --rerun-tasks

Nothing gets newer by itself. To take a newer version on purpose, change one of these, run `./gradlew build`, and try it before it goes on an account:

| What | Where |
|---|---|
| ZenithProxy | `zenith` in `gradle.properties`, and `mc` for another Minecraft version. The [list of versions](https://maven.2b2t.vc/releases/com/zenith/ZenithProxy/maven-metadata.xml) has both, as in `3.8.4+1.21.4` |
| `velocity-native`, which ZenithProxy brings along | The line with `force` in `build.gradle.kts`. After a new ZenithProxy, look what it asks for with `./gradlew dependencies --configuration compileClasspath`, and change or remove the line |
| The plugin for the build, JUnit, SQLite | `build.gradle.kts` |
| Gradle | `./gradlew wrapper --gradle-version <version>` |

## More to read

- [All commands](docs/COMMANDS.md)
- [How it is set up on a server](docs/HOW-IT-IS-SET-UP.md)
- [Update it, or go back to an older version](docs/UPDATE-AND-ROLL-BACK.md)
- [Compare two versions before an update](docs/COMPARE-VERSIONS.md)
- [Our nether flying against Baritone](docs/BARITONE-COMPARISON.md), on a local server
- [Old working notes about being moved back by the server](NOTES-PULLBACK.md)

# In more detail

## Strangers

`.pilot strangers <blocks>` logs the account out when someone comes that close, and in again after `fly.strangerMinutes` (10). Off at first. Friends (`.friend`) and everyone on the proxy's whitelist and spectator whitelist don't count. It says so on Discord, and nothing happens while someone plays on the account.

## Which trail it follows

It stays on the trail it is on. Where another one crosses, it goes on where its own most likely goes on: whoever flies mostly flies straight. When it isn't sure, it flies a circle around the place to see all of it, and turns back if it took the wrong one. The other trail is saved for later. Where a trail only splits there is no wrong way, so it takes one and saves the other. Where its own stops at another one, it looks whether it goes on behind a gap. All of this is in `follow/Crossing.java`, and `follow/TrailBrain.java` says when to look.

Ways at splits that it didn't take stay in a list of all trails (`splits.json`), and so does a trail that it leaves for something else. `.pilot splits` and "Saved splits" on the website show them, closest first, and it goes to one when you say so. One that it has followed disappears. When its own trail has ended and nothing is left of that, it goes on by itself with an old one that is at most 20,000 blocks away, and never with one further away. Places where it only guessed that there might be a trail aren't listed.

"Followed trails" on the website's map shows all trails in one layer: the line it flew along each, with arrows the way it went. A big full dot is still open, a split it didn't take or a trail it left, and its line points where it goes on. Small and empty is done: a ring is a split it took, a triangle is where it found a trail, and a cross is where one ended, or where it was sent and found none. A purple square is a nether portal within 160 blocks of the line. Click on any of them for what is known about it, and on an open one for "Follow it". From far away only the most important mark in each place is shown, so zoom in for the rest.

The lines are kept in `followed-trails.json` from this version on (`task/FollowedTrails.java`), and the bot never flies by them. A line lies at most about 16 blocks beside what it flew. The file holds 3,000 lines and 60,000 points, which is about 1 MB. When it is full, the oldest lines get rougher, and then they go. Of trails from before, only the last 19,000 blocks of each are known, without the splits it took, and not always when.

When a trail ends it takes the nearest saved one, and rather one that leads away from the middle of the world. A trail that goes back and forth is usually someone searching. The bot says so, and follows it anyway. `.pilot zigzags leave` makes it take a better saved trail instead, if there is one within 25,000 blocks.

## What a find is, and how sure

A find is called one of these, and big when it has three times the amount that it is noted for:

| | When |
|---|---|
| Stash | Mostly storage |
| Base | Storage, and also valuable or player-built blocks |
| Farm | Mostly pistons, observers, slime or farmland |
| Ruin | Blocks of a home, such as an enchanting table, but no chest, barrel, shulker box or ender chest in it or around it |
| Unknown build | Someone built something, but it isn't clear what |
| Maybe a stash | It looks like a structure that Minecraft generates, with a few containers too many |

The score goes from 1 to 100, and the notes list its points. They are fixed, and nothing is learned from earlier finds:

| Storage | | Other blocks | |
|---|---|---|---|
| Enough storage | 50 | Enough blocks of players | 30 |
| Shulker boxes | +20 | Enough of them never generate | +20 |
| Two or more double chests | +10 | Two sorts of them, or three | +10, +20 |
| Twice the limit, or three times | +10, +30 | Twice the limit, or three times | +10, +30 |
| Other blocks of players around it | +10 | Storage around it | +10 |
| Blocks of a natural structure | -20, or -10 when players left something for certain | The same | -20 or -10 |
| Only some blocks of a structure | -10 | | |

"Maybe a stash" always has 20. Discord hears about finds from 40 on, and a big one always gets at least that. What stays away from it at first: small
fields, a little concrete, glass, wool or hoppers and nothing else, and single chests in a village or the like that are only more than it usually has. Every find is still in `finds.txt`,
on the website and in `.pilot finds`. `.pilot finds discord <score>` or the website changes the limit (`finds.discordFrom` in the config file). With 60
it leaves out a single beacon or enchanting table, and small stashes without shulker boxes or double chests. Finds from before there were scores have none.

It can be wrong: two large structures of the same kind close together can look like a big stash. The notes say then what structure it looks like.

## Once around a find

When something is found that isn't probably natural, it flies back to it and once around, 80 to 160 blocks from the middle, which depends on how far the server lets it see. Then it goes on at the same spot of its spiral, lanes, box, trail or line, so no lane has a hole. That takes about one to two and a half minutes. What it saw within 200 blocks is added to the notes of the find, and comes on Discord without a ping when Discord heard about the find.

Each place gets one round, also after a restart (`rounds.json`): finds closer than 320 blocks to one that had its round belong to that one. There are at most six rounds in an hour. It doesn't go for one on a nether trip or in the nether, when someone plays on the account, when it sees a player who isn't a friend, or when two or fewer good elytras or 32 or fewer rockets are left. If a stranger comes or the supplies run low on the way, it goes back at once. After a kick it goes on with the round. `.pilot circle off` or "Fly once around each find" on the website turns it off (`finds.circle` in the config file).

## On the ground

All of this is off until `.pilot ground on` (`fly.ground`), and nothing of it starts by itself.

- `.pilot land` lands at the next good place by day, puts the chestplate on and stays there. On the ground it just stays.
- `.pilot portal` does the same, then builds a nether portal with 10 obsidian, and lights it from outside. It puts all ten from one place in front of it, one every `fly.portalPace` ticks (2), and three of them into the air. When the server takes none in the air, it builds with corners and steps instead, and needs 4 other blocks for that. 0 always does it that way. `.pilot portal through` also goes through, with full health, a totem in the hand, and a potion of fire resistance if there is one.
- Any order to fly (`.pilot resume`) ends that and takes off. It uses about two rockets to get off the ground, and more up to Y 380 when it has over 100 more than it needs (`fly.climbRocketsTo` in the config file, 0 turns that off). Otherwise it climbs on by gliding, which takes minutes.

On a trip and with `.pilot portal` it builds them in the air instead (`fly.skyPortal` in the config file, on at first, and `.pilot airplace <on/off>` or the website change it while it isn't on a trip, landing or building): it slows down until it hangs above one spot, at about Y 290 or at Y 65 to 110 in the nether, puts one block of obsidian below itself, lands on it once the server has confirmed it, and builds from there. It looks at the empty place and clicks its top, and at the next place its side, for servers that only take that. The frame goes up from one place like on the ground, so that a portal takes 10 obsidian and 2 other full blocks, or 12 obsidian. When the server takes no blocks in the air for the frame, it takes 6 others, and a trip only begins with enough for that. When the server has refused five blocks at each of two places, one for each way of clicking, it says so once for each trip and builds on the ground for the rest of it. After three places in vain for other reasons it lands on the ground as always. In the nether it looks for a place for a minute at most, and then goes on at least 130 blocks from there. Up there and anywhere in the nether it holds Zenith's AntiAFK still, which would walk it over the edge. `fly.skyPace` is the least number of ticks between two blocks in the air, and `fly.skyByDay` keeps it to daylight, for servers with phantoms. What to do is decided in `ground/SkyDown`, `AirStep` and `SkyBase`, and `fly/SkyWork.java` carries it out. It has been tried on a local Paper server with Grim, not yet on 2b2t.

With `fly.coverPortals` on (also off at first) it doesn't begin a portal in the nether with a ghast in sight within 64 blocks, and gives the place up when a fireball comes before the frame is finished. When a ghast has shown itself by then, it puts four blocks that no fireball breaks in front of and behind the finished frame at eye height, from the inside, and lights it after that. Without it, too, it gives a place in the nether up when something hits it before the frame is finished while a ghast is in sight, and always for a wither in sight, in the air as on the ground. If it comes back through that portal it digs itself out. Whatever the setting, it lights a portal again that went out while it waited in it.

On the ground it eats by itself, keeps the totem in the offhand, hits back at monsters with a sword if it carries one (`fly.fightMonsters`, on at first; without it, it logs out when they come close), and logs out when others or too many of them or a stranger come close, when it gets dark, when its health is low, or when something keeps hitting it so it can't eat. In water, lava or fire it first gets out. After a disconnect it looks at the world and goes on where it was. The order is in `plugins/config/zenith-pilot/ground.json`. The decisions are in the package `ground`, without any Zenith code, and `fly/GroundWork.java` carries them out. `gradlew test -Pmany=7` tries over 10,000 made-up landings and portals instead of the usual few.

## The inventory on the website

It's drawn like the game's own, with the game's pictures. Those belong to Mojang, so they are never in git or in the plugin. `gradlew itemPack -Pgame=<...\minecraft-1.21.11-client.jar> -Pinto=<item-pack.zip>` makes them from an installed game, which it only reads. Put the file in `plugins/config/zenith-pilot/item-pack.zip`; that works without a restart. Without it there are simple shapes instead.

## Where to search

Every five minutes it looks through the saved map for places worth a visit: trails that go on into land nobody has loaded, and wide areas of old chunks. The website lists the best with a reason, and `.pilot suggest` does the same in Discord. "Follow it" (`.pilot trail <x> <z> <yaw>`) flies to a trail and follows it from there. It only reads the map, so nothing flies anywhere by itself.

## Likely trails between the lanes

A spiral or lanes with a wide gap only see short pieces of a trail that crosses them. "Likely trails" on the website joins the pieces of old chunks that fit together, as dashed lines over the land in between. The faint dotted ones are only guesses: pieces that fit less well, two ways that fit about the same, or where a trail leads after the outermost lane if it stays straight. Tap a line and it says which it is. Trails from 1.12 are left out. It's only a picture, so the bot never flies by it.

Tried on one real map with every second lane hidden: 892 of 942 likely ones came within 100 blocks of a real piece in the hidden lane, and 58 of 83 of the guesses that join two pieces. It says nothing about many trails: of 1,744 pieces in the hidden lanes, 975 were found.

## Travel, and what it takes

Click a place on the website's map. One card asks how to get there (automatic, overworld or nether) and what to do there (spiral, circle, straight on or lanes), and shows time, distance, rockets and elytras next to what the account has. What is missing is red. Nothing starts before "Start" is pressed. `.pilot goto` says the same in one line, and `.pilot nether <x> <z>` only counts.

**Automatic** (`core/Choice.java`) takes the nether when the place is at least 15,000 blocks away, everything a trip needs is there and nothing speaks against it, and otherwise the overworld. It says why. The number is in the controls on the website and in `.pilot nether from <blocks>`, and never counts as less than `fly.netherFrom`, below which trips are refused. When the card said one way and it would be the other one at "Start", nothing starts. Only a place you give is chosen like that: trails, suggestions and spirals stay in the overworld.

- **Overworld** (`core/Way.java`): it glides without rockets and wears the chestplate, so it counts with 25 durability an hour. That is measured: a bad evening on 2b2t cost 70 in a little under three hours, before most of the reasons were mended. Worked out from logs it is probably about 10 now. Without a chestplate, or with the saving turned off, it counts with 18 a minute, measured too. The time uses the account's own speed of the last minutes. From the ground it adds a rocket for every 30 blocks up to Y 464. 16 rockets are kept for emergencies, and how many of them a flight really uses was never counted.
- **Nether** (`core/NetherTrip.java`): what it *needs* comes from trips on a local test server that had to make all the land first, so it is a safety margin. "Usually" is a line through four real trips on 2b2t of 13,100, 22,500, 55,000 and 105,000 blocks. Further than that is a guess.
- A spiral or "straight on" has no end, so there is no total for it, only how long the elytras last afterwards.

When the supplies probably won't last for a way, it says so once: in the answer to the order, or in Discord when it only turns out later.

Changing between overworld and nether on the map goes to the bot, or to the matching place (an eighth, or eight times as far), where it is drawn faint.

"Current job" at the top says what it works on: a box with percent, lanes and time left, a spiral with its lane and how far out it is, lanes, a trail with how far it followed it and its saved splits, or the way to a place and what comes after. It also says why it doesn't work on it, such as paused or logged out. On the map the job has its own colour: the searched part is filled, a box has its outline, and a trail is a wide line. Pressing the job shows all of it. A spiral also tells how long this side, this round and the next one take, and lanes and a box how long one lane takes, worked out from their length and the pace it usually flies. Blocks flown are left out when the gap was changed underway. When a job was started is only known for those given from this version on.

**Kept to go on with** (`task/KeptPatterns.java`): when anything else replaces a spiral, lanes or a box that isn't done, the old one is kept exactly as it was, with the spot where it stopped. The last five are listed under the current job and with `.pilot saved`, newest first. "Go on with it" or `.pilot continue [number]` flies back there and goes on. If that replaces a pattern, that one is kept instead, so the two swap. It never goes back by itself. What had flown for less than a minute, and a box that is done, aren't kept. Lanes that went on beside a box that is done count from there on. It only works in the dimension the pattern is in. It flies there over land, and says when the nether would be quicker: `.pilot continue [number] nether` goes that way, and without a number it also takes the nether when it is already flying back over land. Nothing takes the nether by itself. They are in `kept-patterns.json` beside `task.json`. Older versions leave that file alone, and one that can't be read is put aside.

**Land that is already searched** (`task/Skip.java`, `world/SeenIndex.java`) is left out of new spirals, lanes and boxes:

- A lane is flown from the first to the last place where a chunk that it is there for isn't known yet, and straight on over known land in between. Then it turns to the next lane that has something left. Lanes with nothing left are passed.
- A box is cut in parts when wide known land lies across it and that saves at least 5,000 blocks and 5%. A spiral goes straight to its next piece when that is more than 1,000 blocks shorter.
- When none of this makes the way shorter, it flies as it always did. So narrow trails that cross a box save nothing. They count only for the chunks they really cover.
- It looks at the map again while it flies. What it hasn't read from the disk yet counts as not searched.
- "Leave out what is already searched" is on the cards for a box and for a place, and under the current job for what it flies now. In the controls it is for all new ones. The commands take `all` and `skip`.
- Land counts as searched for 12 months, which can be changed, and 0 is for always. The map only knows when a chunk was seen **first**. So land that was seen again later stops counting too early, never too late.
- The map doesn't know which land came from Xaero's map and which the bot saw itself, so both count. Turn it off where that matters.
- A gap wider than what the bot sees leaves strips between the lanes that never become known, so less is left out there.

**Nether portals** are on the map too: each chunk that holds one is filled in purple, in the overworld, the nether and the End, each with its own. From far away a chunk is drawn bigger than it is, and where there are very many only some are shown. Click on or beside one and the travel card also says when it was first seen. The bot notes them in every chunk it gets, at any height, and its own as soon as they are lit. One goes from the map when the bot sees the whole chunk again without it. They are in `plugins/config/zenith-pilot/portals.txt`, a line for each.

The place it was sent to is a target on the map with a line to it, blocks and time left, in both dimensions and also while it waits there. In the middle of a spiral there is none. While a trip through the nether runs, the controls have "End the nether trip", which is the same as `.pilot nether stop`.

Every colour on the map can be changed under "Layers", and "Usual colours" puts them back. They are kept in the browser, so a phone and a PC can differ. The tiles on the server stay as they are: the browser changes the list of colours inside each picture of chunk ages. Maps in Discord keep the usual colours.

## A trip through the nether

`.pilot goto <x> <z> nether [spiral/lanes/circle/straight]` is the trip itself. It has only been flown on local test servers so far. It flies toward the mark until there is a good place, builds a portal and goes through, looks round on the other side, and near the mark lands in the nether and builds the second one. When the other side is bad (lava, closed in, a cave, monsters, a fortress) it goes back and tries at least 48 nether blocks further. When it can't fly out of there, because it is shut in or too tight, or not away after 15 seconds, it digs a tunnel of up to 12 blocks to a wide place. Without a safe tunnel it goes back for that, at most twice in a trip. After three bad arrivals it flies on through the overworld. It needs `.pilot ground on`, everything on the list, and at least 30,000 blocks to go (`fly.netherFrom`).

**Obsidian out of ender chests** (`fly.enderChests` in the config file, off at first: it has never been tried on a real server). A trip needs 30 obsidian. With this on and less than that in the bag, the ender chests it carries count as eight each, and the list says "has 24, and 58 ender chests for 464 more". It always keeps two. That takes a diamond or netherite pickaxe without Silk Touch and with at least 210 durability left, and room in the bag, or the trip is refused before it lands. When the trip is ordered it keeps its task and looks for a good place by day, as for `.pilot portal`. There it puts one ender chest at a time beside itself, on level ground without water, lava or an edge near, mines it, and picks up what comes out, until 36 obsidian are in the bag. Then it asks for the trip again with everything that is checked at a start, takes off, and builds the portal somewhere else. It never mines an ender chest that it didn't put there, and after a disconnect it goes on with its own. It gives up after three that were refused, three that gave nothing, ten in all, five minutes on the ground, or an hour without a place, and when a monster made it log out there. Then it takes off, goes on with its task and says why on Discord. `.pilot nether stop` and any order to fly end it too. With the setting off, the refusal only says that there are ender chests it could mine.

As the last thing before it steps into a portal it eats an enchanted golden apple, so that it arrives with up to 16 extra health. Not while 8 or more of that last for another 20 seconds, not when something is hitting it or shooting there, and only with more than 8 of those apples, so the others stay for emergencies. Otherwise it stays at full food in the nether, and eats enchanted golden apples only in lava, when a fire would take it below 10 health, at 8 health or less, when something keeps hitting it at 10 or less, or, without normal ones, before a fight with an enderman, a piglin or two others that hit hard, or with one of those at 14 health or less. It fights one enderman or creeper, up to two wither skeletons, hoglins or piglins, or five zombies or spiders at once, with 8 health or more and more totems than the limit, where a hit can't push it into lava or over an edge. With a hard hitter and more of them than that beside it, such as an angry enderman and a zombie, it logs out at once and stays out, and the message says what is there and how much health it has. The same when it leaves any monster with 10 health or less. When it comes out of a portal and piglins, hoglins or others like them are in the same cave, it closes the portal and a step in front of it at eye height with five or six blocks first, so that they don't see it. In there it looks round, and then digs away from them, goes back, or builds itself up to the top of the frame and flies on. If one hits it in the air and it isn't away from it within a second, or its health would drop below 8 beside one, it logs out. It never hits players, or endermen and piglins that aren't angry. Otherwise it logs out for five minutes and then does something else. In lava it eats while it swims to the nearest shore, and logs out there only as the very last thing. After a totem goes off it gets out of the danger, and then goes on if at least two are left, or logs out and stays out. `.pilot totems <number/always>` changes that (`fly.netherTotems`). Two within two minutes, or a stranger near, always end it. Every one is told on Discord.

One rule comes before all of that, whatever it is doing on the ground or on a trip, also while it closes itself in, flies or waits for the world: when something has just hit it and it has 10 health or less, or another hit like the last could take it below 8, it logs out at once. Golden hearts count, falls and fire don't, and while golden hearts last a skeleton alone is no reason to leave. In a fight with one or two piglins with swords, with helmet, leggings and boots on and nothing shooting, only the 10 count. With 10 health or more left it comes back after five minutes, a few times at most, and with less it stays out. When it comes back it eats until it is healthy before it does anything else. Below 16 health with a monster right beside it there, it goes into the portal if that is within two steps, or eats an apple before the first hit, and it stays out when it can do neither or has 10 or less. Below 16 it also leaves at once when something hits it in the first five seconds. `fly.logOutHealth` moves that limit, and 0 turns it off. When something shoots at it in a tunnel, it only closes itself in if that takes one or two blocks, and only once. Otherwise it goes back into the portal, or logs out for five minutes.

When there is no good place for the second portal near the mark, or three exits there were bad, it doesn't fly back to the start. It looks further and further out, 1,200 to 4,800 overworld blocks from the mark, and flies the rest through the overworld. Land that the map knows goes before unknown land, known sea is left out, and it only goes as far as its rockets and elytras last. That ends after eight places, which are at least 800 overworld blocks apart and are kept in the trip's file, after three more bad exits, or after 45 minutes. Then it lands in the nether, logs out and says how far from the mark it stands and what to do. After a bad exit it logs out where it came out instead, beside the portal in the overworld. When you start it, it begins anew near the mark. It only turns back to the first portal when it is less than 300 nether blocks from it. (`further` and `begun` in `trip/Trip.java`. Flown twice on a local test server with lava all round the mark, once with a kick in the middle. It came through about 3,500 blocks off. With too few rockets left to look on it landed and logged out.)

**Land from earlier trips** (`nether/LandMemory.java`). On each trip it writes down the nether it sees, in the same rough form that the search for ways uses: for each cell of 4 blocks whether it is free and whether there is lava. With `.pilot remember on` or the website (`fly.netherMemory` in the config file, off at first) the search also looks at that, up to 1,024 blocks ahead, so it knows dead ends before it gets there. It only helps where it has been before.

- It is only used to choose the way. Land the server hasn't sent in this trip stays unknown for everything else: it waits for it, stands still in front of it and keeps its distance as it always did, and it never says "there is no way" or "I get there" because of it. What the server sends replaces it at once, and when something is in the way then, it looks for another way.
- Land it saw more than `fly.netherMemoryDays` days ago (30) doesn't count.
- It is in `plugins/config/zenith-pilot/nether-land`, a file for each 512 by 512 blocks. That takes about 35 bytes for each chunk, so some hundred kB for a long trip. `fly.netherMemoryMegabytes` is the limit (100), and the files that weren't written for the longest time go first. 0 writes nothing. A damaged file is put aside as `.bad`. A crash loses the last minute at most.
- It doesn't know which server the land is from. For another server, delete the folder first. Wrong land costs detours, and nothing else.
- The layer "Remembered land" on the website shows it on the map of the nether, off at first. It shows all that is kept, also what is too old to count.

Measured with `MemorySim` in the tests, in land from the game's own generator and on a made-up server. 186 trips were flown a second time, with that land and without: 163 seconds instead of 209, 3,500 blocks instead of 4,300, 35 rockets instead of 45, and 179 arrived instead of 170. In another 330 trips lava and walls had been put where the first trip went, and it gained about as much. Nobody died. In all 516 it lost health in 34 trips instead of 60, and touched lava in 2 instead of 8. Single trips were worse: about one in six took longer. Where the server refuses many moves, it lost about as much health as without. The search works more, 2.7 to 4.5 seconds in a whole trip instead of less than one, and up to 0.44 seconds at once instead of 0.25, on its own thread. It has never been tried on a real server.

With `fly.seaUp` on (in the config file, off at first) it gets out of a cave under the sea by itself: it cuts steps up to right below the floor, closes the last one in, opens a hole beside it, swims up and takes off from a block that it puts at the surface. Only by day, with full breath and full health, through at most 32 blocks of water, and without a drowned or guardian near. When it gets dark it logs out in the closed step until it is day, and with a drowned near it waits for up to 3 minutes. Until it is up it goes back down when something is wrong, and shuts the sea out behind it. Then it tries again beside that, twice at most. Hurt badly in the water it goes to the nearest air and logs out there, or at once when it is about to die. When it can't get up, it goes back through the portal as before, and when the portal is gone it tries the sea again.

`.pilot pause` holds a trip until the first portal: it circles, or stands beside the portal. After that it can't wait, and says so. `.pilot nether stop` ends a trip. In the air in the nether it logs out instead, and `.pilot start` goes on with it. The trip is in `plugins/config/zenith-pilot/trip.json`; after every login the world decides where it goes on. The steps are in `trip/Trip.java`, without any Zenith code, and `fly/TripWork.java` carries them out.

## When the chestplate stops working

`.pilot swap <on/off>` and the website turn the saving of the elytra on and off (`fly.saveElytra`). Turned off in the air, it puts the elytra on with the next start of the glide and keeps it on. When a try fails, it wears the elytra for 5 seconds, then twice as long each time, up to 10 minutes. Discord gets one message when that has clearly stopped working: seven bad ends in a row over at least five minutes, without one good minute with the chestplate between them, or two comparisons in a row that show far more move-backs with the chestplate on. The next message only comes after ten good minutes, or when someone has turned it off and on again. The rule is in `fly/SaverWatch.java`.

## When something runs low

**Running low in the overworld.** With 12 rockets or less, or when the good elytras only last for about 5 more minutes of wearing them (15 when no chestplate saves them), it lands at the next good place by day, stands there for a moment and logs out. It stays out, Discord gets one message with what ran out, and the task is kept. Join, put more in its bag, leave, and start it. Started with less than 30 rockets, or hardly more elytra than that, it stays there and says so. Until it finds a place it flies on with its task, and everything that made it log out before still does: over an ocean, or when the night is too long, it leaves in the air once the last elytra is used up. After three landings that didn't work, or when you tell it to fly on, it doesn't try again until it has had enough in between. It needs `.pilot ground on`, never does this while someone plays on the account, and not on a trip through the nether, which has its own rules. The numbers are in `core/Supplies.java`. Tried on a local test server by day and by night, over an ocean, and with a kick and a restart of the proxy on the way down. They are estimates, so watch the first time on a real one.

Discord pings you once when 2 good elytras (with the one it wears), 32 rockets or no totem are left, so there is time to bring more before it has to log out.

## Bad moments

The bot keeps the last 45 seconds of its flight in memory. When something bad happens, it writes them to a file, with the 5 seconds after it: a kick or a lost connection, a log-out because of danger, 4 health or more lost within 5 seconds, a glide that ended by itself, a totem that went off, a landing or a portal that failed, and a death. What comes within those 5 seconds belongs to the same moment. `.pilot moments` lists the last ten, and the website shows how many there are and the newest one. `.pilot moments off` or the website turns it off (`fly.recordBadMoments`).

The files are in `plugins/config/zenith-pilot/bad-moments/`, at most 200 and 10 MB together, and the oldest go first. The same thing is written at most three times in an hour. Nothing is recorded in the queue, or while someone plays on the account.

**What is in them.** Each is a text packed with gzip. The first line has the facts: what happened, when, and what the bot was trying to do. Then comes one line of JSON for each tick, with what `moment/Tick.java` lists, such as height, speed, health, what it wears, and monsters near. Twice a second it has the blocks close around it, too. `Recording.read` in `moment/Recording.java` reads a file back.

**What isn't.** X and Z are counted from the corner of the chunk where the recording begins, and from a new corner after each portal or other jump. Players are only "a player", also in what the server says at a kick. Bedrock is written as obsidian, because its pattern could tell the place. The height, the directions and the other blocks are real, so look at a file before you give it to someone: with enough land in it and the seed of the world, the place could perhaps still be found.

## The daily summary

Every day at 20:00 Discord gets a message with what the last day gave and cost: blocks flown, finds, durability, rockets, times it left the server, and how long the good elytras last at that pace. `.pilot today` and "Today" on the website show it so far. `.pilot summary <hour>` changes the hour, `.pilot summary off` turns the message off. The numbers are kept in `diary.json`. "Earlier days" under "Today" lists the days before, with blocks, finds, and elytras and rockets used. They are kept for a year in `diary-days.json`, beginning with the day this version is installed. Nothing is known about the days before that.

## Bringing in a Xaero map

`gradlew importXaero -Pfrom=<...\world-map\Multiplayer_...> -Pinto=<folder> -Pthreads=2` makes map tiles from Xaero's World Map and the ages XaeroPlus found. It only reads the source, and goes on where it stopped when it is started again. Chunks that XaeroPlus has no age for stay unknown.

`gradlew mergeJar` makes `build/libs/zenith-pilot-map-merge.jar`, which puts them into an account's map: stop ZenithProxy, then `java -jar zenith-pilot-map-merge.jar <folder>/map plugins/config/<plugin id>`. The bot's own pictures stay, and of two ages the first one found counts.

The nether portals XaeroPlus knows come along. For those alone, `gradlew importPortals -Pfrom=<...\world-map\Multiplayer_...> -Pinto=<portals.txt>` adds them to that file, once for each game folder you have. Then stop ZenithProxy and run `java -jar zenith-pilot-map-merge.jar <portals.txt> plugins/config/<plugin id>`. The bot's own stay, and one that it saw gone after XaeroPlus found it stays gone. It can be done again at any time.

## Chunks for a Xaero map

Map Link is another mod of mine, which isn't public. It copies what the bot has seen into the Xaero map of the game on my PC. Without it you can ignore this part.

`xaero/` keeps each chunk the way Xaero's World Map would save it, in `plugins/config/zenith-pilot/xaero/`: about 20 MB for an hour of flying, 4 GB at most. The files are only added to, in the order things were seen. Never delete `id.txt` or single files there while Map Link is in use; deleting the whole folder is fine.

`xaero-blocks.txt` (which blocks the mod doesn't show, and which it shows as a layer on top) is written by the test class `XaeroBlocks` in Map Link. Map Link's `SameAsXaeroTest` compares `SurfaceReader` with the real mod, on samples made by the test class `Samples` here.

Map Link fetches them from the website's server: `GET /xaero/new?since=<the X-Next of the answer before>` with `Authorization: Bearer <token>`. The token is in `plugins/config/zenith-pilot/map-link-token.txt`, made at the first start. It opens nothing else. To change it, delete the file and restart.

## The code

Packages `dev.chxis.stashfinder.*` are copies from Chxis Tools, a mod of mine that isn't public, without any game code. They are changed there first and then copied here. Only `finder/ChunkFinder.java`, `finder/Rating.java` and `flight/PatternFile.java` were made for this plugin. What `Rating` needs from the other files in `finder/` and from `core/StashHit.java` was added here first, so a new copy has to keep it.

## License

Copyright (C) 2026-2027 Chxis

Zenith Pilot is free software under the [GNU General Public License, version 3](LICENSE) (GPL-3.0-only). You may use, change and share it. Whoever shares it, changed or not, has to share the source code under the same license. It comes without any warranty, so use an account and items that you can afford to lose.

That includes the packages copied from Chxis Tools. ZenithProxy is a separate program with its own license, the AGPL-3.0, which the GPL allows to be combined with this one.
