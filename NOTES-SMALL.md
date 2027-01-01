# Notes for the branch small-things

1. Older days on the website: done. `diary-days.json`, `/api/days`, "Earlier days" under "Today".
2. Never forget a split: done. `task/Splits.java`, `splits.json`, `/api/splits`, order `split`, `.pilot splits [follow <number>]`.
   Files `trail-<time>.json` of older versions are read once. A new trail no longer gets the splits of the one before it.
3. Circle around a find once: done. `task/Round.java` is flown on top of the flight, `task/Rounds.java` says which finds get one (`rounds.json`),
   `StashFinder.wentAround` adds to the notes, `.pilot circle <on/off>`, order `circle`. Not tried on a real server.

Next: nothing left here but merging.
