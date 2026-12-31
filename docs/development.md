# Development

## Toolchain

Pins live in `gradle.properties`.

| Component | Version |
| --- | --- |
| Minecraft Java Edition | 26.4.1 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.170.1+26.4.1 |
| Fabric Loom | 1.20.2 |
| Java | 25 |
| Gradle | wrapper pinned to 9.9.4 |

- Minecraft 26.x is unobfuscated: the code uses Mojang's names and has no mappings dependency.
- The Fabric Maven repository is declared in `settings.gradle` under `pluginManagement`.
- `gradle.properties` gives Gradle 3 GB of heap.
- The project owner plays on Windows 10. Development so far has been on Linux.

## Build and test

```bash
./gradlew build            # compile, jars, smoke test (gradlew.bat on Windows)
./gradlew clean build
./gradlew sessionSmokeTest # smoke test only
```

Output is in `build/libs/`: `parallel-worlds-<version>.jar` (install this) and
`-sources.jar`.

`dev-tests/SessionSmokeTest.java` runs a real host and two guests over loopback. It covers a
wrong token, a duplicate identity, initial and live positions, relaying between guests,
departures and host shutdown. It runs as part of `check`. It does not exercise commands, chat
or anything inside Minecraft, so those need a manual test.

## CI

`.github/workflows/build.yml` runs `./gradlew build` with Temurin 25 on pushes and pull requests
to `main`, and on manual dispatch. It uploads the mod jar and sources jar as two unzipped
artifacts (`upload-artifact@v7` with `archive: false`). Artifacts expire (90 days by default)
and require a GitHub sign-in to download; no GitHub Releases are published.

Repository: <https://github.com/ZekNikZ/parallel-worlds-mod> (public).

## Releasing a version

1. Bump `mod_version` in `gradle.properties` (`fabric.mod.json` is filled in from it).
2. Update the root README (title, jar name, "Changes in" section).
3. Update [status.md](status.md).
4. Run a clean build.

Earlier versions also came with a source ZIP in `build/distributions/`. No Gradle task creates
it; it was packaged by hand.

## Manual two-player test

Install steps are in the root [README](../README.md#install-on-windows).

1. Both players launch Fabric and open their own single-player worlds.
2. Host runs `/pw host`, reopens chat and clicks the invite for an address the friend can reach.
3. Friend runs `/pw join <invite>`.
4. Both run `/pw players`, move, and run it again to see coordinates change.
5. Guest runs `/pw leave`; the host should no longer list them.

Across different networks, either use a VPN-style network such as Tailscale (this has worked;
use the host's Tailscale address) or forward the TCP port and use the host's public IP.
Never commit real invite codes or personal IP addresses; the repository is public.
