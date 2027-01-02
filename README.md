<img src="assets/icon.svg" width="64" height="64" alt="">

# Parallel Worlds 0.1.25

A Fabric client mod for Minecraft Java Edition 26.4.1. Play in separate saves and exchange live positions over a direct TCP connection. Use `/pw players` to see where your friends are.

## Target toolchain

- Minecraft Java Edition: 26.4.1
- Fabric Loader: 0.20.1
- Fabric API: 0.170.1+26.4.1
- Fabric Loom: 1.20.2
- Java: 25
- Gradle: 9.9 or newer

Minecraft 26.x is unobfuscated; this project uses Mojang's shipped names and does not apply a mappings dependency. See the [Fabric development page](https://fabricmc.net/develop/) for current recommended versions.

## Build

Run `gradle clean build` from this folder with Java 25 and Gradle 9.9 or newer. The build compiles the mod and runs the loopback TCP smoke test. To run just that test, use `gradle sessionSmokeTest`.

## Install on Windows

1. Use the [Fabric Installer](https://fabricmc.net/use/installer/) to create a client profile for Minecraft **26.4.1** and Fabric Loader **0.20.1**.
2. In the Minecraft Launcher, open the Fabric profile's game directory. The default is `%APPDATA%\.minecraft`. Create a `mods` folder in that directory if needed.
3. Copy `build/libs/parallel-worlds-0.1.25.jar` and [Fabric API 0.170.1+26.4.1](https://modrinth.com/mod/fabric-api/version/0.170.1%2B26.4.1) into `mods`. Remove any older Parallel Worlds JAR from that folder.
4. Start the Fabric profile. On each computer, open a separate single-player world with the same seed and world-generation settings if you want matching terrain.

## Connect two players

Both players must use the same Parallel Worlds build, Minecraft version, Fabric Loader, and Fabric API version for this prototype.

### Host

1. Start Minecraft and enter your own single-player world.
2. Run `/pw host` (or `/pw host 25576`).
3. The mod prints one or more local IPv4 invite codes, each in `HOST:PORT/TOKEN` format.
4. Open chat and click the invite for the address your friend can reach to copy it. If you are both on Tailscale, choose the host’s Tailscale IPv4 address. Send the copied code privately.

### Join

1. Start Minecraft and enter your own separate single-player world.
2. Run `/pw join HOST:PORT/TOKEN` using the invite code from the host.
3. Use `/pw status` to check the connection.
4. Run `/pw players` on both computers. Move one player and run it again on the other computer to verify that the coordinates update.
5. Run `/pw leave` on the guest. Confirm the host no longer lists the guest in `/pw players`.

Position snapshots are sent up to 20 times per second. The game blends between those updates as it draws each frame. A skinned avatar and colored name show each friend’s live position within 128 blocks in the same dimension.

### See block edits

Install 0.1.25 on both computers to use the updated block sync. Look at the same coordinates within 64 blocks in the same dimension.
A tinted cube marks a friend’s block that differs from yours. A crossed outline marks a
block your friend removed that still exists in your world. If your friend builds in an
empty spot and then clears it again, the overlay goes away. TNT damage is included.
Your own terrain and collision stay the same.

The mod sends actual block changes during the session. A different seed only changes
which received edits look different in your world. During big bursts, changes are sent in
batches paced behind live movement, and repeated edits at the same spot are combined. If a backlog exceeds its limit,
older unsent changes may be skipped while newer ones catch up. Chat reports skipped updates
in yellow. Use `/pw status` to see the outgoing skipped-update count.

The mod records up to 8,192 changed positions per world, even in single-player before hosting. Changes recorded with 0.1.21 carry over when you reopen the world. Builds and missing blocks from before installing this version still need a separate terrain comparison.

Saved edits load in groups of chunks, starting near the player sharing them. The overlay briefly groups incoming saved edits before showing them. New edits go ahead of queued history and keep their latest state. Large histories still fill in over several seconds.

### See mobs and dropped items

Friends share up to 48 nearby entities, including mobs, dropped items, and vehicles. Supported vanilla entities use models and textures from your resource pack. Other entities can appear as outlines.
You see them within 64 blocks in the same dimension. The markers disappear
when an entity disappears or its updates stop. They have no collision or AI in your save. Moving entities update on Minecraft ticks and blend between positions as the game draws each frame.

### Check whether your worlds line up

On joining, Parallel Worlds checks your seed, generation options, dimension generators,
loaded world-generation data, and non-client mod list. If a check differs or is unavailable,
chat shows seed differences in red, generation differences in orange, and mod-list
differences or unavailable checks in yellow. Run `/pw world` to see the same result again.

Warnings don’t block the session or change either save. A match covers the settings
checked at connection time. Existing terrain can still differ if it was generated earlier
or changed by a mod whose settings don’t appear in Minecraft’s world-generation data.

### Customize player overlays

Run `/pw host` or join a session, then hold **Tab** to see Minecraft’s built-in player
list and keep looking around. While holding Tab, **right-click once** to show the system cursor.
Move it with the mouse, then left-click the color swatch or one of the visibility controls in a friend’s row. **Mobs** controls creatures. **Entities** controls other objects, including dropped items and vehicles. **Blocks** and **Player** keep their original roles.
The **Style** button (≡ in narrow rows) cycles between translucent fill, outlines, and solid blocks for that friend. Solid mode shows the block textures from your resource pack without a colored overlay and leaves out crossed markers for missing blocks. The **Player** button shows or hides the friend’s avatar and name. Minecraft account skins load when available, with a default skin as fallback.

The color swatch opens a palette of matching swatches. Release Tab to close
the list and return to camera control. If you remapped Minecraft’s player-list key, hold
that key instead.

The bars show each friend’s measured round-trip time to the Parallel Worlds host. A row has no bars until a measurement arrives.

The roster works without scoreboard commands, and the mod assigns no scores. If you
already have a world scoreboard in the list slot, Minecraft can still show those scores.
Clear a previous display slot with `/scoreboard objectives setdisplay list` if desired.

### Join a session late

A 0.1.8 host shares recent block changes from the active session when you join. This includes
blocks placed by friends who are still connected. The host keeps up to 8,192 changed positions,
and drops a friend’s overlays when they disconnect. Their local journal can resend retained edits when they reconnect.

## Connecting over the internet

This milestone uses direct TCP. It does not include a rendezvous service, NAT traversal, or relay server.

- Same home network: use the host's private/LAN address printed by `/pw host`.
- Different networks: the host must forward the selected **TCP** port (default `25576`) from their router to the computer running Minecraft, and allow Java/Minecraft through the computer firewall. The joining player uses the host's public IP address in the invite code.
- Some ISPs use carrier-grade NAT or block inbound connections. Direct hosting may not work in that case; a hosted relay or VPN-style overlay network would be a later milestone.

## Commands

- `/pw host [port]` — host a direct TCP session (default port 25576).
- `/pw join HOST:PORT/TOKEN` — connect to a host.
- `/pw status` — show local session status and the number of remote players with a position.
- `/pw players` — list remote players and their last received coordinates.
- `/pw leave` — close the session.

## Prototype limits and security

- The host can accept up to 32 remote players in this prototype. This is a safety cap, not a tested performance claim.
- The connection uses a random 128-bit invite token, but the TCP traffic is **not encrypted**. Treat this as a private development test only; do not publish invite codes or use it for sensitive data on untrusted networks. TLS, stronger identity verification, rate limiting, and a relay service are future hardening work.
- The invite token authenticates access to the prototype session; it is not a substitute for secure transport.
- No remote packets are applied to local world blocks, entities, chunks, or save files. Positions, entities and block edits are used for visual overlays.
- `/pw players` lists coordinates, including players outside marker range.
- Remote snapshot data is held in memory for this milestone; persistent remote-world caches are not implemented yet.

## Changes in 0.1.20

- Added per-friend Mobs and Entities visibility controls in Tab.
- Added tick-based movement updates and smoothing for entities, plus tick-based display of block changes.

## Changes in 0.1.19

- Added live mob, item, and other entity outlines.
- Added yellow skipped-block chat notices for senders and affected viewers.

## Changes in 0.1.18

- Color-coded world compatibility warnings.
- Batched block updates and separated the block backlog from connection controls.

## Changes in 0.1.17

- Added world compatibility warnings and the `/pw world` command. Both players need this version.

## Changes in 0.1.16

- Added raised faces for Blocks and Player and square color swatches for the color button and palette.

## Changes in 0.1.15

- Restored the system cursor and blocked held-Tab repeats from switching the menu to keyboard mode.

## Changes in 0.1.14

- The Tab list draws its own pointer. Opening the controls keeps the system cursor hidden.

## Changes in 0.1.13

- Holding Tab keeps the camera active. Right-click while holding Tab to use the row controls.

## Changes in 0.1.12

- Tab no longer cycles through overlay controls. The controls sit in the native player rows.
- Native connection bars reflect measured latency to the host.

## Changes in 0.1.11

- Automatically enables the built-in player list for a Parallel Worlds session.
- Color and visibility controls are available while holding Tab.

## Changes in 0.1.10

- Show connected friends in Minecraft’s built-in Tab list, including its scoreboard list objective.

## Changes in 0.1.9

- Restored the Tab roster with a compact hold-to-show layout. Shift+Tab opens overlay settings.
- Restored normal Minecraft scoreboard commands.

## Changes in 0.1.8

- Moved player colors and visibility controls to clickable chat under `/scoreboard`.
- A new guest receives existing block changes from the active session.

## Changes in 0.1.7

- Moved the Tab panel up and added a pop-out color palette.
- Added separate controls for each friend’s block overlays and player marker.

## Changes in 0.1.6

- Compare current blocks and show TNT damage. Temporary blocks clear when removed.
- Added a Tab player list and saved color choices. Both players need this version.

## Changes in 0.1.5

- Added live placement and break overlays for nearby blocks.
- Smoothed remote player markers between position updates.
- Both players need this update to connect.

## Changes in 0.1.4

- Added colored in-world player markers and names.

## Changes in 0.1.3

- Click an invite printed by `/pw host` to copy the full code.

## Changes in 0.1.2

- Pinned Fabric Loom to 1.20.2 and updated the client code for Minecraft 26.4.1.
- Fixed parsing of full `HOST:PORT/TOKEN` invites.
- Moved socket writes off the Minecraft thread and ordered host updates so each client receives the welcome before snapshots.
- Isolated pending joins and snapshot storage by session, so disconnects from old sessions cannot alter the current one.
- Added the loopback TCP smoke test to the Gradle build.

## Still to come

- Per-player marker visibility and customization.
- Relay fallback and easier invitation discovery.
- Encryption and hardened identity/authentication.
- Compare existing terrain to show builds and holes from before the block journal was installed.
- Shared chunk-generation history persistence and version migration.
- Per-player resource-pack view modes and settings UI.

## Non-negotiable data-isolation rule

Remote data is display/cache data only. It must never be applied to the local world, and no remote packet handler may call local block mutation, entity spawn, chunk mutation, or local save APIs. Each player's own Minecraft save remains authoritative for that player's world.
