# Zenith Pilot

A ZenithProxy plugin that flies a 2b2t account by itself: Pitch40 with elytra saving, spiral, lanes, box and trail hunting, stash finding, Discord commands and a private map website.

- [Versions](CHANGELOG.md)
- [Commands](docs/COMMANDS.md)
- [How it is set up](docs/HOW-IT-IS-SET-UP.md)
- [Our nether flying against Baritone](docs/BARITONE-COMPARISON.md)
- [Update it, or go back to an older version](docs/UPDATE-AND-ROLL-BACK.md)

Packages `dev.chxis.stashfinder.*` are copies from Chxis Tools without any game code. Change them there first, then copy them here. Only `finder/ChunkFinder.java` and `flight/PatternFile.java` are new here: they are the doors into those packages for this plugin.

## Strangers

`.pilot strangers <blocks>` logs the account out when someone comes that close, and in again after `fly.strangerMinutes` (10). Off at first. Friends (`.friend`) and everyone on the proxy's whitelist and spectator whitelist don't count. It says so on Discord, and nothing happens while someone plays on the account.

## Which trail it follows

It stays on the trail it is on. Where another one crosses, it goes on where its own most likely goes on: whoever flies mostly flies straight. When it isn't sure, it flies a circle around the place to see all of it, and turns back if it took the wrong one. The other trail is saved for later. Where a trail only splits there is no wrong way, so it takes one and saves the other. Where its own stops at another one, it looks whether it goes on behind a gap. All of this is in `follow/Crossing.java`, and `follow/TrailBrain.java` says when to look.

When a trail ends it takes the nearest saved one, and rather one that leads away from the middle of the world. A trail that goes back and forth is usually someone searching. The bot says so, and follows it anyway. `.pilot zigzags leave` makes it take a better saved trail instead, if there is one within 25,000 blocks.

## The inventory on the website

It's drawn like the game's own, with the game's pictures. Those belong to Mojang, so they are never in git or in the plugin. `gradlew itemPack -Pgame=<...\minecraft-1.21.11-client.jar> -Pinto=<item-pack.zip>` makes them from an installed game, which it only reads. Put the file in `plugins/config/zenith-pilot/item-pack.zip`; that works without a restart. Without it there are simple shapes instead.

## Where to search

Every five minutes it looks through the saved map for places worth a visit: trails that go on into land nobody has loaded, and wide areas of old chunks. The website lists the best with a reason, and `.pilot suggest` does the same in Discord. "Follow it" (`.pilot trail <x> <z> <yaw>`) flies to a trail and follows it from there. It only reads the map, so nothing flies anywhere by itself.

## What a nether trip takes

Mark a place in the overworld on the website and press "Nether trip", or use `.pilot nether <x> <z>`. It lists the rockets, elytras and other things a trip there takes, next to what the account carries. It only counts: the flying isn't there yet, and the numbers in `core/NetherTrip.java` come from a simulator with bad lag.

## When something runs low

Discord pings you once when 2 good elytras (with the one it wears), 32 rockets or no totem are left, so there is time to bring more before it has to log out.

## The daily summary

Every day at 20:00 Discord gets a message with what the last day gave and cost: blocks flown, stashes and bases, durability, rockets, times it left the server, and how long the good elytras last at that pace. `.pilot today` and "Today" on the website show it so far. `.pilot summary <hour>` changes the hour, `.pilot summary off` turns the message off. The numbers are kept in `diary.json`.

## Bringing in a Xaero map

`gradlew importXaero -Pfrom=<...\world-map\Multiplayer_...> -Pinto=<folder> -Pthreads=2` makes map tiles from Xaero's World Map and the ages XaeroPlus found. It only reads the source, and goes on where it stopped when it is started again. Chunks that XaeroPlus has no age for stay unknown.

`gradlew mergeJar` makes `build/libs/zenith-pilot-map-merge.jar`, which puts them into an account's map: stop ZenithProxy, then `java -jar zenith-pilot-map-merge.jar <folder>/map plugins/config/<plugin id>`. The bot's own pictures stay, and of two ages the first one found counts.
## For the owner's Xaero map

`xaero/` keeps each chunk the way Xaero's World Map would save it, in `plugins/config/zenith-pilot/xaero/`: about 20 MB for an hour of flying, 4 GB at most. The files are only added to, in the order things were seen. Never delete `id.txt` or single files there while Map Link is in use; deleting the whole folder is fine.

`xaero-blocks.txt` (which blocks the mod doesn't show, and which it shows as a layer on top) is written by the test class `XaeroBlocks` in Map Link. Map Link's `SameAsXaeroTest` compares `SurfaceReader` with the real mod, on samples made by the test class `Samples` here.

Map Link fetches them from the website's server: `GET /xaero/new?since=<the X-Next of the answer before>` with `Authorization: Bearer <token>`. The token is in `plugins/config/zenith-pilot/map-link-token.txt`, made at the first start. It opens nothing else. To change it, delete the file and restart.
