# Branch safe-ends

Done:
- Job 1, `trip/Trip.java`: `settle`, `outside`, `further`, `spent`, `begun`. `TripWork.chart` reads the map further out for that.
- Job 2, `core/Supplies.java`, `FlyModule.runsLow`, `GroundWork.landLow` and `rests`, `Order.low`.
- Tests: `TripTest` (further out), `SuppliesTest`, `LowSuppliesTest`. README and changelog.

- A task that goes on by itself (a spiral after a trail) doesn't count as an order to fly on: `Pilot.nextByItself`.
- Whole suite at bb5945f: 1031 tests, none failed. After it came `Trip.onward` and `anew` (land away from the mark when it was bad there); TripTest, NetherTripTest, SkyTripTest, DangerTest, FloorTest, HandoverTest and LowSuppliesTest passed on that, the whole suite was not run again.
- Local Paper server: landing when low (day, night, ocean, kick, restart, last elytra, told to fly on), and four trips with lava all round the mark (two through, two without a place).

Next: merge. Nothing is half done.
