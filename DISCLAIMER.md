# Scrape-Goat — disclaimer, read before use

**This software may only be used on websites, servers and files that you own,
or on which you hold the owner's explicit written permission to crawl.**

- **Not a surveillance tool.** It must not be used to monitor, track, profile,
  stalk, identify, or build dossiers on people or organizations, or to collect
  personal data about anyone.
- **Not licensed for that purpose.** No license is granted for any such use;
  it is done without the author's permission (see [LICENSE](LICENSE)).
- **No scraping of third-party sites** you do not control, including to
  bypass access controls, paywalls, logins, `robots.txt`, or rate limits.
- You are solely responsible for compliance with all applicable laws
  (e.g. computer-misuse, copyright, privacy and data-protection laws such as
  GDPR/CCPA) and with any terms of service that apply to you.
- The software is provided "as is", without warranty. The authors accept no
  liability for how it is used.

Built-in safeguards (they reduce, but do not replace, your own responsibility):
the crawler stays on the starting host, obeys `robots.txt` and `Crawl-delay`,
rate-limits itself, identifies itself with an honest User-Agent, never
downloads files (it lists them via `HEAD` only), and requires you to confirm
ownership before every crawl. The web UI listens on `127.0.0.1` only.
