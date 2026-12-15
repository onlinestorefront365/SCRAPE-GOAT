# BBOT GUI — instructions

## First time (one time, ~15-30 min, Wi-Fi recommended)
1. Open **BBOT GUI**.
2. Tap the menu (⋮ top right) → **Terminal**.
3. Tap **Install environment**. Leave the app open.
   - It downloads Debian + Python + Node + BBOT into the app (a few hundred MB).
   - You will see lots of text. That is normal.
   - Wait until you see: `Done. Tap Start BBOT server`
   - If you see an error instead, screenshot the last lines and send them.
4. Tap **Start BBOT server**.
   - Wait until you see: `BBOT GUI: http://127.0.0.1:8787`
5. Go back to the main screen (Back button).
6. Server field must read exactly: `http://127.0.0.1:8787`
7. Enter a target you own or are allowed to test, e.g. `example.com`
8. Tap **Start scan**. Output appears below. First scan is slow.

## Every time after that
1. Menu → Terminal → **Start BBOT server** (skip Install).
2. Back → enter target → **Start scan**.

## If it says "server inaccessible / not found"
That means the BBOT server is not running yet. It is NOT a scan error.
- Did Install environment finish with "Done"? If not, run it again.
- Did Start BBOT server show the `http://127.0.0.1:8787` line? If not, screenshot the terminal.
- Is the Server field exactly `http://127.0.0.1:8787`?
- Keep the app open; Android may kill the server if you close the app.

## Defaults
- Modules: `http,dnsbrute`  Presets: `subdomain-enum`
- Results: `~/.bbot/scans/<scan name>/` inside the app environment.
