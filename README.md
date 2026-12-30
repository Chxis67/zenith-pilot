# Zenith Pilot

A ZenithProxy plugin that flies a 2b2t account by itself: Pitch40 with elytra saving, spiral, lanes, box and trail hunting, stash finding, Discord commands and a private map website.

Packages `dev.chxis.stashfinder.*` are copies from Chxis Tools without any game code. Change them there first, then copy them here. Only `finder/ChunkFinder.java` and `flight/PatternFile.java` are new here: they are the doors into those packages for this plugin.

## Bringing in a Xaero map

`gradlew importXaero -Pfrom=<...\world-map\Multiplayer_...> -Pinto=<folder> -Pthreads=2` makes map tiles from Xaero's World Map and the ages XaeroPlus found. It only reads the source, and goes on where it stopped when it is started again. Chunks that XaeroPlus has no age for stay unknown.

`gradlew mergeJar` makes `build/libs/zenith-pilot-map-merge.jar`, which puts them into an account's map: stop ZenithProxy, then `java -jar zenith-pilot-map-merge.jar <folder>/map plugins/config/<plugin id>`. The bot's own pictures stay, and of two ages the first one found counts.
