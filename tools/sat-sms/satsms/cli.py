"""Command line: decode APRS text messages from a WAV file or an RTL-SDR."""

import argparse
import os
import shutil
import subprocess
import sys
import tempfile
import wave

from .afsk import demod_candidates, read_wav_mono
from .aprs import parse_aprs
from .ax25 import parse_frame
from .hdlc import parse_frames

ISS_FREQ = "145.825M"
SAMPLE_RATE = 22050


def decode_file(path):
    sr, samples = read_wav_mono(path)
    seen = set()
    out = []
    for bits in demod_candidates(sr, samples):
        for frame in parse_frames(bits):
            if frame in seen:
                continue
            seen.add(frame)
            parsed = parse_frame(frame)
            parsed["aprs"] = parse_aprs(parsed["info"])
            out.append(parsed)
    return out


def print_frames(frames):
    if not frames:
        print("no AX.25 frames decoded")
        return
    for f in frames:
        relay = ">" + ",".join(f["path"]) if f["path"] else ""
        print("%s%s -> %s" % (f["src"], relay, f["dest"]))
        a = f["aprs"]
        if a["kind"] == "message":
            extra = " (id %s)" % a["id"] if a["id"] else ""
            print("  MESSAGE to %s: %s%s" % (a["to"], a["text"], extra))
        else:
            print("  %s: %s" % (a["kind"], a["text"]))


def record_live(seconds, freq):
    """Capture audio from an RTL-SDR via rtl_fm (receive only)."""
    if not shutil.which("rtl_fm"):
        sys.exit("rtl_fm not found. Install RTL-SDR drivers (e.g. rtl-sdr package on Linux/macOS, "
                 "Zadig + rtl_fm on Windows), or decode a recording with --input <wav>.")
    cmd = ["rtl_fm", "-f", freq, "-M", "fm", "-s", str(SAMPLE_RATE), "-g", "42", "-l", "0"]
    proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    assert proc.stdout is not None
    data = proc.stdout.read(SAMPLE_RATE * 2 * seconds)
    proc.kill()
    path = os.path.join(tempfile.gettempdir(), "iss-aprs.wav")
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SAMPLE_RATE)
        w.writeframes(data)
    return path


def main(argv=None):
    ap = argparse.ArgumentParser(description="Receive-only ISS APRS / AX.25 text message decoder.")
    ap.add_argument("--input", "-i", help="WAV file to decode (mono)")
    ap.add_argument("--live", action="store_true", help="record from an RTL-SDR with rtl_fm")
    ap.add_argument("--seconds", type=int, default=120, help="live capture length (default 120)")
    ap.add_argument("--freq", default=ISS_FREQ, help="frequency for --live (default ISS %s)" % ISS_FREQ)
    args = ap.parse_args(argv)

    if args.input:
        print_frames(decode_file(args.input))
    elif args.live:
        path = record_live(args.seconds, args.freq)
        print("recorded %s" % path)
        print_frames(decode_file(path))
    else:
        ap.print_help()
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
