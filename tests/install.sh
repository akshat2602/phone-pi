#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
sandbox=$(mktemp -d)
trap 'rm -rf "$sandbox"' EXIT
export HOME=$sandbox XDG_CONFIG_HOME=$sandbox/config XDG_RUNTIME_DIR=$sandbox/run
mkdir "$sandbox/run" "$sandbox/bin"
for tool in dirname mkdir chmod cat; do ln -s "$(command -v "$tool")" "$sandbox/bin/$tool"; done
for tool in pi qrencode; do ln -s /bin/true "$sandbox/bin/$tool"; done
printf '%s\n' '#!/bin/sh' 'echo "$*" >> "$HOME/commands"' 'test "$2" != is-active' > "$sandbox/bin/systemctl"
printf '%s\n' '#!/bin/sh' 'exec /bin/cp "$HOME/candidate" "$4"' > "$sandbox/bin/go"
chmod +x "$sandbox/bin/systemctl" "$sandbox/bin/go"
cp "$1" "$sandbox/candidate"
PATH=$sandbox/bin ./install.sh > "$sandbox/output" 2>&1 || { tail -10 "$sandbox/output"; exit 1; }
grep -Fq '{"src":["*"],"dst":["*"],"ip":["tcp:8443"]}' "$sandbox/output"
grep -Fq 'https://login.tailscale.com/admin/acls' "$sandbox/output"
grep -q 'Warning: Remote Pi is installed' "$sandbox/output"
grep -q 'enable --now remote-pi.service' "$sandbox/commands"
grep -q '^ExecStart=%h/.local/bin/remote-pi serve --phone auto$' "$XDG_CONFIG_HOME/systemd/user/remote-pi.service"
for cmd in pair list revoke; do
    if PATH=$sandbox/bin "$HOME/.local/bin/remote-pi" "$cmd" 2> "$sandbox/error"; then exit 1; fi
    grep -q 'Tailscale is not installed' "$sandbox/error"
done
