# Claude Code ↔ Pet bridge

`pet-bridge.py` is a Claude Code **hook** that makes the desktop pet react to
Claude Code's real activity and answer its permission prompts (human-in-the-loop).

It talks to the pet over its local WebSocket (`ws://127.0.0.1:<port>/pet`), reading
the port from `~/Library/Application Support/PetAssistant/port`. **No changes to the
pet app are needed** — the bridge is just this script plus hook config.

## What it does

| Claude Code hook | Bridge action | Pet |
|------------------|---------------|-----|
| `PreToolUse` (any tool) | send `permission_request`, **block** until you click Sí/No | ALERT + bubble → decision |
| `PostToolUseFailure`    | send `task_error` (fire-and-forget) | ERROR |
| `Stop` (turn ends)      | send `task_done` (fire-and-forget)  | HAPPY → IDLE |

A grant → `permissionDecision: "allow"` (tool runs). A deny (or the pet's 30 s
timeout) → `"deny"` (tool blocked). The pet's "Sí" replaces Claude Code's ASK
prompt; existing `deny` rules in your settings are still enforced (hooks can only
tighten, never loosen).

## Safety

- **Fail-open**: if the pet is closed/unreachable or anything errors, the hook
  exits 0 with no output → Claude Code uses its normal permission flow. You are
  never left hanging.
- **Serialized**: an `flock` on `…/PetAssistant/bridge.lock` shows one bubble at a
  time, so parallel tool batches don't clobber the pet's single bubble (they queue).
- **Kill-switch**: disable instantly without editing settings:
  ```bash
  touch ~/.claude/pet-bridge-disabled      # off
  rm    ~/.claude/pet-bridge-disabled      # on
  # or per-invocation: PET_BRIDGE=off
  ```

## Install (global, all projects)

Add to `~/.claude/settings.json` (merge with any existing `hooks`):

```json
{
  "hooks": {
    "PreToolUse":         [{ "matcher": "*", "hooks": [{ "type": "command", "command": "python3 /Users/urcino/Desktop/venttie/pet-assistant/bridge/pet-bridge.py", "timeout": 300, "statusMessage": "Preguntando a la mascota…" }] }],
    "PostToolUseFailure": [{ "matcher": "*", "hooks": [{ "type": "command", "command": "python3 /Users/urcino/Desktop/venttie/pet-assistant/bridge/pet-bridge.py" }] }],
    "Stop":               [{ "hooks": [{ "type": "command", "command": "python3 /Users/urcino/Desktop/venttie/pet-assistant/bridge/pet-bridge.py" }] }]
  }
}
```

Verify with `/hooks`. Then run the pet (`cd pet-assistant && ./gradlew run`).

## Test the script directly (no settings needed)

```bash
# Pet must be running. This should pop a Sí/No bubble; your click prints the JSON.
echo '{"hook_event_name":"PreToolUse","tool_name":"Bash","tool_input":{"command":"ls -la"},"session_id":"t"}' \
  | python3 pet-bridge.py
```

## Tuning

- **Gate scope** — currently `"*"` gates *every* tool (chatty). To gate only
  mutating tools, change the `PreToolUse` matcher to `"Bash|Write|Edit|MultiEdit|NotebookEdit|mcp__.*"`.
- **Pet answer window** — the pet auto-denies after 30 s (`PermissionManager`).
  The **Auto-No** toggle in Ajustes disables that deadline: the prompt then waits
  for the human indefinitely *on the pet side*. The hook's `timeout` (300 s) and
  this script's `PERMISSION_TIMEOUT` (300 s) remain the outer bound — an
  unanswered prompt past 5 min fails **open** to Claude Code's normal permission
  flow (never a silent allow, never a hang).

## Rollback

Remove the `hooks` block from `~/.claude/settings.json`, or set
`"disableAllHooks": true`, or leave the kill-switch file in place.
