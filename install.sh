#!/bin/sh
set -eu
umask 077
cd "$(dirname "$0")"
unit_dir=${XDG_CONFIG_HOME:-$HOME/.config}/systemd/user
unit=$unit_dir/remote-pi.service
bin=$HOME/.local/bin/remote-pi
for tool in go pi systemctl qrencode; do
    command -v "$tool" >/dev/null || { echo "Missing command: $tool" >&2; exit 1; }
done
if ! state=$(systemctl --user show --property=LoadState --property=ActiveState remote-pi.service); then
    echo 'Could not query remote-pi.service status from the systemd user manager. No change.' >&2
    exit 1
fi
newline='
'
case "$state" in
    LoadState=loaded"$newline"ActiveState=inactive|\
    LoadState=not-found"$newline"ActiveState=inactive|\
    ActiveState=inactive"$newline"LoadState=loaded|\
    ActiveState=inactive"$newline"LoadState=not-found) ;;
    *)
        case "$newline$state$newline" in
            *"${newline}ActiveState=active$newline"*)
                echo 'Remote Pi is active. Stop it before an upgrade to avoid loss of live sessions.' >&2 ;;
            *)
                echo 'The systemd user manager did not confirm remote-pi.service is inactive. No change.' >&2 ;;
        esac
        exit 1 ;;
esac
if [ -e "$unit" ] && ! grep -qx 'Description=Remote Pi user service' "$unit"; then
    echo 'Another remote-pi.service exists. No change.' >&2
    exit 1
fi
if [ -e "$bin" ] && [ ! -e "$unit" ]; then
    echo 'A remote-pi executable already exists. No change.' >&2
    exit 1
fi
# Use the same Pi and runtime as the shell. Do not copy credentials.
case "$PATH" in *[!a-zA-Z0-9_./:+-]*) echo 'Unsupported PATH characters.' >&2; exit 1;; esac
mkdir -p "$HOME/.local/bin" "$unit_dir"
go build -trimpath -o "$bin" ./cmd/remote-pi
chmod 700 "$bin"
cat > "$unit" <<EOF
[Unit]
Description=Remote Pi user service

[Service]
ExecStart=%h/.local/bin/remote-pi serve --phone auto
Environment="PATH=$PATH"
Restart=on-failure
RestartSec=5
UMask=0077

[Install]
WantedBy=default.target
EOF
systemctl --user daemon-reload
systemctl --user enable --now remote-pi.service
cat <<'EOF'
Before pairing, allow TCP port 8443 in https://login.tailscale.com/admin/acls
If no rule covers this connection, add this entry to the grants array:
  {"src":["*"],"dst":["*"],"ip":["tcp:8443"]}
This default example allows access to port 8443 on all tailnet devices, not only Remote Pi.
For less access, restrict src to your phone and dst to your PC.
EOF
if ! "$bin" check-tailnet; then
    echo 'Warning: Remote Pi is installed. Connect Tailscale before pairing.' >&2
elif [ -t 0 ] && [ -t 1 ]; then
    exec "$bin" pair
else
    echo 'Remote Pi is installed. Run remote-pi pair in a private terminal.'
fi
