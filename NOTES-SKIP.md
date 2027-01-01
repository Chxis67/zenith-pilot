# Notes: leave out what is already searched (branch skip-searched)

Plan: lanes keep their order. A lane is flown from the first to the last place where land beside it isn't known, turns stay square, lanes with
nothing left are passed. A spiral goes straight to the next piece when that is clearly shorter. `world/SeenIndex` knows what was seen, `task/Skip` plans.
