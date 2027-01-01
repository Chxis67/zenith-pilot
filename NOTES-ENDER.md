# Obsidian from ender chests, before a trip

Branch `ender-chests`, cut from `website`. Setting `fly.enderChests`, off.

How it fits together:
- `core/EnderChests` counts: what it may use, and why not. `core/NetherTrip` adds that to the needs list.
- `ground/ChestMine` decides each step on the ground, on top of `Builder`. `ChestMine.Kept` is what survives a kick.
- `fly/GroundWork`, order `CHESTS` (in `ground.json`): lands, mines, then asks `FlightTasks.goThroughNether` for the trip. The task before it stays until then.
- `fly/TripWork.begin`: a trip that begins where it mined flies on first (that place counts as a spoiled one).

Done:
- [x] ChestMine and its tests in the made-up world
