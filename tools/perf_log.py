#!/usr/bin/env python3
"""Read PocketChord PerfProbe lines from the phone's logdr socket.

The app logs one aggregate line every 5 s under the tag "PerfProbe":
    lat n=.. p50=.. p90=.. max=.. ms underrun=.. late=..
    jank frames=.. janky=.. avg=..ms max=..ms

Usage:
    python3 tools/perf_log.py               # collect ~8 s of backlog, print matches
    python3 tools/perf_log.py --follow      # keep streaming until Ctrl-C
    python3 tools/perf_log.py --all         # print every decoded line, not just PerfProbe

Wire format (Android logdr, SEQPACKET): each packet is
    u16 len | u16 hdr_size | i32 pid | i32 tid | u32 sec | u32 nsec | u32 lid | u32 uid | msg[len]
The msg interior framing varies by buffer; we extract printable ASCII runs,
which recovers tag+message reliably for our own lines.
"""
import argparse
import re
import socket
import sys
import time

SOCKET = "/dev/socket/logdr"
PRINTABLE = re.compile(rb"[\x20-\x7e]{6,}")


def read_packet(sock):
    try:
        return sock.recv(65536)
    except socket.timeout:
        return None


def decode(packet):
    if len(packet) < 28:
        return None
    (length, hdr_size) = packet[0:2], packet[2:4]
    length = int.from_bytes(length, "little")
    hdr_size = int.from_bytes(hdr_size, "little")
    if hdr_size < 20 or hdr_size > 64:
        return None
    sec = int.from_bytes(packet[12:16], "little")
    nsec = int.from_bytes(packet[16:20], "little")
    msg = packet[hdr_size:hdr_size + length]
    text = " ".join(m.decode("ascii", "replace") for m in PRINTABLE.findall(msg))
    return sec + nsec / 1e9, text


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--follow", action="store_true", help="stream until Ctrl-C")
    ap.add_argument("--all", action="store_true", help="print every line, not just PerfProbe")
    ap.add_argument("--seconds", type=float, default=8.0, help="collection window without --follow")
    args = ap.parse_args()

    sock = socket.socket(socket.AF_UNIX, socket.SOCK_SEQPACKET)
    sock.settimeout(1.0)
    sock.connect(SOCKET)
    sock.send(b"tail -d")
    deadline = time.time() + args.seconds
    shown = 0
    try:
        while args.follow or time.time() < deadline:
            packet = read_packet(sock)
            if packet is None:
                continue
            decoded = decode(packet)
            if decoded is None:
                continue
            ts, text = decoded
            if args.all or "PerfProbe" in text:
                stamp = time.strftime("%H:%M:%S", time.localtime(ts))
                print(f"[{stamp}] {text}")
                shown += 1
    except KeyboardInterrupt:
        pass
    finally:
        sock.close()
    if shown == 0:
        print("no matching lines in window — is the app running and playing?")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
