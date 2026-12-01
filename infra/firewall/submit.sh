#!/bin/sh
# X-IDE submit worker firewall.
#
# The worker only needs to reach the main server (and Docker DNS) to keep its
# outbound WebSocket. Everything else is dropped, including IPv6. The sandbox
# user is blocked before the server allow rule so an engine that shares the
# container network namespace (the debug profile) cannot reach the main server.
set -eu

ENABLED="${SUBMIT_FIREWALL_ENABLED:-true}"
if [ "$ENABLED" != "true" ] && [ "$ENABLED" != "1" ]; then
    echo "submit firewall: disabled by SUBMIT_FIREWALL_ENABLED=$ENABLED"
    exit 0
fi

if ! command -v iptables >/dev/null 2>&1; then
    echo "submit firewall: iptables is not installed" >&2
    exit 1
fi

SERVER_HOST="${SUBMIT_SERVER_IP:-172.20.0.10}"
SERVER_PORT="${SUBMIT_SERVER_PORT:-8443}"
# A standalone worker may be configured with a public hostname instead of a
# Compose IP. iptables needs a literal address, so resolve it once at startup.
if printf '%s' "$SERVER_HOST" | grep -Eq '^[0-9.]+$'; then
    SERVER_IP="$SERVER_HOST"
else
    SERVER_IP="$(getent ahostsv4 "$SERVER_HOST" | awk 'NR == 1 { print $1 }')"
fi
if [ -z "$SERVER_IP" ]; then
    echo "submit firewall: cannot resolve SUBMIT_SERVER_IP=$SERVER_HOST" >&2
    exit 1
fi
SANDBOX_UID="${SUBMIT_SANDBOX_UID:-65534}"
SANDBOX_GID="${SUBMIT_SANDBOX_GID:-65534}"
DNS_IP="${SUBMIT_DNS_IP:-127.0.0.11}"
DNS_PORT="${SUBMIT_DNS_PORT:-53}"

apply() {
    # idempotent: start from an empty OUTPUT chain inside this container
    iptables -F OUTPUT
    iptables -P INPUT DROP
    iptables -P FORWARD DROP
    iptables -P OUTPUT DROP
    iptables -A INPUT -i lo -j ACCEPT
    iptables -A INPUT -m conntrack --ctstate ESTABLISHED,RELATED -j ACCEPT
    iptables -A OUTPUT -o lo -j ACCEPT
    # The sandbox user may only use loopback (DAP), never the main server.
    iptables -A OUTPUT -m owner --uid-owner "$SANDBOX_UID" -o lo -j ACCEPT
    iptables -A OUTPUT -m owner --uid-owner "$SANDBOX_UID" -j DROP
    iptables -A OUTPUT -m conntrack --ctstate ESTABLISHED,RELATED -j ACCEPT
    # Docker DNS is required while the server is addressed by name.
    iptables -A OUTPUT -p udp -d "$DNS_IP" --dport "$DNS_PORT" -j ACCEPT
    iptables -A OUTPUT -p tcp -d "$DNS_IP" --dport "$DNS_PORT" -j ACCEPT
    # The only external destination this worker may reach.
    iptables -A OUTPUT -p tcp -d "$SERVER_IP" --dport "$SERVER_PORT" -j ACCEPT
    echo "submit firewall: OUTPUT allows only ${SERVER_IP}:${SERVER_PORT} and ${DNS_IP}:${DNS_PORT}"
}

apply

if command -v ip6tables >/dev/null 2>&1; then
    ip6tables -F OUTPUT || true
    ip6tables -P INPUT DROP || true
    ip6tables -P FORWARD DROP || true
    ip6tables -P OUTPUT DROP || true
    ip6tables -A INPUT -i lo -j ACCEPT || true
    ip6tables -A OUTPUT -o lo -j ACCEPT || true
    ip6tables -A OUTPUT -m conntrack --ctstate ESTABLISHED,RELATED -j ACCEPT || true
    echo "submit firewall: IPv6 egress blocked"
fi
