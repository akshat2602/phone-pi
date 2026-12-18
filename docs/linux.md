# Linux test guide

For normal use, [install the user service](installation.md) and run `remote-pi` from your project.
The foreground commands below are only for local tests without systemd. Do not start two services.

## Start a managed session

Use Linux with a private `XDG_RUNTIME_DIR`, Go 1.26 or later, and `pi` on your path. We tested Pi 1.10.0.
Use a disposable project first. Pi runs with your Linux account permissions.

From the repository root, build the client and start the service in the foreground.

```sh
go build -o build/remote-pi ./cmd/remote-pi
./build/remote-pi serve
```

Keep this terminal open. Closing the service stops its Pi processes. Without `--phone`, `serve` opens only the local Unix socket.
The service uses its own environment for Pi. Configure providers and shell tools before you start it.

In another terminal, run the binary from the project directory. Replace the example path with your build path.

```sh
rp=/absolute/path/to/build/remote-pi
"$rp" new
```

Pi can ask you to trust the project. Check the project before you decide.
Use `/remote-child <task>` to start a separate managed session. Pi can also use the `start_pi_session` tool on request.

## Switch clients

- Press **Ctrl+]** then **d** to detach without stopping Pi.
- With Tailscale online, use `"$rp" list` to see live and saved sessions.
- Use `"$rp" attach ID` to watch a live session. Press **Ctrl+]** then **t** to take control.
- Use `"$rp" resume ID` to open saved history in its original project. Do not open the same file in unmanaged Pi.
- Use `/quit` in Pi to close the current process.

The default inventory uses the Pi agent directory. Pass extra session directories as arguments to `serve` for custom locations.
This does not change where Pi saves new work. Only the managed launcher can enforce one controller.

## Check the build

```sh
go vet -tags integration ./cmd/... ./internal/...
go test -race -tags integration ./cmd/... ./internal/...
```

The integration tests start Pi with temporary project data. They use a mock provider for prompts.
No real phone, credentials, or external model service takes part in these tests.
