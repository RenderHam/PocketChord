#!/usr/bin/env python3
"""Read PocketChord PerfProbe lines from the phone.

Channel (default): loopback TCP — PocketChord's PerfProbeServer on
127.0.0.1:47821 serves a backlog of recent lines on connect, then streams
live lines. Android only lets an app read its own logcat entries, so the
logdr socket (kept as --logdr) cannot see another app's lines.

Lines arrive every 5 s under the PerfProbe tag:
    lat n=.. p50=.. p90=.. max=.. ms underrun=.. late=..
    jank frames=.. janky=.. avg=..ms max=..ms

Usage:
    python3 tools/perf_log.py               # backlog + ~8 s live, print matches
    python3 tools/perf_log.py --follow      # stream until Ctrl-C
    python3 tools/perf_log.py --all         # every line, not just PerfProbe
"""
import argparse
import re
import socket
import sys
import time

TCP_HOST = "127.0.0.1"
TCP_PORT = 47821
LOGDR = "/dev/socket/logdr"
PRINTABLE = re.compile(rb"[\x20-\x7e]{6,}")


def decode_logdr(packet):
    if len(packet) < 28:
        return None
    length = int.from_bytes(packet[0:2], "little")
    hdr_size = int.from_bytes(packet[2:4], "little")
    if hdr_size < 20 or hdr_size > 64:
        return None
    msg = packet[hdr_size:hdr_size + length]
    text = " ".join(m.decode("ascii", "replace") for m in PRINTABLE.findall(msg))
    return text


def lines_tcp(host, port, deadline, follow):
    sock = socket.create_connection((host, port), timeout=3)
    sock.settimeout(1.0)
    buf = b""
    try:
        while follow or time.time() < deadline:
            try:
                chunk = sock.recv(65536)
            except socket.timeout:
                continue
            if not chunk:
                break
            buf += chunk
            while b"\n" in buf:
                raw, buf = buf.split(b"\n", 1)
                if raw:
                    yield raw.decode("utf-8", "replace")
    finally:
        sock.close()


def lines_logdr(deadline, follow):
    sock = socket.socket(socket.AF_UNIX, socket.SOCK_SEQPACKET)
    sock.settimeout(1.0)
    sock.connect(LOGDR)
    sock.send(b"tail -d")
    try:
        while follow or time.time() < deadline:
            try:
                packet = sock.recv(65536)
            except socket.timeout:
                continue
            text = decode_logdr(packet)
            if text:
                yield text
    finally:
        sock.close()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--follow", action="store_true", help="stream until Ctrl-C")
    ap.add_argument("--all", action="store_true", help="print every line, not just PerfProbe")
    ap.add_argument("--seconds", type=float, default=8.0, help="collection window without --follow")
    ap.add_argument("--logdr", action="store_true", help="read logdr instead of the TCP channel")
    ap.add_argument("--host", default=TCP_HOST)
    ap.add_argument("--port", type=int, default=TCP_PORT)
    args = ap.parse_args()

    deadline = time.time() + args.seconds
    try:
        source = (
            lines_logdr(deadline, args.follow)
            if args.logdr
            else lines_tcp(args.host, args.port, deadline, args.follow)
        )
        shown = 0
        for text in source:
            # TCP lines all come from PerfProbeServer; logdr needs the tag filter.
            if args.all or args.logdr is False or "PerfProbe" in text:
                print(text)
                shown += 1
    except KeyboardInterrupt:
        return 0
    except (ConnectionRefusedError, OSError) as e:
        print(f"cannot reach PocketChord stats socket ({e}) — is the app open?")
        return 2
    if shown == 0:
        print("no matching lines in window — is the app open and playing?")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
