# How it is set up

This is how our own bot runs. You don't have to do it the same way: the plugin only needs ZenithProxy.

- A small Debian server runs ZenithProxy, one program per account, as the service `zenith@<account>`. The service itself isn't in this repository.
- Everything of an account is in `/srv/zenith/accounts/<account>`: `plugins/zenith-pilot-0.1.0.jar`, `plugins/config/zenith-pilot.json`,
  the map and the finds in `plugins/config/zenith-pilot/`, and `log/latest.log`.
- The owner joins the proxy with the game, tells it what to do in Discord, or uses the website.

## The website

- It only listens on the machine itself (`127.0.0.1`, port 8642). Both can be changed in `plugins/config/zenith-pilot/website.json`.
- It shows where the account is and can steer it, and it speaks plain HTTP. So don't open its port to the internet. To reach it from outside,
  put something with HTTPS and a login of its own in front, and set `https` to `true` in that file.
- The first start makes a random password and writes it to `website-password.txt` in the same folder. The file goes away after the first login.
- For another password, write it as `newPassword` in `website.json` and start again. With the folders above, `scripts/website-password <account>`
  does it without a restart.

## A second account

Make another folder under `/srv/zenith/accounts`, with a port, website port and Discord channel of its own, and start `zenith@<name>`.

## Never in this repository

Tokens, passwords, webhooks, real coordinates, the saved map, recordings of flights, the account's `config.json`, and pictures from the game.
Keep them out of issues and logs you share, too: with `fly.logFlight` on, the log has the account's coordinates in it.

## Branches

| Branch | What it is |
|---|---|
| `main` | What flies on 2b2t, plus these documents |
| `next-version` | The next small version for the account |
| `look-and-pause` | Smaller things that wait for later |
| `sky-portal` | The nether version with the portal in the air; joins the others |
| `monsters`, `climb`, `piglins`, `nether-tight`, `nether-tight-2` | Parts of the nether version |

The nether branches have only been tried on local servers.
