# Pet Assistant

A desktop pet (borderless, transparent, always-on-top animated sprite) that acts
as the presentation layer for an AI agent. The agent connects over a local
WebSocket and drives the pet's animations/sounds; permission requests round-trip
through a Yes/No bubble (human-in-the-loop).

Built per `openspec/changes/desktop-pet-assistant-poc/`.

## Requirements

- JDK 21+ (developed/verified on Temurin 26).
- The bundled Gradle wrapper uses **Gradle 9.6.1** (needed for JDK 26).

## Run

```bash
./gradlew run
```

A floating pet appears. Drag it by the sprite; use the **system tray** menu to
show/hide, change scale, or quit. Position, scale, and volume persist to:

- macOS: `~/Library/Application Support/PetAssistant/config.json`
- Linux: `$XDG_CONFIG_HOME/PetAssistant/config.json`
- Windows: `%APPDATA%\PetAssistant\config.json`

The effective WebSocket port is written to a `port` file in that same directory
for agent discovery (default `8765`, falls back to an ephemeral port if taken).

## Drive it with the test agent

With the app running:

```bash
python3 test-agent/agent.py        # auto-discovers the port
```

It sends `task_started → progress → done → error`, then a `permission_request`
and **blocks** until you click **Sí/No** on the pet (or 30s elapses → auto-deny).

## Protocol (JSON over `ws://127.0.0.1:<port>/pet`)

Agent → Pet:
```json
{"type":"task_started","id":"abc","message":"…"}
{"type":"task_progress","id":"abc","message":"50%"}
{"type":"task_done","id":"abc","message":"…"}
{"type":"task_error","id":"abc","message":"…"}
{"type":"permission_request","requestId":"perm-77","message":"¿Permito…?"}
```
Pet → Agent:
```json
{"type":"permission_response","requestId":"perm-77","granted":true}
```

## Package

```bash
./gradlew createDistributable          # -> build/compose/binaries/main/app/PetAssistant.app
./gradlew packageDmg                    # signed/notarized DMG is out of scope
```

## Platform notes

- **Click-through** is per-pixel native on macOS (`NSWindow.ignoresMouseEvents`
  via JNA): clicks over transparent areas fall through, clicks on the sprite are
  captured. Windows/Linux ship the Phase 1 baseline (whole window clickable) with
  `TODO`s in `platform/`.
- **No auth** on the loopback channel — any local process can connect. This is a
  known POC limitation; a shared-token handshake is the hardening path.
- Assets are **placeholders** (sprites drawn in code, sounds synthesized). See
  `src/main/resources/assets/README.md` to swap in real art/audio.
