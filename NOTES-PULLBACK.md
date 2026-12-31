# Move-backs: where this stands (2026-12-30, afternoon)

Old working notes, kept because they explain why the flying is the way it is. The changes are in `main` since then; for what came later see
the [changelog](CHANGELOG.md). The commit names are from our own working copy and differ on GitHub, and the test scripts named here aren't in
this repository.

- `b06a081` the rule for resting the saving (in main as `b09a355`, on the VM since 04:06)
- `747dc36` stand still for late chunks, right order of answers around a teleport
- `42d2cf2` the recorder, off by default (`fly.recordMoveBacks`)
- `b191606` the comparison without the chestplate only in extreme cases
- `1a5d143`, `53f1ee6`, `c9935ec` getting through long waits without a kick for floating
- `6e019de` no early restart after a silence about the glide
- `5b84b73` shorter rests after a lost glide
- `927ed29` careful climbs after silences of 3 seconds, instead of after waits of 1 second

`c9935ec` is on the VM since 14:35, the last three are not.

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

- In the night on 2b2t, 8.7 hours, the longest wait for a chunk was 22 ticks. Each line "Waiting for the world to load"
  in that log is one tick, not one second.
- The server's look at whether someone floats only changes when something comes from the client. A look packet without a
  glide counts as floating.

- `c9935ec` on 2b2t, 14:35 to 14:56: 2 move-backs instead of about 10 a minute, 1.9 % of the time standing still.
- But it wore the elytra: from 14:57 to 16:56 it lost 119, of which 85 in the 8 rests after "The glide was lost", 29 in
  careful climbs and 5 in climbs while no chunks came. In the five recordings looked at the bot had been standing still next to missing land, where the server says nothing
  about the glide. The land came, and it started again right away.

## Believed, not proven

- Why the glide was lost there: the server's late "not gliding" about the old glide ended the new one. That fits the code
  and the recordings, but they don't contain that message. Newer ones do, as OVER, and the restarts as `rounds`.

- Late chunks are the main cause on 2b2t, and it runs Grim or something like it.
- The restarts missed on 2b2t have the same reason as the ones here (the message doesn't come next to missing land).
- Why the PC had only 3 move-backs in 50 minutes is open. Both ask for more than the server's view distance of 8. The
  bot's chunk supply on 2b2t was never measured.
- The cost on 2b2t should be far below the 10 % measured here, since chunks were scarcer here. A guess.

## Tried here (Paper 1.21.4 + Grim, untouched land)

"Normal" is 30 new chunks a second, where main's jar is moved back about 3 times as often as in the worst hour of the night
on 2b2t. The PC also ran one or two Minecraft games.

| Jar | Flight | Moved back by Grim | Restarts missed | Durability lost with the chestplate on |
|---|---|---|---|---|
| main | 456 s, normal | 417 in 23 bursts | 33 of 595 | 0, but 150 in its own comparison |
| `c9935ec` | 540 s, normal | 0 | 0 of 1,067 | 0 |
| `c9935ec` | 29 min: normal, 3 kicks, 7 teleports, 4 droughts, 10 min at 10 chunks a second | only right after a teleport or rejoin | 0 of 2,344 | 0 |
| `c9935ec` | 13 min with 16 droughts, waits up to 14 s | 0 | 0 of 706 | 0 |

Straight on for 7 minutes, normal: main 30.4 blocks/s with 550 move-backs, `c9935ec` 29.2 with none, so 4 % slower.

With 40 ms of latency in each direction, `927ed29`:

| Flight | Moved back by Grim | Restarts missed | Kicked for floating | Durability lost with the chestplate on |
|---|---|---|---|---|
| 15 min at 10 chunks a second | 0 | 0 of 209 | no (`5b84b73`: twice in 6 min) | 1 |
| 6 min with 8 droughts | 0 | 0 of 279 | no | 0 |
| 16 min: normal, 3 kicks, 7 teleports, 3 droughts, 5 min at 10 chunks a second | only right after a teleport or rejoin | 0 of 1,434 | once, see below | 0 |

That kick: the supply stopped in the middle of a climb. `c9935ec` has the same weakness.

Earlier builds were kicked for floating in the droughts, which led to `1a5d143`, `53f1ee6` and `c9935ec`.

## Not proven

- 2b2t itself. The PC flight there had only 3 move-backs without any of this, and why is still open.
- About 10 durability an hour for the careful climbs on 2b2t, counted on its logs: about 14 silences of 3 seconds an hour.
- When the supply stops for four seconds or more in the middle of a climb, it can still be kicked for floating. In 2.3 hours
  on 2b2t no climb had more than about one second of silence. Always wearing the elytra with less than 32 blocks of land
  ahead would prevent it, but cost about 90 durability an hour there.

## Again

1. Scripts: `build/pullback-test/` in this worktree (ignored by Git, gone after `gradlew clean`). They point to the folder
   they ran in, `ws-pullback` in the scratchpad, with the server in
   `paper/` and the proxy in `z/`.
2. In that folder: `bash pp.sh start`, wait for "Done" in `paper/server.log`, then `bash full.sh <jar>` (40 minutes),
   `bash drytest.sh <jar> 16` or `bash pair.sh`. Results: `python sum2.py <log> [from s] [to s]`, `python waits.py <log>`.
   `python losses.py <log>` counts silences and lost glides. `relay.py 25597 25596 40` between the proxy and the server
   adds latency (`lag.sh`). Even with it the lost glide came only once in 40 minutes here, so only 2b2t can show it is gone.
   Don't delay single packets there: a message that comes apart from its ping gets us moved back, and a real line never does that.
3. Stop with `bash px.sh stop` and `bash pp.sh stop`.
4. Build: `./gradlew --no-daemon -Dorg.gradle.jvmargs=-Xmx768m build`. `jar` alone doesn't update the file in `build/libs`.
5. On 2b2t: `fly.logFlight` and `fly.recordMoveBacks` on. An older jar removes the second one from the config, so set it
   after the new jar is in place and while the proxy is stopped. `bursts` should stay near 0 while `waited` grows a little.
6. If move-backs still come, read `plugins/config/zenith-pilot/move-backs`: with `ahead` near 0 before a BACK line it is
   still the chunks, with a large `ahead` it is something else.
