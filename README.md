# Zenith Pilot

A ZenithProxy plugin that flies a 2b2t account by itself: Pitch40 with elytra saving, spiral, lanes, box and trail hunting, stash finding, Discord commands and a private map website.

Packages `dev.chxis.stashfinder.*` are copies from Chxis Tools without any game code. Change them there first, then copy them here. Only `finder/ChunkFinder.java` and `flight/PatternFile.java` are new here: they are the doors into those packages for this plugin.

## Strangers

`.pilot strangers <blocks>` logs the account out when someone comes that close, and in again after `fly.strangerMinutes` (10). Off at first. Friends (`.friend`) and everyone on the proxy's whitelist and spectator whitelist don't count. It says so on Discord, and nothing happens while someone plays on the account.

## The inventory on the website

It's drawn like the game's own, with the game's pictures. Those belong to Mojang, so they are never in git or in the plugin. `gradlew itemPack -Pgame=<...\minecraft-1.21.11-client.jar> -Pinto=<item-pack.zip>` makes them from an installed game, which it only reads. Put the file in `plugins/config/zenith-pilot/item-pack.zip`; that works without a restart. Without it there are simple shapes instead.

## Bringing in a Xaero map

`gradlew importXaero -Pfrom=<...\world-map\Multiplayer_...> -Pinto=<folder> -Pthreads=2` makes map tiles from Xaero's World Map and the ages XaeroPlus found. It only reads the source, and goes on where it stopped when it is started again. Chunks that XaeroPlus has no age for stay unknown.

`gradlew mergeJar` makes `build/libs/zenith-pilot-map-merge.jar`, which puts them into an account's map: stop ZenithProxy, then `java -jar zenith-pilot-map-merge.jar <folder>/map plugins/config/<plugin id>`. The bot's own pictures stay, and of two ages the first one found counts.
## For the owner's Xaero map

`xaero/` keeps each chunk the way Xaero's World Map would save it, in `plugins/config/zenith-pilot/xaero/`: about 20 MB for an hour of flying, 4 GB at most. The files are only added to, in the order things were seen. Never delete `id.txt` or single files there while Map Link is in use; deleting the whole folder is fine.

`xaero-blocks.txt` (which blocks the mod doesn't show, and which it shows as a layer on top) is written by the test class `XaeroBlocks` in Map Link. Map Link's `SameAsXaeroTest` compares `SurfaceReader` with the real mod, on samples made by the test class `Samples` here.

Map Link fetches them from the website's server: `GET /xaero/new?since=<the X-Next of the answer before>` with `Authorization: Bearer <token>`. The token is in `plugins/config/zenith-pilot/map-link-token.txt`, made at the first start. It opens nothing else. To change it, delete the file and restart.
