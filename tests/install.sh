#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
sandbox=$(mktemp -d)
trap 'rm -rf "$sandbox"' EXIT
export HOME=$sandbox XDG_CONFIG_HOME=$sandbox/config XDG_RUNTIME_DIR=$sandbox/run
mkdir "$sandbox/run" "$sandbox/bin"
for tool in dirname mkdir chmod cat grep; do ln -s "$(command -v "$tool")" "$sandbox/bin/$tool"; done
for tool in pi qrencode; do ln -s /bin/true "$sandbox/bin/$tool"; done
export query='--user show --property=LoadState --property=ActiveState remote-pi.service'
cat > "$sandbox/bin/systemctl" <<'STUB'
#!/bin/sh
printf 'systemctl %s\n' "$*" >> "$HOME/commands"
case "$#:$*" in
    "5:$query")
        case "$state" in
            query-error) echo 'synthetic manager unavailable' >&2; exit 1 ;;
            loaded-reverse) printf '%s\n' ActiveState=inactive LoadState=loaded ;;
            loaded|not-found) printf '%s\n' "LoadState=$state" ActiveState=inactive ;;
            safe-error) printf '%s\n' LoadState=loaded ActiveState=inactive; exit 1 ;;
            masked) printf '%s\n' LoadState=masked ActiveState=inactive ;;
            malformed) printf '%s\n' LoadState=loaded 'ActiveState: inactive' ;;
            *) printf '%s\n' LoadState=loaded "ActiveState=$state" ;;
        esac ;;
    '4:--user is-active --quiet remote-pi.service') echo 'synthetic manager unavailable' >&2; exit 1 ;;
    '2:--user daemon-reload'|'4:--user enable --now remote-pi.service') [ "$state" != query-error ] ;;
    *) exit 1 ;;
esac
STUB
printf '%s\n' '#!/bin/sh' 'printf "go %s\n" "$*" >> "$HOME/commands"' 'exec /bin/cp "$HOME/candidate" "$4"' > "$sandbox/bin/go"
cp "$1" "$sandbox/candidate"
bin=$HOME/.local/bin/remote-pi
unit=$XDG_CONFIG_HOME/systemd/user/remote-pi.service
mkdir -p "${bin%/*}" "${unit%/*}"
printf '%s\n' '#!/bin/sh' 'exit 97' > "$sandbox/original-bin"
printf '%s\n' '[Unit]' 'Description=Remote Pi user service' '# original unit' > "$sandbox/original-unit"
chmod +x "$sandbox/bin/systemctl" "$sandbox/bin/go" "$sandbox/original-bin"
cp -p "$sandbox/original-bin" "$bin"
cp "$sandbox/original-unit" "$unit"
run_install() {
    : > "$sandbox/commands"
    state=$state PATH=$sandbox/bin ./install.sh > "$sandbox/output" 2>&1
}
fail() {
    printf '%s: %s\n' "$state" "$1" >&2
    cat "$sandbox/commands" "$sandbox/output" >&2
    exit 1
}
for state in query-error safe-error active activating unknown masked malformed; do
    if run_install; then fail 'installer accepted unsafe state'; fi
    cmp -s "$sandbox/original-bin" "$bin" && cmp -s "$sandbox/original-unit" "$unit" ||
        fail 'original binary or unit changed'
    [ "$(cat "$sandbox/commands")" = "systemctl $query" ] || fail 'expected only the state query'
    [ "$state" != active ] || grep -Fq 'Remote Pi is active' "$sandbox/output" || fail 'missing active refusal'
done
for state in loaded loaded-reverse not-found; do
    if [ "$state" = not-found ]; then rm "$bin" "$unit"; fi
    run_install || fail 'installer refused inactive state'
    cmp -s "$sandbox/commands" - <<EOF || fail 'unexpected install commands or order'
systemctl $query
go build -trimpath -o $bin ./cmd/remote-pi
systemctl --user daemon-reload
systemctl --user enable --now remote-pi.service
EOF
    cmp -s "$sandbox/candidate" "$bin" || fail 'candidate binary not installed'
    grep -q '^ExecStart=%h/.local/bin/remote-pi serve --phone auto$' "$unit"
done
grep -Fq '{"src":["*"],"dst":["*"],"ip":["tcp:8443"]}' "$sandbox/output"
grep -Fq 'https://login.tailscale.com/admin/acls' "$sandbox/output"
grep -q 'Warning: Remote Pi is installed' "$sandbox/output"
for cmd in pair list revoke; do
    if PATH=$sandbox/bin "$HOME/.local/bin/remote-pi" "$cmd" 2> "$sandbox/error"; then exit 1; fi
    grep -q 'Tailscale is not installed' "$sandbox/error"
done
