#!/system/bin/sh
# First-run installer: proot + Debian + Python/Node/BBOT inside this app.
set -e
trap '[ -n "$HB" ] && kill $HB 2>/dev/null; echo "STATUS: 0 Install FAILED at line $LINENO. Screenshot the last lines and send them."' ERR 2>/dev/null || true
cd "$HOME"
mkdir -p bin rootfs
# Wrappers first, so Start BBOT server always exists and can report status.
rm -f "$HOME/proot.cfg"
cat > bin/debian << 'WRAP'
#!/system/bin/sh
mkdir -p "$HOME/tmp"
export PROOT_TMP_DIR="$HOME/tmp"
PR_NOSECCOMP=1; PR_ROOT="-0"; PR_BINDS="-b /dev -b /proc -b /sys -b $HOME:/root/host"
[ -f "$HOME/proot.cfg" ] && . "$HOME/proot.cfg"
[ "$PR_NOSECCOMP" = 1 ] && export PROOT_NO_SECCOMP=1
exec "${PROOT:-$HOME/bin/proot}" $PR_ROOT -r "$HOME/rootfs" $PR_BINDS -w /root /bin/bash -lc "export PATH=/opt/bbot-venv/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin; $*"
WRAP
cat > bin/proot-probe << 'WRAP'
#!/system/bin/sh
# Tries proot setting combinations on this phone; saves the first that works.
P="${PROOT:-$HOME/bin/proot}"
export PROOT_TMP_DIR="$HOME/tmp"; mkdir -p "$PROOT_TMP_DIR"
echo "Phone: Android $(getprop ro.build.version.release) (sdk $(getprop ro.build.version.sdk)), kernel $(uname -r), $(uname -m)"
for NS in 1 0; do for R in "-0" ""; do for B in full min; do
  if [ "$B" = full ]; then BINDS="-b /dev -b /proc -b /sys -b $HOME:/root/host"; else BINDS="-b /dev -b /proc -b $HOME:/root/host"; fi
  if [ "$NS" = 1 ]; then OUT=$(PROOT_NO_SECCOMP=1 "$P" $R -r "$HOME/rootfs" $BINDS -w / /bin/true 2>&1); RC=$?
  else OUT=$("$P" $R -r "$HOME/rootfs" $BINDS -w / /bin/true 2>&1); RC=$?; fi
  echo "try noseccomp=$NS root='$R' binds=$B -> exit $RC $(echo "$OUT" | head -c 100)"
  if [ "$RC" = 0 ]; then
    printf 'PR_NOSECCOMP=%s\nPR_ROOT="%s"\nPR_BINDS="%s"\n' "$NS" "$R" "$BINDS" > "$HOME/proot.cfg"
    echo "WORKS: saved these settings."; exit 0
  fi
done; done; done
echo "NONE of the proot settings work on this phone."
exit 1
WRAP
cat > bin/bbot << 'WRAP'
#!/system/bin/sh
exec "$HOME/bin/debian" "/opt/bbot-venv/bin/bbot $*"
WRAP
cat > bin/bbot-server << 'WRAP'
#!/system/bin/sh
if [ ! -e "$HOME/rootfs/usr/bin/node" ] && [ ! -e "$HOME/rootfs/bin/node" ]; then
  echo "STATUS: 0 Environment not installed yet. Tap Install environment and wait for Done."
  exit 1
fi
echo "BBOT server starting (first start can take about 30 seconds)..."
if [ ! -f "$HOME/proot.cfg" ]; then
  echo "Step 1/3: finding proot settings that work on this phone..."
  sh "$HOME/bin/proot-probe" || { echo "FAILED at step 1. Screenshot this screen and send it."; exit 1; }
fi
echo "Step 2/3: entering Debian..."
"$HOME/bin/debian" "echo Debian works; node --version; python3 --version" || { echo "FAILED at step 2: exit code $?. Screenshot this screen and send it."; exit 1; }
echo "Step 3/3: starting BBOT server..."
exec "$HOME/bin/debian" "cd /root/host && node server.js"
WRAP
chmod +x bin/debian bin/bbot bin/bbot-server bin/proot-probe

if ! "${PROOT:-bin/proot}" --version >/dev/null 2>&1; then
  echo "STATUS: 5 Downloading proot (small)..."
  rm -f bin/proot
  curl -fL -o bin/proot "https://github.com/selkies-project/proot-next/releases/latest/download/proot-$(uname -m)"
  chmod +x bin/proot
  "${PROOT:-bin/proot}" --version
fi
if [ ! -e rootfs/bin/bash ]; then
  if [ ! -f rootfs.tar.gz ]; then
    echo "STATUS: 0 Debian not extracted yet. Close this terminal, reopen it, then tap Install environment again."
    exit 1
  fi
  echo "STATUS: 15 Verifying bundled Debian..."
  EXPECTED=7f1aa0b5c351d0542b2066749ed47608e5873bcdd1fd14f4df6f0a05cac02f8e
  SZ=$(wc -c < rootfs.tar.gz)
  # Preloaded (Python/Node/BBOT) rootfs is >50MB and built by CI; only the plain Debian is hash-pinned.
  if [ "$SZ" -lt 50000000 ] && command -v sha256sum >/dev/null 2>&1; then
    ACTUAL=$(sha256sum rootfs.tar.gz | cut -d' ' -f1)
    if [ "$ACTUAL" != "$EXPECTED" ]; then
      # Stale/partial file from an earlier failed install. Delete it so
      # reopening the terminal extracts a fresh bundled copy.
      rm -f rootfs.tar.gz
      echo "STATUS: 0 Old partial Debian removed. Close this terminal, reopen it, then tap Install environment again."
      exit 1
    fi
  fi
  echo "STATUS: 35 Unpacking Debian (bundled, no download)..."
  rm -rf rootfs; mkdir -p rootfs
  if ! tar -xzf rootfs.tar.gz -C rootfs; then
    # Stale/old archive: discard it so a reopen pulls a fresh copy from the app.
    rm -rf rootfs rootfs.tar.gz
    echo "STATUS: 0 Unpack failed. Close this terminal, reopen it, then tap Install environment again."
    exit 1
  fi
  rm -f rootfs.tar.gz
  mkdir -p rootfs/dev rootfs/proc rootfs/sys rootfs/tmp
fi
echo "nameserver 8.8.8.8" > rootfs/etc/resolv.conf
if [ -e rootfs/opt/bbot-venv/bin/bbot ] && [ -e rootfs/usr/bin/node ]; then
  echo "STATUS: 100 Done. Python, Node and BBOT were bundled. Tap Start BBOT server."
  exit 0
fi
echo "STATUS: 50 Installing Python, Node and BBOT (longest part, keep app open)..."
( while true; do echo "STATUS: 50 Still installing... $(date +%H:%M:%S)"; sleep 20; done ) & HB=$!
debian "apt-get update && apt-get install -y python3 python3-pip python3-venv nodejs curl ca-certificates && python3 -m venv /opt/bbot-venv && /opt/bbot-venv/bin/pip install --upgrade pip && /opt/bbot-venv/bin/pip install bbot && /opt/bbot-venv/bin/bbot --version && node --version"
kill $HB 2>/dev/null
echo "STATUS: 100 Done. Tap Start BBOT server, then use the GUI."
