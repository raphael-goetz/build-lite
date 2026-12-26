#!/usr/bin/env sh
# Accompanies a server through the update from Minecraft 1.21 to 26.1 or newer.
# Run it in the server's folder while the server is stopped. See docs/UPGRADE-26.3.md.
#
#   migrate-worlds.sh prepare   before the update: back up everything, list all worlds
#   migrate-worlds.sh verify    after the update: compare all worlds to the newest backup
set -eu

jar=$(ls -t plugins/build-lite*-all.jar 2>/dev/null | head -n 1)
if [ -z "$jar" ]; then
    echo "No plugins/build-lite-*-all.jar found. Are you in the server's folder?" >&2
    exit 2
fi

case "${1:-}" in
prepare)
    java -jar "$jar" backup
    echo
    java -jar "$jar" check
    ;;
verify)
    backup=$(ls -d ../build-lite-backup-* 2>/dev/null | sort | tail -n 1)
    if [ -z "$backup" ]; then
        echo "No backup found next to the server, only checking the worlds." >&2
        java -jar "$jar" verify
    else
        java -jar "$jar" verify --backup "$backup"
    fi
    ;;
*)
    echo "Usage: $0 prepare|verify" >&2
    exit 2
    ;;
esac
