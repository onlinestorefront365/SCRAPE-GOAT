#!/system/bin/sh
# First-run installer: proot + Debian rootfs + Python/Node/BBOT, all inside
# this app's storage. Downloads on first run only (~a few hundred MB).
set -e
cd "$HOME"
ARCH=$(uname -m)
case "$ARCH" in aarch64|arm64) PA=arm64; DA=arm64;; x86_64) PA=x86_64; DA=amd64;; *) echo "Unsupported arch: $ARCH"; exit 1;; esac
mkdir -p bin rootfs
if [ ! -x bin/proot ]; then
  echo "STATUS: 5 Downloading proot (small)..."
  curl -L -o bin/proot "https://github.com/proot-me/proot/releases/download/v5.4.0/proot-v5.4.0-$PA-static" || wget -O bin/proot "https://github.com/proot-me/proot/releases/download/v5.4.0/proot-v5.4.0-$PA-static"
  chmod +x bin/proot
fi
if [ ! -x rootfs/bin/bash ]; then
  echo "STATUS: 15 Downloading Debian (few hundred MB, several minutes)..."
  curl -L -o rootfs.tar.xz "https://images.linuxcontainers.org/images/debian/bookworm/$DA/default/20240101_05%3A24/rootfs.tar.xz" || wget -O rootfs.tar.xz "https://images.linuxcontainers.org/images/debian/bookworm/$DA/default/20240101_05%3A24/rootfs.tar.xz"
  tar -xf rootfs.tar.xz -C rootfs
fi
echo "nameserver 8.8.8.8" > rootfs/etc/resolv.conf
cat > bin/debian << 'WRAP'
#!/system/bin/sh
exec "$HOME/bin/proot" -0 -r "$HOME/rootfs" -b /dev -b /proc -b /sys -b "$HOME:/root/host" -w /root /bin/bash -lc "$*"
WRAP
cat > bin/bbot << 'WRAP'
#!/system/bin/sh
exec "$HOME/bin/debian" "/opt/bbot-venv/bin/bbot $*"
WRAP
cat > bin/bbot-server << 'WRAP'
#!/system/bin/sh
exec "$HOME/bin/debian" "cd /root/host && node server.js"
WRAP
chmod +x bin/debian bin/bbot bin/bbot-server
echo "STATUS: 50 Installing Python, Node and BBOT (longest part, keep app open)..."
( while true; do echo "STATUS: 50 Still installing... $(date +%H:%M:%S)"; sleep 20; done ) & HB=$!
debian "apt-get update && apt-get install -y python3 python3-pip python3-venv nodejs curl ca-certificates && python3 -m venv /opt/bbot-venv && /opt/bbot-venv/bin/pip install --upgrade pip && /opt/bbot-venv/bin/pip install bbot && /opt/bbot-venv/bin/bbot --version && node --version"
kill $HB 2>/dev/null
echo "STATUS: 100 Done. Tap Start BBOT server, then use the GUI."
