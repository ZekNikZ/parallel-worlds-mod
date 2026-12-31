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

1. On every client tick, `ConnectionManager.tick` samples the local player at most once per
   100 ms (about 10 Hz): UUID, name, dimension id, position, yaw, pitch, timestamp.
2. A host calls `SessionHost.publishLocalSnapshot`, which broadcasts it. A guest calls
   `SessionClient.sendSnapshot`.
3. The host checks that a guest's snapshot carries that guest's UUID, replaces the name with
   the one from the handshake, stores it as the latest, and relays it to the other guests.
4. Receivers put snapshots into `ConnectionManager`'s map keyed by player UUID.
5. `/pw players` reads that map. Nothing is rendered in the world yet.

`worldId` is the dimension id (for example `minecraft:overworld`). It does not identify a save
or a seed.

## Data isolation

The boundary holds by construction: network code only produces `RemotePlayerSnapshot` values,
which are not Minecraft entities, and the only consumer is chat output. Any new message type or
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

## Backpressure and limits

| Item | Value |
| --- | --- |
| Remote players per host | 32 (safety cap, untested) |
| Open sockets including pending handshakes | 48 |
| Guest outgoing queue | 1 snapshot; a newer one replaces it |
| Host per-peer outgoing queue | 128 messages; overflow disconnects the peer |
| Guest connect / handshake read timeout | 10 s / 10 s |
| Host handshake read timeout | 15 s |
| After handshake | No read timeout; TCP keepalive only, no heartbeat |

## Commands

| Command | Behavior |
| --- | --- |
| `/pw host [port]` | Host (default 25576, range 1024-65535). Prints one click-to-copy invite per non-loopback IPv4 address. |
| `/pw join HOST:PORT/TOKEN` | Connect to a host (greedy string argument, so punctuation survives) |
| `/pw status` | State, detail, peer count when hosting, known remote positions. When hosting it shows a `YOUR_IP:PORT/TOKEN` template. |
| `/pw players` | Remote players with dimension and coordinates |
| `/pw leave` | Close the session |
