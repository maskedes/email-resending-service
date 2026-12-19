"""AX.25/APRS encoder + AFSK modulator (used for tests and offline samples)."""

import math

from .afsk import BAUD, MARK_HZ, SPACE_HZ
from .hdlc import fcs_complement

FLAG = [0, 1, 1, 1, 1, 1, 1, 0]


def _addr(call, ssid, last):
    base = (call.upper() + " " * 6)[:6]
    out = [ord(c) << 1 for c in base]
    out.append(0x60 | ((ssid & 0x0F) << 1) | (1 if last else 0))
    return out


def build_frame(dest, dest_ssid, src, src_ssid, info, digis=()):
    """Return a complete AX.25 UI frame with FCS (bytes)."""
    out = []
    addrs = [(dest, dest_ssid), (src, src_ssid)] + list(digis)
    for i, (call, ssid) in enumerate(addrs):
        out += _addr(call, ssid, i == len(addrs) - 1)
    out += [0x03, 0xF0]  # UI frame, no layer 3 protocol
    out += list(info.encode("latin-1"))
    crc = fcs_complement(bytes(out))
    out += [crc & 0xFF, crc >> 8]
    return bytes(out)


def frame_bits(frame):
    """Bytes -> bit-stuffed HDLC bit stream wrapped in flags (LSB first)."""
    bits = []
    for byte in frame:
        bits += [(byte >> j) & 1 for j in range(8)]
    stuffed = []
    ones = 0
    for b in bits:
        stuffed.append(b)
        if b:
            ones += 1
            if ones == 5:
                stuffed.append(0)
                ones = 0
        else:
            ones = 0
    return FLAG * 8 + stuffed + FLAG


def nrzi_encode(bits, start_level=1):
    level = start_level
    out = [level]
    for b in bits:
        if b == 0:
            level ^= 1
        out.append(level)
    return out


def afsk_modulate(levels, sr, amplitude=0.6):
    """NRZI levels -> continuous-phase AFSK audio samples."""
    spb = sr / BAUD
    out = []
    phase = 0.0
    for i, level in enumerate(levels):
        freq = MARK_HZ if level else SPACE_HZ
        count = int(round((i + 1) * spb)) - int(round(i * spb))
        for _ in range(count):
            phase += 2.0 * math.pi * freq / sr
            out.append(amplitude * math.sin(phase))
    return out


def encode(info, dest="APRS", dest_ssid=0, src="N0CALL", src_ssid=1, sr=22050):
    """Full pipeline: APRS info text -> WAV samples."""
    frame = build_frame(dest, dest_ssid, src, src_ssid, info)
    return frame, afsk_modulate(nrzi_encode(frame_bits(frame)), sr)
