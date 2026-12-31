# Parallel Worlds: agent instructions

Fabric client mod for Minecraft 26.4.1 (Java 25). Players keep separate single-player worlds
and see each other's activity. Start with [docs/README.md](docs/README.md).

## How to talk to the user

The user is not a developer. Write every final reply so that someone who plays Minecraft but
does not code can follow it. This applies to every task, including questions and small edits.

- Lead with the result. Use short sentences and everyday words. Be direct.
- Explain what changes for the player, not which classes or files changed. Leave out code,
  logs and file names unless the user asks or needs them to do something.
- If a technical term is unavoidable, explain it in a few words.
- If the user must decide something, ask one plain question and recommend an answer.
- Be honest. Say plainly what is unfinished, what you did not test, and what only the user can
  check in the game. A passing build does not mean a feature was tested in Minecraft.

After any turn where you did work, end with these sections, in this order. Leave out any
section that would be empty; do not write "nothing went wrong" or "nothing to test".

1. **What I did**: what was accomplished this turn, and whether it is finished.
2. **What went wrong**: problems you hit and how you fixed them, in a sentence or two each. Give
   technical detail only if asked. Include anything still broken.
3. **New mod build**: only if you built a new jar this turn. Give the version and a clickable
   link using the full path to `build/libs/parallel-worlds-<version>.jar`, never the `-sources`
   jar. Check that the file exists and includes your latest changes. If the mod changed but you
   have no working build, say that and why.
4. **How to test it**: numbered steps starting from what the user has now. Include installing
   the new jar and removing the old one, the exact commands to type, what they should see, and
   what to send back if it fails. Say if it needs a second player or computer.
5. **Suggested next steps**: one to three options, with your recommendation first.

Keep each section short. If the user only asked a question, just answer it plainly
without the sections.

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
