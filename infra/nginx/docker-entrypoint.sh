#!/bin/sh
# X-IDE container entrypoint: WebSocket server (server.jar) + Nginx edge.
set -eu

ROLE="${XIDE_SERVER_ROLE:-full}"
case "$ROLE" in
    full|full-server) ROLE=full ;;
    site|server-site) ROLE=site ;;
    websocket|websocket-server|server-websocket) ROLE=websocket ;;
    *)
        echo "Unsupported XIDE_SERVER_ROLE=$ROLE (expected full, site or websocket)" >&2
        exit 1
        ;;
esac

NGINX_CONFIG="/opt/xide/nginx/$ROLE.conf"
if [ ! -f "$NGINX_CONFIG" ]; then
    echo "Missing nginx configuration: $NGINX_CONFIG" >&2
    exit 1
fi
cp "$NGINX_CONFIG" /etc/nginx/conf.d/default.conf
printf 'Starting X-IDE server role: %s\n' "$ROLE"

CERT_DIR=/etc/nginx/certs
CERT_FILE="$CERT_DIR/server.crt"
KEY_FILE="$CERT_DIR/server.key"
TLS_HOST="${TLS_HOST:-localhost}"
# TLS_HOST_AUTO=1 (set by make run-server when TLS_HOST was auto-detected) allows
# regenerating the persistent certificate when it no longer covers TLS_HOST.
TLS_HOST_AUTO="${TLS_HOST_AUTO:-0}"

mkdir -p "$CERT_DIR"

covers_host() {
    # OpenSSL 3.0 prints "does NOT match certificate" but still exits 0 for
    # -checkip/-checkhost, so the exit status cannot be trusted: parse the output.
    case "$1" in
        *[!0-9.]*)
            openssl x509 -in "$CERT_FILE" -noout -checkhost "$1" 2>/dev/null \
                | grep -q 'does match certificate'
            ;;
        *)
            openssl x509 -in "$CERT_FILE" -noout -checkip "$1" 2>/dev/null \
                | grep -q 'does match certificate'
            ;;
    esac
}

generate_certificate() {
    case "$TLS_HOST" in
        *:*)
            echo "TLS_HOST must be an IPv4 address or DNS hostname" >&2
            exit 1
            ;;
        *[!A-Za-z0-9.-]*|'')
            echo "TLS_HOST must be an IPv4 address or DNS hostname" >&2
            exit 1
            ;;
        *[!0-9.]*)
            HOST_SAN="DNS:$TLS_HOST"
            ;;
        *)
            HOST_SAN="IP:$TLS_HOST"
            ;;
    esac

    SAN="DNS:localhost,IP:127.0.0.1"
    case "$HOST_SAN" in
        DNS:localhost|IP:127.0.0.1) ;;
        *) SAN="$SAN,$HOST_SAN" ;;
    esac

    openssl req -x509 -newkey rsa:3072 -sha256 -nodes -days 3650 \
        -keyout "$KEY_FILE.tmp" \
        -out "$CERT_FILE.tmp" \
        -subj "/CN=$TLS_HOST" \
        -addext "subjectAltName=$SAN" \
        -addext "basicConstraints=critical,CA:FALSE" \
        -addext "keyUsage=critical,digitalSignature,keyEncipherment" \
        -addext "extendedKeyUsage=serverAuth"
    chmod 600 "$KEY_FILE.tmp"
    chmod 644 "$CERT_FILE.tmp"
    mv "$KEY_FILE.tmp" "$KEY_FILE"
    mv "$CERT_FILE.tmp" "$CERT_FILE"
}

if [ -e "$CERT_FILE" ] || [ -e "$KEY_FILE" ]; then
    if [ ! -s "$CERT_FILE" ] || [ ! -s "$KEY_FILE" ]; then
        echo "TLS certificate volume is incomplete; refusing to replace existing key material" >&2
        exit 1
    fi
    if ! covers_host "$TLS_HOST"; then
        if [ "$TLS_HOST_AUTO" = "1" ]; then
            echo "TLS_HOST=$TLS_HOST was auto-detected and is not covered by the existing certificate; regenerating it."
            echo "Student clients that pinned the old fingerprint must re-pin after verifying the new fingerprint."
            rm -f "$CERT_FILE" "$KEY_FILE"
            generate_certificate
        else
            echo "TLS certificate does not cover TLS_HOST=$TLS_HOST; verify TLS_HOST or replace the persistent tls_certs volume." >&2
            exit 1
        fi
    fi
else
    generate_certificate
fi

if ! openssl x509 -in "$CERT_FILE" -noout -checkhost localhost >/dev/null; then
    echo "TLS certificate must cover localhost; replace the persistent tls_certs volume." >&2
    exit 1
fi

covers_host "$TLS_HOST" || {
    echo "TLS certificate does not cover TLS_HOST=$TLS_HOST; verify TLS_HOST or replace the persistent tls_certs volume." >&2
    exit 1
}

printf 'WSS certificate covers localhost, 127.0.0.1, and TLS_HOST=%s\n' "$TLS_HOST"
printf 'WSS certificate SHA-256 fingerprint: '
openssl x509 -in "$CERT_FILE" -noout -fingerprint -sha256 | sed 's/.*=//'

# Classroom folders are served by embedded Javalin servers over HTTPS with this same
# certificate. Export it as PKCS#12 so the JVM can load it without parsing a PEM
# private key; regenerated on every start so it always matches the current cert.
KEYSTORE="$CERT_DIR/server.p12"
openssl pkcs12 -export -in "$CERT_FILE" -inkey "$KEY_FILE" \
    -name xide -out "$KEYSTORE" -passout pass:xide
chmod 644 "$KEYSTORE"

XIDE_SERVER_ROLE="$ROLE" java -jar /opt/xide/server.jar &
exec nginx -g 'daemon off;'
