# Zenith Pilot

A plugin for [ZenithProxy](https://github.com/rfresh2/ZenithProxy) that keeps an account on 2b2t flying by itself, without a game running.
It glides with an elytra (Pitch40), searches the land it flies over, and tells you on Discord what it finds.

**Use it at your own risk.** It's a hobby project, made for one account and still young: it first flew on 2b2t on 30 December 2026.
The account can be kicked, die and lose everything it carries, and a server may not allow bots. Try it with things you can afford to lose.

## What it does

- **Flies** in a spiral, in lanes, over an area between two corners, to a place, or straight on.
- **Saves the elytra:** it keeps the chestplate on and wears the elytra only for the moments when the glide is started again.
- **Follows trails** of old chunks, also over crossings and gaps.
- **Looks for stashes and bases** in the chunks it passes, and sends them to Discord.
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

## More to read

- [All commands](docs/COMMANDS.md)
- [How it is set up on a server](docs/HOW-IT-IS-SET-UP.md)
- [Update it, or go back to an older version](docs/UPDATE-AND-ROLL-BACK.md)
- [Our nether flying against Baritone](docs/BARITONE-COMPARISON.md), on a local server
- [Old working notes about being moved back by the server](NOTES-PULLBACK.md)

# In more detail

## Strangers

`.pilot strangers <blocks>` logs the account out when someone comes that close, and in again after `fly.strangerMinutes` (10). Off at first. Friends (`.friend`) and everyone on the proxy's whitelist and spectator whitelist don't count. It says so on Discord, and nothing happens while someone plays on the account.

## Which trail it follows

It stays on the trail it is on. Where another one crosses, it goes on where its own most likely goes on: whoever flies mostly flies straight. When it isn't sure, it flies a circle around the place to see all of it, and turns back if it took the wrong one. The other trail is saved for later. Where a trail only splits there is no wrong way, so it takes one and saves the other. Where its own stops at another one, it looks whether it goes on behind a gap. All of this is in `follow/Crossing.java`, and `follow/TrailBrain.java` says when to look.

When a trail ends it takes the nearest saved one, and rather one that leads away from the middle of the world. A trail that goes back and forth is usually someone searching. The bot says so, and follows it anyway. `.pilot zigzags leave` makes it take a better saved trail instead, if there is one within 25,000 blocks.

## Where to search

Every five minutes it looks through the saved map for places worth a visit: trails that go on into land nobody has loaded, and wide areas of old chunks. The website lists the best with a reason, and `.pilot suggest` does the same in Discord. "Follow it" (`.pilot trail <x> <z> <yaw>`) flies to a trail and follows it from there. It only reads the map, so nothing flies anywhere by itself.

## Likely trails between the lanes

A spiral or lanes with a wide gap only see short pieces of a trail that crosses them. "Likely trails" on the website joins the pieces of old chunks that fit together, as dashed lines over the land in between. The faint dotted ones are only guesses: pieces that fit less well, two ways that fit about the same, or where a trail leads after the outermost lane if it stays straight. Tap a line and it says which it is. Trails from 1.12 are left out. It's only a picture, so the bot never flies by it.

Tried on one real map with every second lane hidden: 892 of 942 likely ones came within 100 blocks of a real piece in the hidden lane, and 58 of 83 of the guesses that join two pieces. It says nothing about many trails: of 1,744 pieces in the hidden lanes, 975 were found.

## When something runs low

Discord pings you once when 2 good elytras (with the one it wears), 32 rockets or no totem are left, so there is time to bring more before it has to log out.

## The daily summary

Every day at 20:00 Discord gets a message with what the last day gave and cost: blocks flown, stashes and bases, durability, rockets, times it left the server, and how long the good elytras last at that pace. `.pilot today` and "Today" on the website show it so far. `.pilot summary <hour>` changes the hour, `.pilot summary off` turns the message off. The numbers are kept in `diary.json`.

## The inventory on the website

It's drawn like the game's own, with the game's pictures. Those belong to Mojang, so they are never in git or in the plugin. `gradlew itemPack -Pgame=<...\minecraft-1.21.11-client.jar> -Pinto=<item-pack.zip>` makes them from an installed game, which it only reads. Put the file in `plugins/config/zenith-pilot/item-pack.zip`; that works without a restart. Without it there are simple shapes instead.

## What a nether trip takes

Mark a place in the overworld on the website and press "Nether trip", or use `.pilot nether <x> <z>`. It lists the rockets, elytras and other things a trip there takes, next to what the account carries. In `main` it only counts, and the numbers in `core/NetherTrip.java` come from a simulator with bad lag.

## Bringing in a Xaero map

`gradlew importXaero -Pfrom=<...\world-map\Multiplayer_...> -Pinto=<folder> -Pthreads=2` makes map tiles from Xaero's World Map and the ages XaeroPlus found. It only reads the source, and goes on where it stopped when it is started again. Chunks that XaeroPlus has no age for stay unknown.

`gradlew mergeJar` makes `build/libs/zenith-pilot-map-merge.jar`, which puts them into an account's map: stop ZenithProxy, then `java -jar zenith-pilot-map-merge.jar <folder>/map plugins/config/<plugin id>`. The bot's own pictures stay, and of two ages the first one found counts.

## Chunks for a Xaero map

Map Link is another mod of mine, which isn't public. It copies what the bot has seen into the Xaero map of the game on my PC. Without it you can ignore this part.

`xaero/` keeps each chunk the way Xaero's World Map would save it, in `plugins/config/zenith-pilot/xaero/`: about 20 MB for an hour of flying, 4 GB at most. The files are only added to, in the order things were seen. Never delete `id.txt` or single files there while Map Link is in use; deleting the whole folder is fine.

`xaero-blocks.txt` (which blocks the mod doesn't show, and which it shows as a layer on top) is written by the test class `XaeroBlocks` in Map Link. Map Link's `SameAsXaeroTest` compares `SurfaceReader` with the real mod, on samples made by the test class `Samples` here.

Map Link fetches them from the website's server: `GET /xaero/new?since=<the X-Next of the answer before>` with `Authorization: Bearer <token>`. The token is in `plugins/config/zenith-pilot/map-link-token.txt`, made at the first start. It opens nothing else. To change it, delete the file and restart.

## The code

Packages `dev.chxis.stashfinder.*` are copies from Chxis Tools, a mod of mine that isn't public, without any game code. They are changed there first and then copied here. Only `finder/ChunkFinder.java` and `flight/PatternFile.java` were made for this plugin.

## License

Copyright (C) 2026-2027 Chxis

Zenith Pilot is free software under the [GNU General Public License, version 3](LICENSE) (GPL-3.0-only). You may use, change and share it. Whoever shares it, changed or not, has to share the source code under the same license. It comes without any warranty, so use an account and items that you can afford to lose.

That includes the packages copied from Chxis Tools. ZenithProxy is a separate program with its own license, the AGPL-3.0, which the GPL allows to be combined with this one.
