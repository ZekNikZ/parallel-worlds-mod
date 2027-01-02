# Architecture

Parallel Worlds is currently a **client-only** mod (`"environment": "client"`, mod id
`parallelworlds`). One player's client hosts a TCP session inside the game process; others
connect to it. No dedicated server is involved and every player stays in their own
single-player world. The topology is a star: guests talk only to the host, which relays.

```
 Guest A ──┐
           ├── TCP ──> Host player's client (SessionHost)
 Guest B ──┘              relays snapshots and departures
```

## Source layout

Loom's split source sets are used. In the table, `main/` means `src/main/java/com/parallelworlds/` and `client/`
means `src/client/java/com/parallelworlds/client/`. `src/main` must not depend on client classes; the network
package also avoids Minecraft classes, which lets the smoke test run without the game.

| File | Role |
| --- | --- |
| `main/ParallelWorlds.java` | Common entrypoint; mod id and logger |
| `main/network/RemotePlayerSnapshot.java` | Validated, display-only record of a remote player |
| `main/network/session/InviteCode.java` | Invite token generation and parsing |
| `main/network/session/SessionWire.java` | Length-framed message encoding used by sessions |
| `main/network/session/SessionHost.java` | Accepts, authenticates and relays peers |
| `main/network/session/SessionClient.java` | Guest connection |
| `client/ConnectionManager.java` | Session state, remote snapshot map, position sampling |
| `client/RemoteBlockOverlays.java` | Bounded session cache for block edits |
| `client/RemotePlayerTrack.java` | Render-time interpolation between snapshots |
| `client/RemotePlayerRenderer.java` | Client-side gizmos for nearby players in the same dimension |
| `client/ParallelWorldsClient.java` | Client entrypoint, `/pw` commands, chat output |

Also: `dev-tests/SessionSmokeTest.java` (loopback test) and
`src/main/resources/fabric.mod.json`.

### Scaffolding that nothing uses yet

These came from the original scaffold. No running code references them; do not assume they are
wired in.

| Class | Intended purpose |
| --- | --- |
| `network/Protocol`, `network/PacketCodec` | An earlier codec (magic `PWLD`) with type ids reserved for heartbeat, chunk history, block and entity deltas. Sessions use `SessionWire` instead. |
| `overlay/OverlayStyle` | Per-viewer color, opacity, fill and outline settings |
| `world/ChunkHistoryEntry` | Chunk-generation metadata (never chunk data) |
| `world/RemoteWorldStore` | In-memory remote cache; later persisted under the mod's own data directory, never in a world save |

## Data flow

1. On every client tick, `ConnectionManager.tick` samples the local player each game tick (up to 20 Hz): UUID, name, dimension id, position, yaw, pitch, timestamp.
2. A host calls `SessionHost.publishLocalSnapshot`, which broadcasts it. A guest calls
   `SessionClient.sendSnapshot`.
3. The host checks that a guest's snapshot carries that guest's UUID, replaces the name with
   the one from the handshake, stores it as the latest, and relays it to the other guests.
4. Receivers put snapshots into `ConnectionManager`'s map keyed by player UUID.
5. `/pw players` reads that map. The Fabric render callback reads the same snapshots and submits display-only avatar render states and uses per-frame gizmos for names. Skins use Minecraft’s account-profile lookup with a default fallback. Avatars are never added to the level.

`worldId` is the dimension id (for example `minecraft:overworld`). It does not identify a save
or a seed.

The full chunk listener observes successful block-state changes on the local integrated server’s main
thread, including explosions. The receiver stores the first observed state and the newest state per
player, dimension and coordinate in a session cache of up to 8,192 entries. During frame extraction,
the renderer compares those states against the viewer’s loaded blocks and skips matching cells.
A return to air in a cell first seen as air clears the difference.
The renderer draws placements as filled cubes
and breaks as crossed outlines within 64 blocks in the same dimension. It interpolates player
markers from the currently displayed position toward each new sample over 100 ms, and snaps
on dimension changes or moves longer than eight blocks between updates.

Minecraft’s player-list renderer receives display-only entries for connected friends in an
integrated-server session. It reads the ordinary scoreboard list display slot, which the viewer
can set using the vanilla command. The mod does not add friends to the local connection’s player
collection or change the saved scoreboard. If the world has no list objective, a private client scoreboard supplies an empty one during the session. Holding the player-list key displays the native rows without opening a screen. A right-click while holding the key opens a transparent screen with the system cursor and consumes the click before gameplay. The keyboard hook consumes Tab events before Minecraft selects keyboard input mode, which normally hides the system cursor. The player-list key release closes the screen. The row controls and palette draw beveled click targets inside the native roster. Native bars use session round-trip measurements.

The host stores up to 8,192 current changes by player, dimension and position. It takes a
snapshot when admitting a peer. That peer’s writer sends welcome and initial positions first, then interleaves saved block edits with live player and entity traffic. Disconnect removes that player’s history.

The integrated server snapshots world compatibility once when hosting or joining. The mod
compares separate fingerprints for the seed, generation settings, and installed non-client
mods. The host relays and retains one profile per connected friend. The client prints warnings
and exposes the comparison with `/pw world`.

On each Minecraft client tick, the mod samples up to 48 loaded non-player entities within
64 blocks. It sends changed samples on ticks and refreshes unchanged samples twice per second.
The receiver keeps the latest dimension-scoped sample per player and expires it after two seconds.
Entity UUIDs let the client blend positions between samples with the same interpolation as player
markers. The roster’s Mobs toggle controls creatures and Entities controls the other objects.
The client publishes its latest received block state for display on ticks, in addition to draining
outgoing block edits on ticks.

## Data isolation

The boundary holds by construction: network code only produces `RemotePlayerSnapshot` values,
which are not Minecraft entities, and the consumers are chat output and the client renderer. Any new message type or
renderer must keep remote data out of level, entity, chunk and save APIs (see
[overview.md](overview.md#engineering-rules)).

## Threading

- **Minecraft client thread** owns `ConnectionManager` state (`state`, `host`, `client`,
  `sessionId`). Network threads hand results back with `minecraft.execute`.
- **Virtual threads** do all blocking socket work: host accept loop, one reader and one writer
  per peer, a guest's reader and writer, and the asynchronous join attempt.
- Snapshot callbacks run on network threads and write only to the `ConcurrentHashMap` captured
  for their own session.
- `SessionHost`'s monitor orders joins, snapshots and departures. Socket I/O happens outside
  it; `onSnapshot` and `onPeerLeft` callbacks run while it is held, so keep them short.

## Session lifecycle

- States: `DISCONNECTED`, `HOSTING`, `CONNECTING`, `CONNECTED`.
- `leave()` increments `sessionId`, closes sockets and replaces the snapshot map, so late
  callbacks from an old session or a superseded join cannot affect the current one.
- `host` and `join` call `leave()` first. A host attempt that then fails (for example, port in
  use) has already dropped the previous session. A malformed invite is rejected before that.
- The session also ends when the player or level becomes null, and when the client stops.

Local block capture coalesces by coordinate before the client drains up to 96 changes per
tick. Each writer separates control traffic, latest player positions, and up to 16,384
pending block coordinates. It prioritizes control and player frames, then alternates ready entity and block traffic. A block frame can contain 24 edits. The oldest pending coordinate
is evicted if a block buffer fills, and the owning client can see the count in `/pw status`.
The block buffer never closes the connection. Drop counts produce yellow chat notices on the sender and on affected viewers.

## Backpressure and limits

| Item | Value |
| --- | --- |
| Remote players per host | 32 (safety cap, untested) |
| Open sockets including pending handshakes | 48 |
| Guest outgoing queue | Separate controls, latest positions, and a bounded block backlog |
| Host per-peer outgoing queue | Separate controls, latest positions, and a bounded block backlog |
| Guest connect / handshake read timeout | 10 s / 10 s |
| Host handshake read timeout | 15 s |
| After handshake | Latency probes and TCP keepalive; no read timeout |

## Commands

| Command | Behavior |
| --- | --- |
| `/pw host [port]` | Host (default 25576, range 1024-65535). Prints one click-to-copy invite per non-loopback IPv4 address. |
| `/pw join HOST:PORT/TOKEN` | Connect to a host (greedy string argument, so punctuation survives) |
| `/pw status` | State, detail, peer count when hosting, known remote positions. When hosting it shows a `YOUR_IP:PORT/TOKEN` template. |
| `/pw players` | Remote players with dimension and coordinates |
| `/pw leave` | Close the session |

The integrated server records local block changes in a bounded per-world journal even when the client is disconnected. It writes the journal beside the world data on save and repopulates the existing outgoing queue when hosting or joining. The viewer compares those edits to loaded local cells. Per-friend display settings choose outline, translucent gizmo, or a block model from the viewer’s resources.

Textured entity overlays extract render states during Minecraft’s world extraction phase from detached client render inputs for supported vanilla types. They never join the local level’s entity list or tick. Unsupported models retain their outline fallback.

Session writers give positions priority and pace block batches to at most one every 20 ms. Both sides time out a connection after 20 seconds without incoming bytes. Detached entity models use private negative IDs so vanilla item and mob renderers can prepare textures without adding an entity to the world.

Saved edits are marked as replay and sorted by dimension and chunk distance from the publishing player. Host history for a late join is sorted around the host’s current location. Live edits drain ahead of replay and coalesce with any older edit to the same cell. Bulk queues retain the 20 ms pacing interval, while small live batches can use a 5 ms interval. The renderer reads the latest immutable block snapshot during frame extraction.

The receiver stages replay per owner, dimension and chunk for up to 500 ms, releasing after 120 ms of quiet. Live changes are visible immediately and retain their final state if replay arrives later. Local capture uses the journal’s original block state for live edits across sessions.
