# Session protocol

Implemented in `SessionWire` and `InviteCode`. Protocol version **1**.

## Invite code

`HOST:PORT/TOKEN`

- `HOST`: hostname or IP. IPv6 must be in brackets (parsing only; `/pw host` lists IPv4).
- `PORT`: 1024-65535.
- `TOKEN`: 32 hex characters (128 random bits), case-insensitive.

## Framing

TCP stream of frames, big-endian:

| Field | Type |
| --- | --- |
| length of the rest | int32, 7 to 16384 |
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

Non-finite coordinates are rejected.

## Handshake

1. Guest connects and sends `Hello`.
2. Host compares the token in constant time. It replies `Rejected` for a wrong token, a full or
   closed session, or a UUID that is already connected (including the host's).
3. Otherwise the host queues `Welcome` and then the latest `PlayerState` of everyone, before
   the new peer can receive broadcasts.
4. Both sides exchange `PlayerState`. A guest sending anything else is disconnected.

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
