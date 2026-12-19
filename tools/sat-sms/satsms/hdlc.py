"""HDLC framing: NRZI decode, flag detection, bit de-stuffing, CRC-16/X.25."""


def nrzi_decode(raw_bits):
    """HDLC uses NRZI: a transition is 0, no transition is 1."""
    out = []
    prev = None
    for b in raw_bits:
        if prev is not None:
            out.append(0 if b != prev else 1)
        prev = b
    return out


def frames(nrzi_bits):
    """Split a NRZI-decoded bit stream into de-stuffed frame bit lists."""
    FLAG = [0, 1, 1, 1, 1, 1, 1, 0]
    out = []
    cur = []
    ones = 0
    for bit in nrzi_bits:
        cur.append(bit)
        if len(cur) >= 8 and cur[-8:] == FLAG:
            content = cur[:-8]
            if content:
                out.append(content)
            cur = []
            ones = 0
            continue
        if bit:
            ones += 1
        else:
            # After five consecutive 1s a 0 is stuffed; drop it. The counter
            # (not a look-back at cur) prevents eating the next real zero.
            if ones >= 5:
                cur.pop()
            ones = 0
    # A capture can end before the closing flag: keep the tail and let the
    # CRC decide whether it is a real frame.
    if cur:
        out.append(cur)
    return out


def bits_to_bytes(bits):
    """Pack LSB-first bits into bytes (AX.25 transmits LSB first)."""
    out = []
    for i in range(0, len(bits) - 7, 8):
        v = 0
        for j in range(8):
            v |= (bits[i + j] & 1) << j
        out.append(v)
    return bytes(out)


def crc16_x25(data, init=0xFFFF):
    """CRC-16/X.25 (the AX.25 FCS), reflected polynomial 0x8408, no final XOR."""
    crc = init
    for byte in data:
        crc ^= byte
        for _ in range(8):
            crc = (crc >> 1) ^ 0x8408 if crc & 1 else crc >> 1
    return crc


def fcs_complement(data):
    """The FCS as transmitted: one's complement of the CRC."""
    return crc16_x25(data) ^ 0xFFFF


def fcs_ok(frame_bytes):
    """AX.25 appends the complement of the CRC little-endian; a valid frame
    leaves the 0xF0B8 residue when the CRC is run over it again."""
    return len(frame_bytes) >= 2 and crc16_x25(frame_bytes) == 0xF0B8


def parse_frames(raw_bits):
    """Raw demodulated bits -> list of validated AX.25 frames (bytes)."""
    good = []
    for bits in frames(nrzi_decode(raw_bits)):
        data = bits_to_bytes(bits)
        if len(data) >= 17 and fcs_ok(data):
            good.append(data)
    return good
