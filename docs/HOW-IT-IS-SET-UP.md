# How it is set up

- A small Debian server runs ZenithProxy, one program per account, as the service `zenith@<account>`.
- Everything of an account is in `/srv/zenith/accounts/<account>`: `plugins/zenith-pilot-0.1.0.jar`, `plugins/config/zenith-pilot.json`,
  the map and the finds in `plugins/config/zenith-pilot/`, and `log/latest.log`.
- The owner joins the proxy with the game, tells it what to do in Discord, or uses the website.
- The website only listens on the server itself. From outside it goes through a Cloudflare tunnel, behind Cloudflare Access and a password.
  No port is open in the router.
- `scripts/website-password` sets the website's password.

## A second account

Make another folder under `/srv/zenith/accounts`, with a port, website port and Discord channel of its own, and start `zenith@<name>`.

## Never in this repository

Tokens, passwords, webhooks, real coordinates, the saved map, recordings of flights, the account's `config.json`, and pictures from the game.

## Branches

| Branch | What it is |
|---|---|
| `main` | What flies on 2b2t, plus these documents |
| `next-version` | The next small version for the account |
| `look-and-pause` | Smaller things that wait for later |
| `monsters` | The nether version with fighting and all safety rules |
| `sky-portal` | The nether version with the portal in the air; joins the others |
| `climb` | Getting up fast after the nether |
