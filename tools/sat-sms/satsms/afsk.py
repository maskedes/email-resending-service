"""Bell 202 AFSK demodulator for 1200-baud packet radio (APRS)."""

import array
import math
import wave

MARK_HZ = 1200.0
SPACE_HZ = 2200.0
BAUD = 1200.0


def read_wav_mono(path):
    """Return (sample_rate, float samples in [-1, 1]) for a mono WAV file."""
    with wave.open(path, "rb") as w:
        if w.getnchannels() != 1:
            raise ValueError("mono WAV required (got %d channels)" % w.getnchannels())
        sr = w.getframerate()
        width = w.getsampwidth()
        raw = w.readframes(w.getnframes())
    if width == 2:
        data = [s / 32768.0 for s in array.array("h", raw)]
    elif width == 1:
        data = [(b - 128) / 128.0 for b in raw]
    elif width == 4:
        data = [s / 2147483648.0 for s in array.array("i", raw)]
    else:
        raise ValueError("unsupported sample width: %d" % width)
    return sr, data


def write_wav_mono(path, sr, samples):
    """Write float samples in [-1, 1] as 16-bit mono WAV."""
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(sr)
        w.writeframes(array.array("h", [max(-32767, min(32767, int(s * 32767))) for s in samples]).tobytes())


def _tone_energy(block, sr, freq):
    """Energy of an exact frequency in a block (cos/sin correlation)."""
    re = im = 0.0
    w = 2.0 * math.pi * freq / sr
    for k, x in enumerate(block):
        re += x * math.cos(w * k)
        im += x * math.sin(w * k)
    return re * re + im * im


def soft_discriminator(sr, samples):
    """Per-sample soft decision: mark energy minus space energy (>0 = mark)."""
    spb = sr / BAUD
    win = max(8, int(round(spb)))
    n = len(samples)
    soft = [0.0] * n
    for i in range(n - win):
        block = samples[i : i + win]
        soft[i] = _tone_energy(block, sr, MARK_HZ) - _tone_energy(block, sr, SPACE_HZ)
    # The sliding window runs out of samples at the end: hold the last value
    # so the final bits are decided instead of being read as a space tone.
    if n > win:
        last = soft[n - win - 1]
        for i in range(n - win, n):
            soft[i] = last
    return soft


def sample_bits(soft, sr, phase):
    """Slice the soft stream at the bit clock with a given phase offset.

    The decision at each bit center is averaged over a small window, which
    is much more robust to audio noise than a single sample.
    """
    spb = sr / BAUD
    half = max(1, int(spb / 4))
    bits = []
    k = 0
    while True:
        i = int(round(phase + k * spb))
        if i >= len(soft):
            break
        lo, hi = max(0, i - half), min(len(soft), i + half + 1)
        avg = sum(soft[lo:hi]) / (hi - lo)
        bits.append(1 if avg > 0 else 0)
        k += 1
    return bits


def demod_candidates(sr, samples, step=0.5):
    """All bit streams for phases across one bit period.

    The APRS packet is short, so a fixed phase per stream is enough; the
    caller keeps the streams whose AX.25 CRC validates. (A transition-based
    PLL slips on the 2200 Hz tone, which crosses zero ~1.8x per bit.)
    """
    soft = soft_discriminator(sr, samples)
    spb = sr / BAUD
    seen = set()
    out = []
    phase = 0.0
    while phase < spb:
        bits = tuple(sample_bits(soft, sr, phase))
        if bits not in seen:
            seen.add(bits)
            out.append(list(bits))
        phase += step
    return out


def demod_bits(sr, samples):
    """Single bit stream at phase 0 (legacy helper; prefer demod_candidates)."""
    return sample_bits(soft_discriminator(sr, samples), sr, 0.0)
