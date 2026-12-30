# Move-backs: where this stands (2026-12-30, 04:30)

Branch `pullback`, not pushed. Everything builds and all unit tests pass.

- `b06a081` the rule for resting the saving (in main as `b09a355`, on the VM since 04:06)
- `747dc36` stand still for late chunks, right order of answers around a teleport
- `42d2cf2` the recorder, off by default (`fly.recordMoveBacks`)

`b06a081` has the global Git address as author, not the noreply one the repo uses. It is already in main's history.

## Known for sure

- Zenith's glide is the same as the game's: at most 2e-6 blocks apart per tick over 144,000 ticks, up to 53 blocks/s, also
  at coordinates of 29 million (`Swing.java`, a calculation outside the game).
- On 2b2t nearly all move-backs in the air had a negative teleport id, as Grim's do, and put the bot within one step of the
  border of a chunk it was about to enter. "Waiting for the world to load" came next to a move-back four times.
- Grim's code counts a chunk as loaded only once a ping sent after it is answered, and moves back whoever enters another.
- With the chestplate on we sent answers between a teleport and our answer to it. Grim's code refuses that and moves back
  again. Seen locally as long series.
- Paper only sends a player's own glide state while its chunk ticks entities (read in the 1.21.4 jar). Next to missing land
  the "not gliding" message doesn't come, and Grim refuses another start there.

## Believed, not proven

- Late chunks are the main cause on 2b2t, and it runs Grim or something like it.
- The restarts missed on 2b2t have the same reason as the ones here (the message doesn't come next to missing land).
- Why the PC had only 3 move-backs in 50 minutes is open. Both ask for more than the server's view distance of 8. The
  bot's chunk supply on 2b2t was never measured.
- The cost on 2b2t should be far below the 10 % measured here, since chunks were scarcer here. A guess.

## Tried here (Paper 1.21.4 + Grim, 20 new chunks per second, untouched land)

| Jar | Flight | Moved back by the server | Restarts missed | Standing still |
|---|---|---|---|---|
| main `b09a355` | 278 s | 535 in 16 bursts | 47 of 443 | - |
| first try | 29 s | 0 | 0 | kicked for floating: jump stayed pressed, fixed |
| second try | 190 s | 0 | 9 | 299 ticks |
| last build before the commits | 263 s | 0 | 0 of 388 | 536 ticks, about 10 % of the time |

"pulls 1" in the new flights is the test script's own teleport. No durability was lost with the chestplate on.
Average speed 23.7 blocks/s before and 21.0 after, over flights of different length, so only a rough comparison.

## Not done

- The committed jar itself (`final.jar`) has only had its unit tests. The flight with it was stopped at the start. The
  flight in the last row was the same flying code; after it only the recorder and one method name changed.
- No flight longer than about 4.5 minutes, no kick, death or handover to a player tried with the new code.
- Long waits (the elytra goes on after 20 ticks, a look packet after 45) never came up on purpose. If the message stays
  away for 80 ticks in the middle of a climb, the server can still kick for floating.
- Not tried on 2b2t.

## Next steps

1. Scripts: `build/pullback-test/` in this worktree (ignored by Git, gone after `gradlew clean`). They point to the folder
   they ran in, `ws-pullback in the scratchpad`, with the server in
   `paper/` and the proxy in `z/`. If Windows cleaned that up, both have to be set up again.
2. In that folder: `bash pp.sh start` (port 25596, wait for "Done" in `paper/server.log`), then `bash go.sh final.jar`
   (proxy on 25599, starts a flight), then `bash report.sh` every few minutes. Fly 15 minutes or more.
3. Stop with `bash px.sh stop` and `bash pp.sh stop`.
4. Set `player-max-chunk-generate-rate` in `paper/config/paper-global.yml` to 10 for long waits, and to 30 for old jar
   against new jar with few late chunks.
5. Build: `./gradlew --no-daemon -Dorg.gradle.jvmargs=-Xmx768m build`. `jar` alone doesn't update the file in `build/libs`.
6. Then merge into main and fly on 2b2t with `fly.logFlight` and `fly.recordMoveBacks` on. In the log, `bursts` should stay
   near 0 while `waited` grows a little. `ahead` is the distance in blocks to the first chunk that doesn't count.
7. If move-backs still come, read `plugins/config/zenith-pilot/move-backs`: with `ahead` near 0 before a BACK line it is
   still the chunks, with a large `ahead` it is something else.
