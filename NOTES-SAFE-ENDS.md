# Branch safe-ends

Done:
- Job 1, `trip/Trip.java`: `settle`, `outside`, `further`, `spent`, `begun`. `TripWork.chart` reads the map further out for that.
- Job 2, `core/Supplies.java`, `FlyModule.runsLow`, `GroundWork.landLow` and `rests`, `Order.low`.
- Tests: `TripTest` (further out), `SuppliesTest`, `LowSuppliesTest`. README and changelog.

- A task that goes on by itself (a spiral after a trail) doesn't count as an order to fly on: `Pilot.nextByItself`.
- Whole suite at bb5945f: 1031 tests, none failed. Only README and these notes changed after it.
- Local Paper server: landing when low (day, night, ocean, kick, restart, last elytra, told to fly on), and trips with lava all round the mark.

Next: merge. Nothing is half done.
