"""AX.25 frame parsing."""


def _address(frame, i):
    call = "".join(chr(b >> 1) for b in frame[i : i + 6]).strip()
    ssid_byte = frame[i + 6]
    ssid = (ssid_byte >> 1) & 0x0F
    label = call if not ssid else "%s-%d" % (call, ssid)
    return label, bool(ssid_byte & 1)


def parse_frame(frame):
    """Parse one validated AX.25 frame (bytes, including the FCS)."""
    dest, last = _address(frame, 0)
    src, last = _address(frame, 7)
    i = 14
    path = []
    while not last:
        via, last = _address(frame, i)
        path.append(via)
        i += 7
    control = frame[i]
    i += 1
    pid = None
    # Unnumbered Information frames (UI, 0x03/0x13) carry a PID byte.
    if control & 0x01 and (control & 0x03) == 0x03:
        pid = frame[i]
        i += 1
    info = frame[i:-2]  # strip the 2-byte FCS
    return {
        "dest": dest,
        "src": src,
        "path": path,
        "control": control,
        "pid": pid,
        "info": info,
    }
