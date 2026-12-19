"""Round-trip tests: APRS text -> AFSK WAV -> demodulate -> AX.25 -> APRS."""

import os
import random
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from satsms.afsk import demod_candidates, read_wav_mono, write_wav_mono  # noqa: E402
from satsms.aprs import parse_aprs  # noqa: E402
from satsms.ax25 import parse_frame  # noqa: E402
from satsms.encoder import encode, frame_bits, nrzi_encode  # noqa: E402
from satsms.hdlc import parse_frames  # noqa: E402

SR = 22050


def _decode(samples):
    tmp = os.path.join(tempfile.gettempdir(), "satsms-test.wav")
    write_wav_mono(tmp, SR, samples)
    sr, data = read_wav_mono(tmp)
    frames = []
    for bits in demod_candidates(sr, data):
        frames += parse_frames(bits)
    return frames


def test_message_roundtrip():
    info = ":BLUE-2   :Hello from the ISS!{42"
    frame, samples = encode(info, sr=SR)
    frames = _decode(samples)
    assert frames, "no frame decoded"
    assert frames[0] == frame, "decoded frame differs"
    parsed = parse_frame(frames[0])
    assert parsed["src"] == "N0CALL-1", parsed["src"]
    assert parsed["dest"] == "APRS", parsed["dest"]
    assert parse_aprs(parsed["info"]) == {
        "kind": "message",
        "to": "BLUE-2",
        "text": "Hello from the ISS!",
        "id": "42",
    }


def test_noisy_signal():
    info = ">status beacon"
    frame, samples = encode(info, sr=SR)
    rnd = random.Random(7)
    noisy = [s + rnd.uniform(-0.06, 0.06) for s in samples]
    frames = _decode(noisy)
    assert frames and frames[0] == frame, "noisy frame not decoded"


def test_crc_rejects_corruption():
    frame, _ = encode(">corrupt me", sr=SR)
    bad = bytearray(frame)
    bad[18] ^= 0xFF
    bits = nrzi_encode(frame_bits(bytes(bad)))
    assert parse_frames(bits) == [], "corrupted frame passed the CRC"


if __name__ == "__main__":
    test_message_roundtrip()
    print("ok message roundtrip")
    test_noisy_signal()
    print("ok noisy signal")
    test_crc_rejects_corruption()
    print("ok crc rejects corruption")
    print("all tests passed")
