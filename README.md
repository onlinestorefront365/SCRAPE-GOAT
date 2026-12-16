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

Requires Node.js 18+. No dependencies.

## Command line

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
- Index is in memory and saved to `data/crawl.json`.

## Test

```sh
npm test
```
