> **Historical record.** This is the original handoff, dated December 30, 2026, copied verbatim.
> Its statements about project status, version pins and unverified code are out of date.
> For current facts see [status.md](status.md) and [development.md](development.md).
> The design decisions and engineering rules in it still apply unless a later doc says otherwise.

---

# Parallel Worlds
## Project Development Handoff

**Project:** Parallel Worlds  
**Target platform:** Minecraft Java Edition  
**Mod loader:** Fabric  
**Project status:** Early prototype / development scaffold  
**Last updated:** December 30, 2026

---

## 1. Project Overview

Parallel Worlds is a Minecraft Java Edition mod designed to let multiple players explore and build in their own independent worlds while seeing each other's worlds as visual overlays.

Every player has their own world, generated using the same seed and ideally identical world-generation settings. Players can see the locations, structures, and activity of other players without those players' changes ever modifying their own world.

The goal is to create the feeling of sharing one world while actually maintaining separate, independently saved worlds.

**Core principle: Every player's local world remains their own. Remote players' data must never modify another player's actual Minecraft world or save.**

## 2. Core Features and Agreed Design Decisions

### A. Independent worlds

- Each player has an independent Minecraft world and local save.
- Players use the same seed.
- Players' local worlds remain authoritative for their own gameplay.
- Remote world information is displayed separately and must not be applied to the local world.
- Players can continue playing their own worlds independently.

### B. Visual world overlays

Remote players' worlds should appear as overlays on top of the viewer's own world.

The selected visual style is:

- Each player has a unique, customizable color.
- Remote blocks have colored outlines.
- Remote blocks also have translucent colored fills.
- Fill opacity is adjustable.
- Outline brightness or opacity is adjustable.
- Players can independently enable or disable fills and outlines.
- Players can hide individual players' overlays.
- Player names can optionally be displayed.

Each player's overlay should be visually distinguishable from the others.

**Overlay display modes:**

1. Transparent — colored outlines and translucent fills.
2. Solid — a solid representation of the remote world.
3. Hidden — no representation of that player's world.

### C. Real-time synchronization

The mod should transmit and display remote-world activity.

Priority order:

1. Player positions and movement.
2. Block placement and destruction.
3. Entity positions and movement.
4. Mobs, dropped items, and other relevant entities.
5. Chunk-generation history and other lower-priority metadata.

Remote information should update in real time where practical.

The mod does not need to simulate remote worlds. It only needs to display their information.

For example, remote overlays should not require:

- Remote physics.
- Remote collision.
- Remote mob AI.
- Remote world ticking.
- Remote gameplay simulation.

The preferred approach is to transmit game data and render it locally, rather than stream video of another player's screen.

### D. World-generation synchronization

The following settings were agreed upon. All should be ON by default.

**1. Identical world generation**

Coordinate world-generation settings so players generate matching terrain.

This needs to account for:
- Minecraft version.
- World-generation settings.
- Mods that affect world generation.
- Custom dimensions and biome generation where practical.

**2. Force same Minecraft version**

When enabled, all players must use the same Minecraft version to connect.

When disabled, different versions may be permitted, provided compatibility can be handled safely.

**3. Synchronized chunk history**

This feature has a specific purpose.

It should record:
- Which chunks have already been generated or updated.
- Which player generated or updated them.
- Which Minecraft version generated them.
- Relevant generation metadata.

It should NOT require chunks to actually load on other players' computers.

Example:

A player generates a chunk in Minecraft 26.4.1. Later, another player updates their game to 27.0.0.

The chunk history should indicate that the chunk was already generated under the older version. It should not simply be regenerated as a new-version chunk and produce incompatible terrain.

**Important technical consideration:** A history registry by itself cannot preserve old terrain. Actual chunk data must remain available locally or be represented separately if the mod needs to preserve the original terrain across version changes. This must be designed without violating independent-save isolation.

**4. Shared resource packs**

The original idea of sharing resource packs automatically in overlay mode was revised.

Normal overlay mode:
- Remote overlays use the viewer's own resource pack.

Alternative mode: Friend's World View:
- The viewer can switch to a friend's full world.
- The friend's world is shown as a solid, spectator-like view.
- The friend's resource pack is used for that view.
- The viewer's own world is no longer shown while in this mode.
- The viewer cannot interact with or modify the friend's world.

This may be a later milestone rather than an initial implementation requirement.

---

## 3. Networking Architecture

A traditional shared Minecraft server is not the intended architecture.

The preferred long-term design is a hybrid networking model:

- Direct peer-to-peer connections when possible.
- Relay-server fallback when direct connections are unavailable.
- No shared Minecraft world server.
- Each player's local world remains independent.

For the initial prototype, a simple direct TCP connection is acceptable.

The first prototype should establish:
- Hosting.
- Joining.
- Player identification.
- Connection status.
- Basic player-position synchronization.
- Disconnect handling.

A later implementation can introduce more advanced networking, authentication, encryption, relaying, and scalability.

### Data isolation requirements

This is one of the most important technical requirements.

Remote data must be kept in separate client-side storage.

Remote packet handlers must never:
- Change local blocks.
- Spawn remote entities into the local world.
- Modify local chunk data.
- Trigger local world mutations.
- Write remote information into the local world save.

Remote information should be stored in dedicated data structures and used exclusively by the rendering system, except for explicitly isolated spectator-view functionality.

---

## 4. Development Environment

The user is working on:

- Windows 10.
- Minecraft Java Edition.
- Fabric mod loader.
- Java 25.
- Gradle 9.9.

The user has confirmed that both Java 25 and Gradle 9.9 work from Command Prompt.

The current build command is:

```cmd
gradle build
```

Run this from the root project directory, where `build.gradle` is located.

The expected output JAR directory is:

```text
build\libs\
```

A successful build should report:

```text
BUILD SUCCESSFUL
```

The user has not yet confirmed that the project successfully compiles.

---

## 5. Existing Source Code and Project Status

An earlier assistant claimed to have created a source archive named:

`parallel-worlds-0.1.0-source.zip`

The claimed source structure was:

```text
parallel-worlds/
├── settings.gradle
├── build.gradle
├── gradle.properties
├── README.md
├── LICENSE
└── src/
    ├── main/
    │   ├── resources/
    │   │   └── fabric.mod.json
    │   └── java/
    │       └── com/
    │           └── parallelworlds/
    │               ├── ParallelWorlds.java
    │               ├── network/
    │               │   ├── Protocol.java
    │               │   ├── RemotePlayerSnapshot.java
    │               │   └── PacketCodec.java
    │               ├── overlay/
    │               │   └── OverlayStyle.java
    │               └── world/
    │                   ├── ChunkHistoryEntry.java
    │                   └── RemoteWorldStore.java
    └── client/
        └── java/
            └── com/
                └── parallelworlds/
                    └── client/
                        └── ParallelWorldsClient.java
```

The original source was described as a foundation scaffold, not a complete playable mod.

### Important uncertainty about version 0.1.1

A previous assistant subsequently claimed to have created a version 0.1.1 source archive with TCP hosting and joining functionality.

However, the archive's actual creation and contents were never verified. Do not assume that version 0.1.1 exists or that its claimed networking implementation is present.

The user should provide the actual source folder or ZIP to the next developer.

### Build configuration needs verification

The original project reportedly used these version pins:

```properties
minecraft_version=26.4.1
loader_version=0.20.1
loom_version=1.20-SNAPSHOT
fabric_api_version=0.170.1+26.4.1
```

These values have not been independently verified.

The next developer should inspect the actual project files and confirm:
- Minecraft version availability.
- Fabric Loader compatibility.
- Fabric API compatibility.
- Fabric Loom compatibility.
- Gradle compatibility.
- Java compatibility.
- Correct client and main source-set configuration.

Do not assume the original configuration is correct just because Java and Gradle work.

---

## 6. Recommended Immediate Development Tasks

The next developer should proceed in this order.

### Milestone 1 — Establish a working build

1. Inspect the actual source files.
2. Verify Gradle and Fabric configuration.
3. Correct invalid or incompatible dependencies.
4. Run `gradle build`.
5. Fix all compilation errors.
6. Produce a working mod JAR.
7. Install the JAR in a Minecraft Fabric instance.
8. Confirm the mod loads without crashing.

Do not start adding complicated features before the project builds reliably.

### Milestone 2 — Basic multiplayer connection

Implement a working direct TCP prototype.

Required functionality:
- Host a session.
- Join a session using an address and port.
- Generate or use a session token.
- Identify connected players.
- Send player positions.
- Receive and display remote player positions.
- Handle disconnects and connection failures.

The earlier proposed commands were:

```text
/pw host
/pw join HOST:PORT/TOKEN
/pw status
/pw players
/pw leave
```

These are proposed commands, not verified existing functionality.

The earlier prototype plan used TCP port `25576`.

### Milestone 3 — Remote player visualization

- Display remote player positions in the local world.
- Assign unique colors to players.
- Update positions in real time.
- Add player names.
- Add per-player visibility controls.

### Milestone 4 — Block synchronization and overlays

- Transmit block placement and destruction events.
- Store remote block information separately.
- Render colored outlines.
- Render translucent fills.
- Add opacity and visibility settings.
- Ensure remote blocks never affect the local world.

### Milestone 5 — Chunk and entity information

- Synchronize chunk-generation history.
- Track generating player and Minecraft version.
- Synchronize relevant entities.
- Optimize network traffic and rendering performance.

### Milestone 6 — Advanced viewing and compatibility

- Implement Friend's World View.
- Add resource-pack handling.
- Add version compatibility checks.
- Implement robust world-generation synchronization.
- Consider relay-server networking.

---

## 7. Important Engineering Rules

The following requirements should be treated as non-negotiable.

1. **Never modify another player's local world.**
2. **Never save remote block data into the viewer's actual world.**
3. Keep remote-world storage separate from Minecraft's normal chunk storage.
4. Render remote data without simulating an entire second world.
5. Prioritize performance and avoid unnecessary network traffic.
6. Keep networking separate from rendering and world-generation logic.
7. Use a versioned network protocol so future updates can maintain compatibility.
8. Handle disconnects and incomplete data safely.
9. Do not claim a feature works until it has actually been implemented and tested.
10. Keep the mod compatible with the supported Minecraft and Fabric versions.

---

## 8. What the User Wants From the Next Developer

The user wants actual working software, not just architecture discussions or example code.

They have a friend available to help test multiplayer functionality.

The preferred development approach is:
- Build the project incrementally.
- Provide complete source code.
- Produce installable JAR files.
- Give clear Windows installation and testing instructions.
- Explain technical problems in straightforward language.
- Avoid claiming that something has been tested when it has not.

The user is willing to work through setup and testing steps.

---

## 9. First Instructions for the Next Agent

Start by asking the user to provide the actual Parallel Worlds source ZIP or project folder if it is not already available.

Then:

1. Inspect every project configuration file.
2. Determine the actual current implementation.
3. Identify whether the project is version 0.1.0 or something newer.
4. Run a clean build using Java 25 and Gradle 9.9.
5. Report the exact build result.
6. Fix the build before adding features.
7. Once it builds, proceed with the first functional networking milestone.

**Do not recreate the project from scratch without first inspecting the existing source.**

The long-term goal is a complete, reliable Minecraft mod that lets friends inhabit independent versions of the same world and see each other's activity through real-time visual overlays.
