# Parallel Worlds: agent instructions

Fabric client mod for Minecraft 26.4.1 (Java 25). Players keep separate single-player worlds
and see each other's activity. Start with [docs/README.md](docs/README.md).

## Keep the documentation current

Documentation is part of every change. Update it in the same change as the code, not later.

| If you change | Update |
| --- | --- |
| Classes, packages, data flow, threading, lifecycle, limits, commands | [docs/architecture.md](docs/architecture.md) |
| Message formats, handshake, invite codes, security | [docs/protocol.md](docs/protocol.md) |
| Dependency versions, build, tests, CI, release steps | [docs/development.md](docs/development.md) |
| Features, verification results, known gaps, milestones | [docs/status.md](docs/status.md) |
| A design decision (the owner adds, changes or drops one) | [docs/overview.md](docs/overview.md) |
| Anything a player sees: install, commands, limits, version | [README.md](README.md) |

- Before finishing a task, check your diff against this table. Fix any doc that is now wrong,
  including statements you find stale that your change did not cause.
- Describe what the code does now. Label planned work as planned.
- [docs/original-handoff.md](docs/original-handoff.md) is a historical record; do not edit it.
- This repository is public. No invite codes, personal IP addresses or other private details.

## Rules

- **Remote data must never modify the local world or save.** No block, entity, chunk or save
  mutation from remote data.
- Keep networking separate from rendering and world generation. `network/` stays free of
  Minecraft classes.
- Bump `SessionWire.VERSION` when the wire format changes.
- Do not claim something works unless you ran it. Record how it was verified in
  [docs/status.md](docs/status.md).
- Full list: [docs/overview.md](docs/overview.md#engineering-rules).

## Commands

```bash
./gradlew build            # compile, package and smoke test
./gradlew sessionSmokeTest # networking test only
```
