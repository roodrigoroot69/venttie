#!/usr/bin/env python3
"""
Claude Code <-> Pet bridge hook.

One script, registered on several Claude Code hook events, that forwards activity
to the desktop pet and routes tool-permission decisions through it (human-in-the-
loop). Dispatch is by the `hook_event_name` field of the JSON on stdin:

  PreToolUse         -> show a Sí/No bubble on the pet and BLOCK until the user
                        (or the pet's timeout) decides; print a permissionDecision.
  PostToolUseFailure -> fire-and-forget task_error (pet shows ERROR).
  Stop               -> fire-and-forget task_done  (pet shows HAPPY -> IDLE).

Design guarantees:
  * FAIL-OPEN: if the pet is down, unreachable, or anything throws, exit 0 with no
    output. Claude Code then falls back to its normal permission flow and is never
    left hanging.
  * KILL-SWITCH: `~/.claude/pet-bridge-disabled` file or PET_BRIDGE=off env -> no-op.
  * SERIALIZED: an flock ensures only one permission bubble is shown at a time, so
    parallel tool batches don't clobber the pet's single bubble.

stdlib only — safe to run as a hook from any cwd.
"""
import base64
import json
import os
import socket
import struct
import sys
import time
import uuid

CONNECT_TIMEOUT = 1.0          # give up fast if the pet isn't there (fail-open)
PERMISSION_TIMEOUT = 300.0     # how long the hook waits for the pet's answer
FIRE_AND_FORGET_LINGER = 0.15  # let a one-way frame flush before closing


def exit_open():
    """Fail-open: no decision, let Claude Code proceed normally."""
    sys.exit(0)


def kill_switched():
    if os.environ.get("PET_BRIDGE", "").lower() == "off":
        return True
    return os.path.exists(os.path.expanduser("~/.claude/pet-bridge-disabled"))


def config_dir():
    home = os.path.expanduser("~")
    if sys.platform == "darwin":
        return os.path.join(home, "Library", "Application Support", "PetAssistant")
    if os.name == "nt":
        base = os.environ.get("APPDATA", os.path.join(home, "AppData", "Roaming"))
        return os.path.join(base, "PetAssistant")
    base = os.environ.get("XDG_CONFIG_HOME", os.path.join(home, ".config"))
    return os.path.join(base, "PetAssistant")


def discover_port():
    with open(os.path.join(config_dir(), "port")) as f:
        return int(f.read().strip())


class WS:
    """Minimal RFC6455 client: text frames, client-masked, no TLS (loopback)."""

    def __init__(self, host, port, path="/pet"):
        self.sock = socket.create_connection((host, port), timeout=CONNECT_TIMEOUT)
        key = base64.b64encode(os.urandom(16)).decode()
        self.sock.sendall((
            f"GET {path} HTTP/1.1\r\n"
            f"Host: {host}:{port}\r\n"
            "Upgrade: websocket\r\n"
            "Connection: Upgrade\r\n"
            f"Sec-WebSocket-Key: {key}\r\n"
            "Sec-WebSocket-Version: 13\r\n\r\n"
        ).encode())
        resp = self._read_until(b"\r\n\r\n")
        if b"101" not in resp.split(b"\r\n")[0]:
            raise RuntimeError("handshake failed")

    def _read_until(self, delim):
        buf = b""
        while delim not in buf:
            chunk = self.sock.recv(1)
            if not chunk:
                break
            buf += chunk
        return buf

    def send(self, obj):
        payload = json.dumps(obj).encode()
        header = bytearray([0x81])
        n = len(payload)
        if n < 126:
            header.append(0x80 | n)
        elif n < (1 << 16):
            header.append(0x80 | 126)
            header += struct.pack(">H", n)
        else:
            header.append(0x80 | 127)
            header += struct.pack(">Q", n)
        mask = os.urandom(4)
        header += mask
        self.sock.sendall(bytes(header) + bytes(b ^ mask[i % 4] for i, b in enumerate(payload)))

    def recv(self, timeout):
        self.sock.settimeout(timeout)
        b0, b1 = self.sock.recv(1), self.sock.recv(1)
        if not b0 or not b1:
            return None
        length = b1[0] & 0x7F
        if length == 126:
            length = struct.unpack(">H", self._recv_exact(2))[0]
        elif length == 127:
            length = struct.unpack(">Q", self._recv_exact(8))[0]
        return json.loads(self._recv_exact(length).decode())

    def _recv_exact(self, n):
        buf = b""
        while len(buf) < n:
            chunk = self.sock.recv(n - len(buf))
            if not chunk:
                break
            buf += chunk
        return buf

    def close(self):
        try:
            self.sock.close()
        except OSError:
            pass


# The user must see EXACTLY what they approve (S.2): a silently truncated
# command can hide a malicious tail behind the ellipsis. Only beyond this
# (generous) bound do we cut — and then with an explicit, visible marker.
MESSAGE_MAX_CHARS = 4000


def permission_message(tool_name, tool_input):
    """Build the Spanish prompt from the tool call — verbatim, never silently cut."""
    ti = tool_input or {}
    if tool_name == "Bash":
        cmd = str(ti.get("command", "")).strip()
        if len(cmd) > MESSAGE_MAX_CHARS:
            omitted = len(cmd) - MESSAGE_MAX_CHARS
            cmd = f"{cmd[:MESSAGE_MAX_CHARS]}\n… [+{omitted} caracteres omitidos]"
        return f"Ejecutar:\n{cmd}"
    if tool_name in ("Write", "Edit", "MultiEdit", "NotebookEdit"):
        return f"Modificar {ti.get('file_path', '?')}?"
    if tool_name == "Read":
        return f"Leer {ti.get('file_path', '?')}?"
    return f"Permitir {tool_name}?"


def decision(allow, reason):
    print(json.dumps({"hookSpecificOutput": {
        "hookEventName": "PreToolUse",
        "permissionDecision": "allow" if allow else "deny",
        "permissionDecisionReason": reason,
    }}))


def handle_permission(host, port, event):
    """Round-trip: ask the pet, block for the answer, emit an allow/deny decision.
    Serialized via flock so only one bubble is shown across parallel hooks."""
    import fcntl
    lock_path = os.path.join(config_dir(), "bridge.lock")
    lock = open(lock_path, "w")
    try:
        fcntl.flock(lock, fcntl.LOCK_EX)
        ws = WS(host, port)
    except Exception:
        # Can't reach the pet -> fail open (normal Claude Code prompt).
        exit_open()
    try:
        req_id = uuid.uuid4().hex
        msg = permission_message(event.get("tool_name", "?"), event.get("tool_input"))
        ws.send({"type": "permission_request", "requestId": req_id, "message": msg})
        resp = ws.recv(PERMISSION_TIMEOUT)
        if resp and resp.get("type") == "permission_response" and resp.get("requestId") == req_id:
            granted = bool(resp.get("granted"))
            decision(granted, "Aprobado por la mascota" if granted else "Denegado por la mascota")
        else:
            exit_open()  # unexpected/no response -> don't block the user
    except Exception:
        exit_open()
    finally:
        ws.close()
        try:
            fcntl.flock(lock, fcntl.LOCK_UN)
            lock.close()
        except OSError:
            pass


def fire_and_forget(host, port, obj):
    try:
        ws = WS(host, port)
    except Exception:
        exit_open()
    try:
        ws.send(obj)
        time.sleep(FIRE_AND_FORGET_LINGER)
    finally:
        ws.close()


def main():
    if kill_switched():
        exit_open()
    try:
        event = json.load(sys.stdin)
    except Exception:
        exit_open()
    try:
        port = discover_port()
    except Exception:
        exit_open()  # no port file -> pet not running

    host = "127.0.0.1"
    name = event.get("hook_event_name")
    if name == "PreToolUse":
        handle_permission(host, port, event)
    elif name == "PostToolUseFailure":
        tid = str(event.get("tool_name", "tool"))
        fire_and_forget(host, port, {"type": "task_error", "id": tid,
                                     "message": f"Falló {tid}"})
    elif name == "Stop":
        fire_and_forget(host, port, {"type": "task_done", "id": "turn",
                                     "message": "Listo"})
    # Any other event: no-op, fail open.
    exit_open()


if __name__ == "__main__":
    main()
