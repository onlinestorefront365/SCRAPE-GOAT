# BBOT GUI server

This is the piece the Android app talks to. It runs BBOT on a real Linux
machine (a PC, a VPS, a Raspberry Pi — anything, as long as it's Linux/macOS,
not the phone) and exposes a small HTTP API that the app's "Server" field
points at.

## Option A: plain machine (recommended to start)

Requirements: Python 3.9+, Node.js 18+.

```sh
pip install bbot
cd server
BBOT_TOKEN=$(node -e "console.log(require('crypto').randomBytes(24).toString('hex'))")
echo "Your token: $BBOT_TOKEN"   # put this into the app's "Access token" field
HOST=0.0.0.0 BBOT_TOKEN=$BBOT_TOKEN node server.js
```

Then in the app, set Server to `http://<this machine's address>:8787` and
Access token to the value printed above.

**Reachability:** the phone needs a network path to this machine. Easiest
and safest: install [Tailscale](https://tailscale.com) on both the server
and the phone (free for personal use) and use the Tailscale IP — nothing is
exposed to the public internet. A VPS with a public IP works too, but then
the token is the only thing stopping a stranger from running scans through
it, so don't skip setting `BBOT_TOKEN`.

## Option B: Docker

```sh
cd server
docker build -t bbot-gui-server .
docker run -d --name bbot-gui -p 8787:8787 \
  -e HOST=0.0.0.0 -e BBOT_TOKEN=<your-generated-token> \
  bbot-gui-server
```

## Notes

- Leaving `HOST` unset (defaults to `127.0.0.1`) means only that machine
  itself can reach the server — fine for testing locally, useless for a
  phone on another device.
- The server refuses to start bound to anything other than localhost unless
  `BBOT_TOKEN` is set, so you can't accidentally expose an unauthenticated
  scanner.
- Scan results land in `~/.bbot/scans/<name>/` on the server machine, not on
  the phone.
