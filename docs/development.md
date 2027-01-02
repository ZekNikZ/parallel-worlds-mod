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

For live block verification, place and break a dirt block while both clients are connected. Check the tinted cube, crossed outline, and independent collision on the viewing client. The loopback smoke test checks ordered block updates from guests and host.

For 0.1.6, verify placing then breaking dirt in an empty cell clears the overlay, then break a matching terrain block with TNT. Verify Tab opens the player list and changing a color updates both overlay types.

For 0.1.8, place blocks as both host and guest while the session is running, then join with a third client. Confirm existing overlays appear and further changes still arrive. Run `/scoreboard` and check the clickable controls, then verify `/scoreboard objectives list` still reaches Minecraft when commands are allowed.

For 0.1.9, hold and release Tab to verify the roster appears and disappears. Open the settings with Shift+Tab, check the palette and visibility controls, and verify that late-join overlays still arrive.

For 0.1.10, set a dummy objective in Minecraft’s list display slot and give a connected friend a score. Hold Tab and verify their row shows that score, then check Shift+Tab settings.

For 0.1.11, with no world list objective set, start a host and hold Tab before anyone joins. Confirm the native list appears without scores. Once a friend connects, check the color and both visibility controls without releasing Tab.

For 0.1.12, hold Tab for several seconds to check focus stays still, then click all three row controls. The loopback smoke test checks that the host and guests receive measured latency.

For 0.1.13, move the camera while holding Tab, then right-click and wait through several seconds of key repeat. Check that the cursor stays available and the controls respond until Tab is released.

For 0.1.14, confirm right-click draws a HUD pointer while Tab is held, mouse movement moves only the pointer in that mode, and releasing Tab restores camera movement. On Windows, hold Tab beyond the keyboard repeat delay and check for flicker.

For 0.1.15, unlock the system cursor and keep Tab held while repeatedly moving the mouse. Check that the cursor stays visible beyond the keyboard repeat delay and is captured again on release.

For 0.1.17, use separate worlds with matching generation settings and check `/pw world`. Repeat with a different seed or generation option and check for the appropriate chat warnings.

For 0.1.18, connect from mismatching worlds and verify the chat colors. Place several thousand blocks in a temporary world and check that the clients remain connected. The loopback smoke test sends 6,500 distinct block edits through a guest, host, and observer.

For 0.1.19, summon a mob and drop an item near one client and verify both outlines and labels from another. Remove them and verify the markers clear. Overload a temporary world’s block queue to check yellow notices on both clients without disconnecting.

For 0.1.20, toggle Mobs and Entities independently from Tab while viewing a cow and a dropped item. Watch an entity move and verify block placement and removal still appear.

For 0.1.21, place a block and break an existing block before hosting. Save and reopen the world, then host and check both overlays from a second client. Cycle the Style control in Tab and verify both account skins with signed-in players.

For 0.1.22, use two updated clients. Join with a populated block journal while the other player moves. Check avatar movement and textured mobs and items during replay, then cycle Style and check an untinted solid block.

The 0.1.23 loopback test checks live positions in both directions during a 6,500-block burst.

For 0.1.24, join over Tailscale with many saved edits spread across chunks. Observe nearby chunks loading together, edit while replay is still active, then check the delay on isolated placements after replay.
