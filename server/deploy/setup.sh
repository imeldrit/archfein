#!/usr/bin/env bash
# Sets up (or updates) the Archfein server on an Ubuntu machine. Run as root from the folder holding this script
# and the built server (archfein-server/ from `gradlew installDist`):
#
#   PORT=8443 ./setup.sh
#
# Every secret (database password, TLS keystore password) is generated here, on the server, and stored only in
# /etc/archfein/server.env (root-only). Nothing secret is printed, except the TLS certificate's public
# fingerprint, which the mod pins.
set -euo pipefail

PORT="${PORT:-8443}"
ADMIN_NAME="${ADMIN_NAME:-Eldritt}"
HERE="$(cd "$(dirname "$0")" && pwd)"
ENV_FILE=/etc/archfein/server.env
APP_DIR=/opt/archfein-server
DATA_DIR=/var/lib/archfein

export DEBIAN_FRONTEND=noninteractive
# Only what's missing: a machine that already has Java (21 or newer) keeps it, so other software on it that
# relies on the default `java` isn't switched to another version.
NEED=()
command -v java >/dev/null || NEED+=(openjdk-21-jdk-headless)
command -v psql >/dev/null || NEED+=(postgresql)
command -v curl >/dev/null || NEED+=(curl)
command -v openssl >/dev/null || NEED+=(openssl)
if [ ${#NEED[@]} -gt 0 ]; then
  apt-get update -q
  apt-get install -y -q "${NEED[@]}"
fi
command -v keytool >/dev/null || { echo "keytool (part of a JDK) is missing"; exit 1; }
systemctl enable --now postgresql

id archfein >/dev/null 2>&1 || useradd --system --home "$DATA_DIR" --shell /usr/sbin/nologin archfein
install -d -m 750 -o archfein -g archfein "$DATA_DIR"
install -d -m 700 /etc/archfein

# Secrets: made once, kept on later runs.
if [ ! -f "$ENV_FILE" ]; then
  DB_PASSWORD="$(openssl rand -hex 24)"
  KS_PASSWORD="$(openssl rand -hex 24)"
  ADMIN_UUID="$(curl -fsS "https://api.mojang.com/users/profiles/minecraft/$ADMIN_NAME" | tr -d '\n\r ' \
      | sed -E 's/.*"id" *: *"([0-9a-f]{8})([0-9a-f]{4})([0-9a-f]{4})([0-9a-f]{4})([0-9a-f]{12})".*/\1-\2-\3-\4-\5/')"
  [[ "$ADMIN_UUID" =~ ^[0-9a-f-]{36}$ ]] || { echo "Couldn't find the Minecraft account $ADMIN_NAME"; exit 1; }
  # Only root may read the secrets; the rest of the script keeps the normal umask.
  install -m 600 /dev/null "$ENV_FILE"
  cat > "$ENV_FILE" <<EOF
DB_URL=jdbc:postgresql://localhost:5432/archfein
DB_USER=archfein
DB_PASSWORD=$DB_PASSWORD
PORT=$PORT
KEYSTORE=$DATA_DIR/tls.p12
KEYSTORE_PASSWORD=$KS_PASSWORD
ADMIN_UUID=$ADMIN_UUID
EOF
  chmod 600 "$ENV_FILE"
  echo "Admin ($ADMIN_NAME) is $ADMIN_UUID"
fi
# shellcheck disable=SC1090
source "$ENV_FILE"
sed -i "s/^PORT=.*/PORT=$PORT/" "$ENV_FILE"

# Database and its own user, reachable only from this machine.
sudo -u postgres psql -qtAc "SELECT 1 FROM pg_roles WHERE rolname='archfein'" | grep -q 1 \
  || sudo -u postgres psql -qc "CREATE ROLE archfein LOGIN PASSWORD '$DB_PASSWORD'"
sudo -u postgres psql -qtAc "SELECT 1 FROM pg_database WHERE datname='archfein'" | grep -q 1 \
  || sudo -u postgres psql -qc "CREATE DATABASE archfein OWNER archfein"

# Self-signed TLS certificate (10 years); the mod pins its fingerprint.
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -alias archfein -keyalg EC -groupname secp256r1 -validity 3650 \
    -dname "CN=archfein" -keystore "$KEYSTORE" -storetype PKCS12 \
    -storepass "$KEYSTORE_PASSWORD" -keypass "$KEYSTORE_PASSWORD" >/dev/null
  chown archfein:archfein "$KEYSTORE"
  chmod 600 "$KEYSTORE"
fi

# The app itself.
rm -rf "$APP_DIR.new"
cp -r "$HERE/archfein-server" "$APP_DIR.new"
rm -rf "$APP_DIR"
mv "$APP_DIR.new" "$APP_DIR"
chown -R root:root "$APP_DIR"
chmod -R u=rwX,go=rX "$APP_DIR"
chmod 755 "$APP_DIR"/bin/*
install -m 644 "$HERE/archfein-server.service" /etc/systemd/system/archfein-server.service
systemctl daemon-reload
systemctl enable archfein-server >/dev/null
systemctl restart archfein-server

if command -v ufw >/dev/null && ufw status | grep -q active; then ufw allow "$PORT/tcp" >/dev/null; fi

sleep 3
systemctl --no-pager --lines=5 status archfein-server || true
echo
echo "Certificate SHA-256 fingerprint (pin this in the mod):"
keytool -list -keystore "$KEYSTORE" -storepass "$KEYSTORE_PASSWORD" -alias archfein -rfc \
  | openssl x509 -noout -fingerprint -sha256
