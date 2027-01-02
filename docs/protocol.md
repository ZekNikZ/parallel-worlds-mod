# Session protocol

Implemented in `SessionWire` and `InviteCode`. Protocol version **10**.

## Invite code

`HOST:PORT/TOKEN`

- `HOST`: hostname or IP. IPv6 must be in brackets (parsing only; `/pw host` lists IPv4).
- `PORT`: 1024-65535.
- `TOKEN`: 32 hex characters (128 random bits), case-insensitive.

## Framing

TCP stream of frames, big-endian:

| Field | Type |
| --- | --- |
| length of the rest | int32, 7 to 32768 |
| magic | int32 `0x50575331` (`PWS1`) |
| version | int16 |
| type | uint8 |
| body | depends on type |

Strings are a uint16 byte length followed by UTF-8. UUIDs are two int64s (most significant
first). Trailing bytes, unknown types, wrong magic or version, and over-long strings are errors
that end the connection.

## Messages

| Type | Name | Direction | Body (string limits in bytes) |
| --- | --- | --- | --- |
| 1 | Hello | guest to host | token (128), playerId, playerName (64) |
| 2 | Welcome | host to guest | hostId, hostName (64) |
| 3 | PlayerState | both | playerId, displayName (64), worldId (128), x, y, z (float64), yaw, pitch (float32), capturedAtMillis (int64) |
| 4 | PeerLeft | host to guest | playerId, playerName (64) |
| 5 | Rejected | host to guest | reason (256) |
| 6 | BlockEdit | both | playerId, dimension (128), x, y, z (int32), before (512), after (512), saved-history flag (boolean) |
| 7 | Ping | host to guest | nonce (int64) |
| 8 | Pong | guest to host | echoed nonce (int64) |
| 9 | Latency | host to guest | measured player UUID, round-trip milliseconds (int32) |
| 10 | WorldProfile | both | player ID, display name (64), seed fingerprint (64), generation fingerprint (64), mod fingerprint (64) |
| 11 | BlockBatch | both | count (uint8, 1–24), followed by that many BlockEdit bodies |
| 12 | EntityBatch | both | owner UUID, dimension (128), count (uint8, 0–48), then entity UUID, name (96), x, y, z (float64), width and height (float32), item flag, mob flag, entity type identifier (80), item identifier (80, empty when absent), yaw and pitch (float32) per entity |
| 13 | SkippedBlocks | both | positive count of unsent updates evicted (int32) |

Fingerprints are session-specific SHA-256 hex strings. An empty field means the comparison
is unavailable. The host checks the sender’s UUID, uses their handshake name, and relays the
latest profile for each connected peer, including to late joiners. Neither the seed nor
the underlying world-generation data is sent.

An entity batch replaces that peer’s previous sample. An empty batch removes all of
that peer’s entity overlays. The host validates owners as with player and block data.
Skip notices are coalesced before the client warns or relays them. A host outbox also
notifies the specific guest when it loses pending blocks meant for that guest.

Non-finite coordinates are rejected. Block states are registry-backed state strings, including properties. All air variants use `minecraft:air`.

## Handshake

1. Guest connects and sends `Hello`.
2. Host compares the token in constant time. It replies `Rejected` for a wrong token, a full or
   closed session, or a UUID that is already connected (including the host's).
3. Otherwise the host queues `Welcome`, the latest player positions and world profiles, and
   the retained block edits before the new peer receives live broadcasts.
4. Both sides exchange `PlayerState` and `BlockEdit`. The host verifies that guest updates match the UUID from the handshake. Block edits for the same coordinate may be combined before sending. The host uses BlockBatch frames for retained and live edits. It sends retained edits after the initial positions and profiles.

The host probes each guest approximately every two seconds, with at most one outstanding
probe. It measures round-trip time using its monotonic clock and shares the result with guests.
The guest uses its own result for the host’s row. Measurements expire after eight seconds.

## Security

The traffic is **not encrypted**, the player identity in `Hello` is not verified, and there is
no rate limiting. The token only gates access. This is for private testing between people who
trust each other.

## Changing the protocol

Any change to the encoding or meaning of a message must bump `SessionWire.VERSION`, update this
page and extend the smoke test. Peers on different versions are disconnected; there is no
negotiation.

The separate `Protocol`/`PacketCodec` classes (magic `PWLD`) are unused and are not part of
this wire format.

After the handshake, both endpoints allow up to 20 seconds without incoming bytes before closing the connection. The host sends periodic pings while idle. This timeout does not change the frame format.
