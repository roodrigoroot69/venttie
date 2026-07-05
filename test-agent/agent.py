#!/usr/bin/env python3
"""
Minimal test 'agent' for the desktop pet — stdlib only, no pip installs.

Implements just enough of RFC 6455 (client-side, text frames, no TLS, loopback)
to drive the pet: it sends task_started/progress/done/error, then a
permission_request and BLOCKS until the pet returns a permission_response with
the matching requestId — exactly the human-in-the-loop contract.

Usage:
    python3 agent.py            # auto-discovers the port from the pet's config dir
    python3 agent.py 8765       # or pass the port explicitly
"""
import base64
import json
import os
import socket
import struct
import sys
import time


def config_port_file():
    home = os.path.expanduser("~")
    if sys.platform == "darwin":
        return os.path.join(home, "Library", "Application Support", "PetAssistant", "port")
    if os.name == "nt":
        base = os.environ.get("APPDATA", os.path.join(home, "AppData", "Roaming"))
        return os.path.join(base, "PetAssistant", "port")
    base = os.environ.get("XDG_CONFIG_HOME", os.path.join(home, ".config"))
    return os.path.join(base, "PetAssistant", "port")


def discover_port():
    if len(sys.argv) > 1:
        return int(sys.argv[1])
    path = config_port_file()
    with open(path) as f:
        return int(f.read().strip())


class WS:
    """Tiny WebSocket client: text frames, client-masked, no fragmentation."""

    def __init__(self, host, port, path="/pet"):
        self.sock = socket.create_connection((host, port))
        key = base64.b64encode(os.urandom(16)).decode()
        handshake = (
            f"GET {path} HTTP/1.1\r\n"
            f"Host: {host}:{port}\r\n"
            "Upgrade: websocket\r\n"
            "Connection: Upgrade\r\n"
            f"Sec-WebSocket-Key: {key}\r\n"
            "Sec-WebSocket-Version: 13\r\n\r\n"
        )
        self.sock.sendall(handshake.encode())
        resp = self._read_until(b"\r\n\r\n")
        if b"101" not in resp.split(b"\r\n")[0]:
            raise RuntimeError(f"Handshake failed: {resp!r}")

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
        header = bytearray([0x81])  # FIN + text opcode
        n = len(payload)
        mask_bit = 0x80
        if n < 126:
            header.append(mask_bit | n)
        elif n < (1 << 16):
            header.append(mask_bit | 126)
            header += struct.pack(">H", n)
        else:
            header.append(mask_bit | 127)
            header += struct.pack(">Q", n)
        mask = os.urandom(4)
        header += mask
        masked = bytes(b ^ mask[i % 4] for i, b in enumerate(payload))
        self.sock.sendall(bytes(header) + masked)

    def recv(self):
        b0, b1 = self.sock.recv(1), self.sock.recv(1)
        if not b0 or not b1:
            return None
        length = b1[0] & 0x7F
        if length == 126:
            length = struct.unpack(">H", self._recv_exact(2))[0]
        elif length == 127:
            length = struct.unpack(">Q", self._recv_exact(8))[0]
        data = self._recv_exact(length)
        return json.loads(data.decode())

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


def main():
    port = discover_port()
    print(f"Connecting to ws://127.0.0.1:{port}/pet")
    ws = WS("127.0.0.1", port)

    print("-> task_started")
    ws.send({"type": "task_started", "id": "abc123", "message": "Ejecutando deploy…"})
    time.sleep(1.5)

    print("-> task_progress")
    ws.send({"type": "task_progress", "id": "abc123", "message": "50%"})
    time.sleep(1.5)

    print("-> task_done")
    ws.send({"type": "task_done", "id": "abc123", "message": "Deploy completado"})
    time.sleep(2.0)

    print("-> task_error")
    ws.send({"type": "task_error", "id": "xyz", "message": "Falló el build"})
    time.sleep(2.5)

    print("-> permission_request (blocking until you click Sí/No on the pet)…")
    ws.send({"type": "permission_request", "requestId": "perm-77",
             "message": "¿Permito borrar 12 archivos?"})
    resp = ws.recv()
    print(f"<- {resp}")
    if resp and resp.get("requestId") == "perm-77":
        print("GRANTED" if resp.get("granted") else "DENIED",
              "— the agent is unblocked and continues accordingly.")
    else:
        print("Unexpected response:", resp)

    ws.close()


if __name__ == "__main__":
    main()
