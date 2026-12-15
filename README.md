# BBOT GUI (native Android)

Kotlin app, full-screen, GUI bundled in `app/src/main/assets/index.html`.
Scans run on the Node/BBOT server: Termux on the same phone
(`server/install-bbot-android.sh`, then `node server.js`), or a computer
running `server/server.js` (set `HOST=0.0.0.0` there only on a trusted
network, and put the computer's address in the app's Server field).

## Build the APK on GitHub (no computer needed)

1. Create a repo (private is fine).
2. Upload everything in this folder to the repo root — including the
   `.github` folder. `settings.gradle` and `.github/workflows/build.yml`
   must sit at the root, not inside a subfolder.
3. Open the repo's **Actions** tab. "Build APK" runs on upload, or tap
   **Run workflow**.
4. Open the finished run, download the **bbot-gui-apk** artifact, unzip it,
   tap `app-debug.apk`, allow install from your browser/files app, install.
