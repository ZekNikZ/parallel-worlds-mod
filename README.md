<img src="assets/icon.svg" width="64" height="64" alt="">

# Parallel Worlds 0.1.3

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
3. Copy `build/libs/parallel-worlds-0.1.3.jar` and [Fabric API 0.170.1+26.4.1](https://modrinth.com/mod/fabric-api/version/0.170.1%2B26.4.1) into `mods`. Remove any older Parallel Worlds JAR from that folder.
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

Position snapshots are sent at approximately 10 updates per second. This milestone receives and stores remote positions; it does not yet render remote player models in the 3D world.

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
- No remote packets are applied to local world blocks, entities, chunks, or save files. Only display-only player position snapshots are exchanged in this milestone.
- `/pw players` is the current way to verify position synchronization. In-world remote player rendering comes next.
- Remote snapshot data is held in memory for this milestone; persistent remote-world caches are not implemented yet.

## Changes in 0.1.3

- Click an invite printed by `/pw host` to copy the full code.

## Changes in 0.1.2

- Pinned Fabric Loom to 1.20.2 and updated the client code for Minecraft 26.4.1.
- Fixed parsing of full `HOST:PORT/TOKEN` invites.
- Moved socket writes off the Minecraft thread and ordered host updates so each client receives the welcome before snapshots.
- Isolated pending joins and snapshot storage by session, so disconnects from old sessions cannot alter the current one.
- Added the loopback TCP smoke test to the Gradle build.

## Still to come

- In-world remote player rendering.
- Relay fallback and easier invitation discovery.
- Encryption and hardened identity/authentication.
- Remote block/entity updates and colored overlay rendering.
- Shared chunk-generation history persistence and version migration.
- Per-player resource-pack view modes and settings UI.

## Non-negotiable data-isolation rule

Remote data is display/cache data only. It must never be applied to the local world, and no remote packet handler may call local block mutation, entity spawn, chunk mutation, or local save APIs. Each player's own Minecraft save remains authoritative for that player's world.
