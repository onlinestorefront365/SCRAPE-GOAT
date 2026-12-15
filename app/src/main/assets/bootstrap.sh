#!/system/bin/sh
# First-run installer: proot + Debian + Python/Node/BBOT inside this app.
set -e
cd "$HOME"
mkdir -p bin rootfs
# Wrappers first, so Start BBOT server always exists and can report status.
cat > bin/debian << 'WRAP'
#!/system/bin/sh
exec "${PROOT:-$HOME/bin/proot}" -0 -r "$HOME/rootfs" -b /dev -b /proc -b /sys -b "$HOME:/root/host" -w /root /bin/bash -lc "$*"
WRAP
cat > bin/bbot << 'WRAP'
#!/system/bin/sh
exec "$HOME/bin/debian" "/opt/bbot-venv/bin/bbot $*"
WRAP
cat > bin/bbot-server << 'WRAP'
#!/system/bin/sh
if [ ! -x "$HOME/rootfs/usr/bin/node" ] && [ ! -x "$HOME/rootfs/bin/node" ]; then
  echo "STATUS: 0 Environment not installed yet. Tap Install environment and wait for Done."
  exit 1
fi
exec "$HOME/bin/debian" "cd /root/host && node server.js"
WRAP
chmod +x bin/debian bin/bbot bin/bbot-server

if ! "${PROOT:-bin/proot}" --version >/dev/null 2>&1; then
  echo "STATUS: 5 Downloading proot (small)..."
  rm -f bin/proot
  curl -fL -o bin/proot "https://github.com/selkies-project/proot-next/releases/latest/download/proot-$(uname -m)"
  chmod +x bin/proot
  "${PROOT:-bin/proot}" --version
fi
if [ ! -x rootfs/bin/bash ]; then
  echo "STATUS: 15 Downloading Debian (about 30 MB, a few minutes)..."
  rm -rf rootfs; mkdir -p rootfs
  curl -fL -o rootfs.tar.gz "https://github.com/debuerreotype/docker-debian-artifacts/raw/refs/heads/dist-arm64v8/bookworm/slim/oci/blobs/rootfs.tar.gz"
  echo "STATUS: 35 Unpacking Debian..."
  tar -xzf rootfs.tar.gz -C rootfs
  rm -f rootfs.tar.gz
fi
echo "nameserver 8.8.8.8" > rootfs/etc/resolv.conf
echo "STATUS: 50 Installing Python, Node and BBOT (longest part, keep app open)..."
( while true; do echo "STATUS: 50 Still installing... $(date +%H:%M:%S)"; sleep 20; done ) & HB=$!
debian "apt-get update && apt-get install -y python3 python3-pip python3-venv nodejs curl ca-certificates && python3 -m venv /opt/bbot-venv && /opt/bbot-venv/bin/pip install --upgrade pip && /opt/bbot-venv/bin/pip install bbot && /opt/bbot-venv/bin/bbot --version && node --version"
kill $HB 2>/dev/null
echo "STATUS: 100 Done. Tap Start BBOT server, then use the GUI."
