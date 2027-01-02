# Obsidian from ender chests, before a trip

Branch `ender-chests`, cut from `website`. Setting `fly.enderChests`, off.

How it fits together:
- `core/EnderChests` counts: what it may use, and why not. `core/NetherTrip` adds that to the needs list.
- `ground/ChestMine` decides each step on the ground, on top of `Builder`. `ChestMine.Kept` is what survives a kick.
- `fly/GroundWork`, order `CHESTS` (in `ground.json`): lands, mines, then asks `FlightTasks.goThroughNether` for the trip. The task before it stays until then.
- `fly/TripWork.begin`: a trip that begins where it mined flies on first (that place counts as a spoiled one).

Done:
- [x] ChestMine and its tests in the made-up world
- [x] needs list, refusals, order, Discord and website texts, tests (EnderChestsTripTest)
- [x] README, CHANGELOG
- [x] tried on a local Paper server with an anticheat, 150 to 200 ms delay there and back. The script put the account into the air over real land with 24 obsidian and 60 ender chests. Each time it ended with 40 obsidian, 58 chests, and the trip began. Also kicked beside the chest, kicked with obsidian lying three blocks away, and the proxy ended and started again in the middle.

Not done:
- [ ] a real server. The setting stays off until the owner wants to try it, and then somebody watches the first time.
- [ ] on the local server: no stranger, no fight in the middle (a zombie was put there, but it was done before that came), no night, no refused clicks. Those are only in unit tests.
- It can take a few minutes in the air to find a place, because it has to be more level than for a landing alone.
