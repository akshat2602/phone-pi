# OpenCode Mobile native preview

This private, render-only Remote Pi design specimen (R1, R11) uses direct Kotlin slices from OpenCode Mobile Android `v0.9.11` (`4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e`) and synthetic Pi scenes. It has no provider, service, product integration, or screen approval. See the [chrome](src/chrome/origins.md), [composer](src/composer/origins.md), [panels](src/panels/origins.md), and [thread](src/thread/origins.md) source records and the verbatim [OpenCode MIT license](LICENSE.OpenCode).

From the repository root on Linux:

```sh
sh previews/oc-native/run.sh compile
sh previews/oc-native/run.sh render               # all scenes
sh previews/oc-native/run.sh render chat writing  # selected scenes
```

The runner uses the existing JDK 17, Gradle 8.11.1 dependency cache, and Android SDK 35 under `build/android-tools/`. It requires Bubblewrap, GNU coreutils, and `unzip`; rendering also requires `flock`, ImageMagick `identify`, `/dev/kvm`, and the cached Android 15 x86_64 emulator and `RemotePi35` AVD config. It does not install SDK packages or download dependencies. In the sandbox the host is read-only except `build/oc-native/`; temporary workspace, ADB, and emulator state are disposable, with loopback only. The app and test APKs are temporary. Logs and complete render sets stay under the run-specific `build/oc-native/` directory printed by the runner. `writing` is captured with the real emulator IME in both gesture themes and once with light three-button navigation. Do not commit the output.

The preview uses Remote Pi’s existing Adwaita Sans and the host’s **FiraCode Nerd Font 3.5.1 Regular and Bold**. The runner finds both faces with Fontconfig and checks their exact bytes (substitutes fail). Use `OC_FIRA_FONT` (Regular), `OC_FIRA_BOLD` (Bold), `OC_FIRA_LICENSE`, and `OC_NERD_LICENSE` to point to the same font and notice bytes on another host. Without notice overrides it looks for the license files from the `ttf-firacode-nerd` and `ttf-nerd-fonts-symbols-common` packages under `/usr/share/licenses/`. The build checks that both FiraCode faces and the OpenCode, Adwaita Sans, Fira Code, and Nerd Fonts notices were packaged unchanged. No separate upstream checkout is needed.
