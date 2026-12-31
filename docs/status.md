# Status and roadmap

Current version: **0.1.3** (last updated 2026-12-31).

## Working

- Direct TCP host, join, status, players and leave commands
- Invite tokens, identity checks, peer relaying and disconnect handling
- Position, rotation and dimension sync at about 10 Hz, shown as chat coordinates
- Click-to-copy invites (0.1.3)

## Verification

| What | How | Version |
| --- | --- | --- |
| Session behavior | Automated loopback smoke test | every build |
| Join, movement updates, leave | Two Fabric 26.4.1 clients over loopback on Linux | 0.1.2 |
| Host, join, players, leave between two people | Project owner and a friend over Tailscale | before 0.1.3 |
| Click-to-copy invite | Clicked in Minecraft, copied text matched | 0.1.3 |

Not verified: connecting through router port forwarding, and more than a few players.

## Roadmap

| Milestone | Contents | State |
| --- | --- | --- |
| 1. Working build | Builds, loads without crashing | Done |
| 2. Basic connection | Host, join, token, identity, positions, disconnects | Done |
| 3. Player visualization | In-world markers, unique colors, names, per-player visibility | **Next** |
| 4. Block overlays | Block events, separate storage, outlines, fills, opacity settings | Not started |
| 5. Chunks and entities | Chunk history (player, version), entity sync, performance | Not started |
| 6. Advanced | Friend's World View, resource packs, version checks, world-gen sync, relay | Not started |

## Known gaps

- No encryption, verified identity or rate limiting ([protocol.md](protocol.md#security))
- No relay or NAT traversal
- No heartbeat or post-handshake read timeout
- No world-generation, seed or mod-list checks; players match these by hand
- No explicit mod-version or Minecraft-version check in the handshake, only the protocol version
- No persistence of remote data and no settings UI
- `fabric.mod.json` accepts any Fabric API version
