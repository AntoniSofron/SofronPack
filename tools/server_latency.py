"""Minecraft server-list RTT over loopback, measured separately from tick-thread commands."""
import socket
import statistics
import struct
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
from runtime_smoke import rcon, read_exact


def packet(sock):
    length = 0
    for shift in range(0, 35, 7):
        part = read_exact(sock, 1)[0]
        length |= (part & 127) << shift
        if part < 128:
            if length > 1 << 20:
                raise ValueError("Invalid status response")
            return read_exact(sock, length)
    raise ValueError("Invalid status packet length")


def ping():
    with socket.create_connection(("127.0.0.1", 25566), timeout=10) as sock:
        sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        # Handshake, protocol -1, address, port, status intention.
        handshake = bytes.fromhex("00 ff ff ff ff 0f 09") + b"127.0.0.1" + struct.pack(">HB", 25566, 1)
        sock.sendall(bytes([len(handshake)]) + handshake + bytes.fromhex("01 00"))
        if packet(sock)[:1] != b"\0":
            raise ValueError("Missing status response")
        echo = b"\x01" + struct.pack(">q", time.monotonic_ns())
        start = time.perf_counter_ns()
        sock.sendall(b"\x09" + echo)
        if packet(sock) != echo:
            raise ValueError("Incorrect pong")
        return (time.perf_counter_ns() - start) / 1e6


def measure():
    for phase in ("idle", "generating"):
        if phase == "generating":
            print(rcon("forceload add 6144 6144 6399 6399"), flush=True)
        wire, command = [], []
        for i in range(105):
            elapsed = ping()
            start = time.perf_counter_ns()
            rcon("time query gametime")
            on_tick = (time.perf_counter_ns() - start) / 1e6
            if i >= 5:
                wire.append(elapsed)
                command.append(on_tick)
            time.sleep(0.08)
        for name, data in (("pong", wire), ("rcon", command)):
            print(f"LATENCY {phase} {name} n={len(data)} median_ms={statistics.median(data):.3f} "
                  f"p95_ms={sorted(data)[94]:.3f}", flush=True)


if __name__ == "__main__":
    measure()
