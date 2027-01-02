# Compare two versions before an update

One command lets two versions fly through the same made-up worlds and says whether the new one flies and follows trails better or worse:

    bash tools/compare-versions.sh f72529f a93c560     # old, new
    bash tools/compare-versions.sh v0.11               # v0.11 against this folder as it is now, also what isn't committed
    bash tools/compare-versions.sh --quick v0.11       # fewer worlds

A version is a commit, a tag, a branch, or a folder with a copy of the repository. On Windows it runs in Git Bash. It needs a JDK of
Java 21 or newer.

It takes about four minutes, and about one with `--quick`. It uses at most 4 threads and a bit over 1 GB of memory (the two builds come first
and are smaller), and everything runs below the other programs on the PC.

The last line says the result. The command ends with:

| Exit code | Meaning |
|---|---|
| 0 | The new version isn't clearly worse in anything |
| 1 | It is clearly worse in something |
| 2 | They couldn't be compared, for example because one doesn't build |

## What it measures

| | Worlds (quick) | |
|---|---|---|
| Long trail | 200 (40) | A winding trail of 400 to 800 chunks with gaps, missing chunks and other trails across it: how much of it was followed, and how many blocks that took |
| Crossing | 300 (60) | One or two other trails go through the place where ours bends or has a gap: whether it stays on ours |
| Split | 100 (30) | A trail with two arms: whether it goes into one without turning back, and comes back for the other |
| Spiral, lanes, box | 200 (60) each | Holes in the land, and blocks flown for each chunk. Half of the flights are thrown far away once |
| Nether | 200 (40) | Trips of 1,200 blocks through low halls over lava, a quarter each as on 2b2t, with a server that refuses the glide, with rockets that fail, and with everything at once and ghasts: whether it arrives, deaths, damage, touches of lava, the way, rockets |
| In lava | 120 (30) | Starts from deep in lava: whether it gets out, and what that costs |

The way and the rockets of a trip only count in worlds where both versions arrived.

All of it is judged by where the account really is in the made-up world, never by what the plugin says of itself. The numbers of each
world are in `build/compare/old.json` and `new.json`.

## When it says "better" or "worse"

World 17 is the same for both versions, so each world is compared with itself. If both were equally good, old and new could change places
in every world. So it lets them do that at random, 20,000 times, and counts how often the difference gets as large as the real one. It
says "better" or "worse" when that is less than once in 1000 times, and when the difference is at least 1% of the old number.

"Same (not sure)" means there is a difference that may be luck. Without `--quick` it sees more. With 20 things measured, a change that
only mixes things up still gets a wrong "better" or "worse" in about 1 of 50 comparisons.

"Worlds that differ" shows whether anything changed at all. The flights have no luck of their own, so 0 means that both flew exactly the same.

## Why the measuring code comes from the new version

Measured with its own code each, two versions would fly in different worlds, and a better number could come from an easier test. So the same
code measures both. It is that of the new version, compiled once against each version's own classes. Each version flies with all of its own
code, and only the world around it is the same. If the new version is from before there was measuring code, that of the folder you run it
from is used, and it says so.

This works as long as the old version can be called in the same way. The compiler checks that, part by part (trails, patterns, nether). What
doesn't fit isn't guessed: it says "NOT MEASURED". v0.11 for example has no nether. Two things follow from this:

- When you change how `TrailFlight`, `PatternFlight`, `Legs` or `NetherFlight` are called, older versions can't be measured in that part
  any more. Keep the old way to call it for as long as you want to compare.
- What only the new version can do isn't in the table, such as leaving out land that is already searched.

## What it can't tell

- **Nothing about the real server.** The land, the server and the monsters are made up. It is there to find what an update broke, not to
  say how well it will fly on 2b2t.
- **Only these parts.** Pitch40, saving the elytra, building portals, fights on the ground, Discord and the website aren't flown here. The
  tests look at those.
- **Rare things.** Deaths in one of 1,000 trips don't show up in 200. When all worlds that differ changed the same way, it takes about 12 of them before it is sure.
- **Trade-offs.** A wider gap leaves holes but needs fewer blocks. Then it says worse in one and better in the other, and a person decides.

## Measure something new

The measuring code is in `src/measure` and uses the simulators in `src/test`. It isn't part of `gradlew test`. A part is a class that
implements `Measure.Part` and is listed in `Measure.PARTS`. Give a number for each seed, and use nothing of the plugin that an old version
doesn't have.
