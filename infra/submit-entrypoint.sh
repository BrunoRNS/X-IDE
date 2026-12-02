#!/bin/sh
# X-IDE submit worker entrypoint: firewall first, then the outbound-only worker.
set -eu

# Docker masks several paths under /proc with tmpfs/null mounts. nsjail can only
# mount a fresh procfs when the original /proc has no overmounts, so remove the
# masks inside this container's mount namespace. Sandboxed programs still get a
# brand-new procfs in their own PID namespace.
for mountpoint in $(awk '/\/proc\// { print $5 }' /proc/1/mountinfo); do
    umount "$mountpoint" 2>/dev/null || true
done

if ! /opt/xide/firewall.sh; then
    echo "submit worker: firewall failed; refusing to start without egress isolation" >&2
    exit 1
fi

# The worker runs on JDK 21 because the JDT language server, used by Java
# debugging, starts with the worker's java.home and its java-debug bundle
# requires JavaSE 21. The worker bytecode itself still targets Java 17.
exec java -jar /opt/xide/submit-all.jar "$@"
