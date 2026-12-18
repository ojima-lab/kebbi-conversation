#!/usr/bin/env bash
# Run from a Termux session on the robot. PRoot shares Android's loopback network.
set -euo pipefail
backend="$(cd "$(dirname "${BASH_SOURCE[0]}")/../backend" && pwd)"
container=kebbi-fastapi
action="${1:-start}"

case "$action" in
  setup|start|check) ;;
  *) echo "Usage: bash kebbi-backend.sh [setup|start|check]" >&2; exit 2 ;;
esac
if ! command -v proot-distro >/dev/null; then
  echo "Termuxで pkg install proot-distro を実行してください。" >&2
  exit 1
fi

# Termux has additional Android mounts. Keep them out of the guest.
guest=(proot-distro login "$container")
if [[ -n "${TERMUX_VERSION:-}" || -n "${ANDROID_ROOT:-}" ]]; then
  guest+=(--isolated)
fi
guest+=(--bind "$backend:/mnt" --work-dir /mnt --)
if [[ "$action" == setup ]]; then
  installed="$(proot-distro list --quiet)"
  if ! grep -Fxq "$container" <<<"$installed"; then
    proot-distro install python:3.11-slim-bookworm --name "$container"
  fi
  "${guest[@]}" /usr/local/bin/python -m venv /opt/kebbi
  "${guest[@]}" /opt/kebbi/bin/python -m pip install --no-cache-dir --only-binary=:all: -r requirements.txt
  "${guest[@]}" /opt/kebbi/bin/python -m pip check
fi

exec "${guest[@]}" /opt/kebbi/bin/python on_device.py "$action"
