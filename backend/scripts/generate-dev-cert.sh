#!/usr/bin/env sh
# Creates a self-signed TLS keystore for LOCAL DEVELOPMENT so the API can serve https://localhost:8443.
# Never use this certificate outside your own machine - production uses a certificate from a real CA.
#   usage: scripts/generate-dev-cert.sh [password]
set -eu
PASSWORD="${1:-changeit}"
DIR="$(cd "$(dirname "$0")/.." && pwd)/certs"
STORE="$DIR/dev-keystore.p12"
mkdir -p "$DIR"
if [ -f "$STORE" ]; then echo "Keystore already exists: $STORE (delete it to regenerate)"; exit 0; fi

# SANs cover the desktop, the Android emulator (10.0.2.2) and localhost.
keytool -genkeypair -alias demarket -keyalg RSA -keysize 2048 -validity 365 \
  -storetype PKCS12 -keystore "$STORE" -storepass "$PASSWORD" -keypass "$PASSWORD" \
  -dname "CN=localhost, OU=Dev, O=deMarket, C=ZW" \
  -ext "SAN=dns:localhost,ip:127.0.0.1,ip:10.0.2.2"

echo "Created $STORE"
echo "Set SSL_KEYSTORE_PASSWORD=$PASSWORD (or the password you passed) in your environment / .env"
