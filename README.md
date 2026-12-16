# Scrape-Goat

Crawl **your own** website, then either:

- **search its text** Google-style (BM25 ranking, `"exact phrases"`, `-exclusions`, highlighted snippets), or
- **list its files by type** (`pdf`, `docx`, `zip`, …).

> **Disclaimer:** only for websites and files you own or have written
> permission to crawl. This is **not** a surveillance tool and is **not
> licensed** for surveillance, monitoring, profiling, or data harvesting.
> See [DISCLAIMER.md](DISCLAIMER.md).

**License:** none granted. See [LICENSE](LICENSE). Any license is by separate written agreement, at the owner's sole discretion.

**Status:** ongoing project. Its direction is currently unknown and may change at any time, including its scope, terms and name.

Two ways to run it, same features and same UI (`public/index.html`):

- **Android app** (standalone — crawler and search run on the phone, no server)
- **Node command line / local web UI** (Node.js 18+, no dependencies)

## Android app

Build it on GitHub, no computer needed: push to the repo and open the
**Actions** tab. "Build APK" runs the tests and builds the app. Download the
`scrape-goat-apk` artifact, unzip it, tap `app-debug.apk` and allow the install.
Builds from `main` are also published as a GitHub Release (`scrape-goat.apk`),
and the app offers to update itself from the latest release.

Local build (JDK 17, Android SDK): `gradle testDebugUnitTest assembleDebug`.

CI signs every build with the committed `app/debug.keystore`, so new builds can
install over old ones. It is a debug key and protects nothing.

## Command line (Node)

```sh
# optional: install the `scrape-goat` command from this folder
npm link

node src/cli.js crawl https://your-site.example --i-own-this
node src/cli.js search 'pricing "free trial" -legacy'
node src/cli.js files pdf,docx
```

Options for `crawl`: `--max-pages 200`, `--depth 5`, `--delay 500` (ms), `--out data/crawl.json`.
Without `--i-own-this` you are asked to confirm interactively; non-interactive runs abort.

## Web UI

```sh
node src/cli.js serve --port 8080   # http://127.0.0.1:8080 (localhost only)
```

## Behavior / limits

- Stays on the starting host; never follows links off-site.
- Obeys `robots.txt` (incl. `Crawl-delay`), rate-limits, honest User-Agent.
- Files are listed (URL, type, size via `HEAD`), never downloaded.
- Plain HTML only — no JavaScript rendering, no login/session handling.
- Index is in memory and saved to `data/crawl.json` (Node) or the app's private storage (Android).

## Tests

```sh
npm test                       # Node
gradle testDebugUnitTest       # Android (Kotlin port)
```
