# Notes: leave out what is already searched (branch skip-searched)

Done: the planner (`task/Skip`), what was seen (`world/SeenIndex`), the flight (`Legs`, `PatternFlight`), orders and answers (`FlightTasks`),
commands, website, docs and tests (`SkipTest`, `SkipTasksTest`, `SavedWorldMapTest`). `BOXES=3000` in the environment tries more maps.
The demo `job-skip` shows a box that is half known.

Not done:
- Telling the bot's own land from land that came from Xaero. The map would need a mark for each chunk, and what is there already has none.
- Counting from when land was seen last. That takes a second time for each chunk in the tile files.
- Not flown on a real server.
