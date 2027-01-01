# Update the bot, or go back to an older version

The simple way: log the account out with `.pilot logout`, stop ZenithProxy, put the other jar in `plugins`, start it again, and send `.pilot start`.

The rest of this page is how we do it on our own server while the bot flies. The scripts expect the folders in
[How it is set up](HOW-IT-IS-SET-UP.md), a user `zenith`, ZenithProxy in a `tmux` session called `zenith`, and `fly.logFlight` on. The account's
folder is called `acc101` in them, so change that to yours first.

Both work the same way: put a jar on the server and let `scripts/safe-restart.sh` swap it in. The account is away for about half a minute.

1. Get the jar: from a release on GitHub, or build it with `./gradlew build` (it ends up in `build/libs`).
2. Copy it to the server as `/tmp/zp-new.jar`, and the script as `/tmp/safe-restart.sh`.
3. See whether now is a good time. This changes nothing:

       bash /tmp/safe-restart.sh check

4. Swap it. The first value is the first 16 characters of `sha256sum /tmp/zp-new.jar`, the second a new name for the backup:

       nohup setsid bash /tmp/safe-restart.sh go <first 16 of the sha256> backup-<date> > /tmp/restart.out 2>&1 &

5. Read `/tmp/restart.out`. It ends with `RESTART OK`, or it says what went wrong.

What the script does:

- It only starts when the account flies normally above Y 300 with at least 18 health, 10 food and 2 good elytras.
- It backs up the jar, the settings, the task and the finds in `/srv/zenith/<backup name>`.
- It logs the account out before it stops the program, so nothing can happen to it meanwhile.
- When the account doesn't fly again, or lost elytras or rockets, it puts the old jar back by itself.

Nobody should be watching or playing through the proxy meanwhile; they would be thrown out.

Afterwards `scripts/livewatch.py` shows how it has flown since the start: durability, move-backs, lowest height and health. It only reads:

    sudo python3 -I livewatch.py

## Go back to older settings

The backups hold `config.json` (Zenith itself, with the Discord token: never upload it), `zenith-pilot.json` (the plugin), `task.json`
(what it is flying), `website.json` and `finds.txt`. Stop the service, copy the file back with the owner `zenith`, and start it again.
