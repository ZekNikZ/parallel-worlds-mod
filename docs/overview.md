# Overview and design decisions

Parallel Worlds is a Fabric mod for Minecraft Java Edition. Each player plays in their own
independent, separately saved world, generated from the same seed, and sees the other players'
locations, structures and activity as visual overlays. It should feel like one shared world
without being one.

**Core principle: every player's local world remains their own. Remote data must never modify
another player's Minecraft world or save.**

This page describes the intended design. [status.md](status.md) says how much of it exists.

## Independent worlds

- Each player has their own world and local save, using the same seed.
- The local world is authoritative for that player's gameplay.
- Remote information is displayed separately and never applied to the local world.

## Visual overlays

- Each player has a unique, customizable color.
- Remote blocks have colored outlines and translucent colored fills.
- Fill opacity and outline brightness/opacity are adjustable.
- Fills and outlines can be toggled independently.
- Individual players' overlays can be hidden. Names can optionally be shown.

Display modes, per player: **Transparent** (outlines and translucent fills), **Solid** (solid
representation of the remote world) and **Hidden**.

## Synchronization

Priority order:

1. Player positions and movement
2. Block placement and destruction
3. Entity positions and movement
4. Mobs, dropped items and other relevant entities
5. Chunk-generation history and other metadata

Remote worlds are only displayed, never simulated: no remote physics, collision, mob AI or
ticking. Send game data and render it locally; do not stream video.

## World-generation settings

All on by default.

1. **Identical world generation.** Coordinate settings so terrain matches, accounting for
   Minecraft version, generation settings, world-gen mods and, where practical, custom
   dimensions and biomes.
2. **Force same Minecraft version.** When on, everyone must run the same version to connect.
   When off, different versions are allowed only if compatibility can be handled safely.
3. **Synchronized chunk history.** Record which chunks have been generated or updated, by whom,
   under which Minecraft version, plus generation metadata. It must not require chunks to load
   on other computers. The goal is that a chunk generated under an older version is not treated
   as new after an upgrade. History alone cannot preserve terrain: the chunk data must stay
   available locally or be represented separately, without breaking save isolation.

## Resource packs and Friend's World View

- Normal overlay mode uses the **viewer's** resource pack.
- **Friend's World View** (possibly a later milestone) shows a friend's full world as a solid,
  spectator-like view using the **friend's** resource pack. The viewer's own world is not shown,
  and the viewer cannot interact with or modify the friend's world.

## Networking direction

No shared Minecraft server. The long-term design is hybrid: direct peer-to-peer connections
when possible, with a relay server as fallback. Direct TCP is acceptable for the prototype.
Authentication, encryption, relaying and scalability come later.

## Engineering rules

1. Never modify another player's local world.
2. Never save remote block data into the viewer's world.
3. Keep remote-world storage separate from Minecraft's chunk storage.
4. Render remote data without simulating a second world.
5. Prioritize performance and avoid unnecessary network traffic.
6. Keep networking separate from rendering and world-generation logic.
7. Use a versioned network protocol.
8. Handle disconnects and incomplete data safely.
9. Do not claim a feature works until it is implemented and tested.
10. Stay compatible with the supported Minecraft and Fabric versions.

Remote packet handlers must never change local blocks, spawn remote entities into the local
world, modify local chunk data, trigger world mutations or write remote information into the
save. The only exception is an explicitly isolated spectator view.

## How the project owner wants to work

- Working software over architecture discussion or example code.
- Incremental builds with complete source and installable JARs.
- Clear Windows installation and testing instructions, problems explained plainly.
- No claims that something was tested when it was not.
- A friend is available for two-player testing.

Friends can be shown as skinned avatars. Each friend’s blocks have an independent outline, translucent fill, or solid display mode. Local changes are recorded before and between sessions starting with 0.1.21.

Supported mobs and dropped items appear with textures from the viewer’s resource pack. Solid block style shows textured placements without friend-color tint.
