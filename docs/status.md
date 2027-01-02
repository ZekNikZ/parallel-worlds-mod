# Status and roadmap

Current version: **0.1.25** (last updated 2027-01-02).

## Working

- Direct TCP host, join, status, players and leave commands
- Invite tokens, identity checks, peer relaying and disconnect handling
- Position, rotation and dimension sync up to 20 Hz with per-frame marker smoothing
- Click-to-copy invites (0.1.3)
- Colored markers and name labels within 128 blocks in the same dimension (0.1.4)

- Live block differences and TNT damage within 64 blocks (0.1.6)
- Built-in Tab roster with a right-click system cursor and measured connection bars (0.1.15)
- Late joiners receive retained block differences from the active host session (0.1.8)

- Color-coded world compatibility warnings (0.1.18)
- Batched block delivery with bounded backlogs and priority for connection messages (0.1.18)

- Smoothed nearby entity overlays with independent mob and item visibility, and tick-based block display (0.1.20)
- Yellow chat notices when the block backlog skips updates (0.1.19)

## Verification

| What | How | Version |
| --- | --- | --- |
| Session behavior | Automated loopback smoke test | every build |
| Join, movement updates, leave | Two Fabric 26.4.1 clients over loopback on Linux | 0.1.2 |
| Host, join, players, leave between two people | Project owner and a friend over Tailscale | before 0.1.3 |
| Click-to-copy invite | Clicked in Minecraft, copied text matched | 0.1.3 |
| In-world marker and name | Rendered a loopback peer snapshot in a Fabric 26.4.1 client on Linux | 0.1.4 |
| Live edits | In Minecraft, placed and broke a block and checked that a loopback peer received both. Rendered a loopback peer’s placed cube and broken outline. | 0.1.5 |
| Current block differences and colors | In Fabric 26.4.1, a temporary placement rendered then cleared, a terrain break rendered a crossed outline, TNT sent stone removals, and the Tab color changed both markers. | 0.1.6 |
| Tab palette and visibility controls | Opened the high panel in Minecraft, selected a color, and independently hid the test peer’s blocks and marker. Verified the preferences were saved. | 0.1.7 |
| Scoreboard links and late-join replay | Clicked palette and visibility controls in Minecraft, ran vanilla objectives list, and saw an already-placed block overlay after joining a test host. Loopback also verifies host and guest history before live updates. | 0.1.8 |
| Hold-to-show roster | In Minecraft, verified Tab press and release, Shift+Tab settings, all ten colors, visibility controls, and an overlay received on late join. | 0.1.9 |
| Native player list and scoreboard | Used the vanilla list display command in Minecraft and verified a late-joining client saw the test peer’s name, overlay color, score of 7, and retained block overlay. | 0.1.10 |
| Automatic native list and in-view controls | Hosted with the world list slot cleared, opened the native list before and after a peer joined, and used the palette and both visibility toggles while holding Tab. | 0.1.11 |
| Inline controls and measured latency | Held Tab in Minecraft, clicked all three controls in the native row, and saw green native bars for a loopback guest. The smoke test checks latency reports for the host and guests. | 0.1.12 |
| Tab camera and cursor modes | In Minecraft, confirmed camera rotation with Tab held, right-clicked, waited through key repeat, clicked the three controls, and released Tab to close the list. | 0.1.13 |
| In-game Tab pointer | Held Tab through key repeat after right-click, moved the in-game pointer, selected a color, and verified camera rotation resumed after Tab release. Tested in Linux Minecraft 26.4.1. | 0.1.14 |
| System cursor stability | In Linux Minecraft, sampled the native cursor 75 times while Tab repeated and the mouse moved. All samples showed the cursor after right-click, and all samples before opening and after release hid it. | 0.1.15 |
| Raised Tab buttons and color swatches | Opened the swatch palette in Minecraft, picked a color, and verified that both raised visibility buttons responded. | 0.1.16 |
| World compatibility | Two Fabric clients with copies of the same test world reported a match. After changing a copy’s seed and bonus-chest option, both clients warned and the session stayed connected. | 0.1.17 |
| Batched blocks and warning colors | Verified red and orange warnings in two Fabric clients with mismatching worlds. The guest placed 8,000 blocks in one fill and both clients remained connected. The TCP smoke test verified delivery of 6,500 distinct edits to host and observer. | 0.1.18 |
| Entity overlays and skip notices | A second Fabric client saw a cow and a stack of three diamonds, then saw both markers disappear. An edit of 32,768 blocks triggered yellow skip notices on both clients without disconnecting. | 0.1.19 |
| Entity visibility and tick updates | In two Fabric clients, independently hid a cow and a diamond stack, moved the cow, and observed a remote block appear and clear. A targeted check verified midpoint interpolation and continuity across samples. | 0.1.20 |

0.1.25 stages saved overlays in short per-chunk windows, keeps newer edits when replay arrives late, and preserves original block states across sessions. The smoke test checks late replay after a live removal. The visual behavior still needs a two-player test.

0.1.24 speeds up block replay, groups it by nearby chunks, and prioritizes fresh block edits. The smoke test covers replay order, replacing queued history with a live edit, and movement during a block burst. Actual Tailscale timing still needs a two-player test.

0.1.23 rendered a textured cow and dropped diamond in a Fabric client connected to a local test peer. The client also showed changing coordinates in `/pw players`. The loopback smoke test verified movement in both directions during a 6,500-block burst. The two affected players later confirmed that movement and entity textures worked over Tailscale.

0.1.22 builds and passes the session smoke test with textured entity metadata, live samples, and block history. An earlier 0.1.22 test showed avatar movement and incoming block edits in Minecraft. Entity texture rendering moved to world extraction after that test and still needs an in-game check. The reported one-way overlay issue with two real players has not been reproduced locally.

0.1.21 compiles and passes the session smoke test. A targeted journal check saved and reloaded a placement and a break, and confirmed that a temporary placement was skipped on replay. Account skin loading and the three display modes still need an in-game check with friends.

The 0.1.6 features were tested on Linux over loopback. They still need a two-player Tailscale test on Windows. Router port forwarding and sessions with more than a few players remain untested.

## Roadmap

| Milestone | Contents | State |
| --- | --- | --- |
| 1. Working build | Builds, loads without crashing | Done |
| 2. Basic connection | Host, join, token, identity, positions, disconnects | Done |
| 3. Player visualization | In-world markers, unique colors, names, per-player visibility | Done for the prototype. |
| 4. Block overlays | Block events, separate storage, outlines, fills, opacity settings | Live edits added. History and settings planned. |
| 5. Chunks and entities | Chunk history (player, version), entity sync, performance | Nearby entity outlines added. Chunk history planned |
| 6. Advanced | Friend's World View, resource packs, version checks, world-gen sync, relay | Not started |

## Known gaps

- No encryption, verified identity or rate limiting ([protocol.md](protocol.md#security))
- No relay or NAT traversal
- Latency probes do not force a disconnect when a reply is missing; there is no post-handshake read timeout
- Compatibility checks do not compare generated chunks or all mod-specific settings
- No explicit mod-version or Minecraft-version check in the handshake, only the protocol version
- Builds and missing blocks that predate installation of 0.1.21 are not scanned
- `fabric.mod.json` accepts any Fabric API version
