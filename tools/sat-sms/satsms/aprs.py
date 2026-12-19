"""APRS payload parsing (text messages relayed by the ISS digipeater)."""


def parse_aprs(info):
    """Classify an APRS information field.

    The message format (:ADDRESSEE:text{id) is the "SMS-like" part: it is a
    short text message addressed to another station.
    """
    text = info.decode("latin-1", "replace")
    if text.startswith(":"):
        addressee = text[1:10].strip()
        body = text[10:]
        # Some stations include the ':' separator after the 9-char address.
        if body.startswith(":"):
            body = body[1:]
        msg_id = ""
        if "{" in body:
            body, msg_id = body.split("{", 1)
        return {
            "kind": "message",
            "to": addressee,
            "text": body.strip(),
            "id": msg_id.strip(),
        }
    if text.startswith(">"):
        return {"kind": "status", "text": text[1:].strip()}
    if text.startswith("!"):
        return {"kind": "position", "text": text[1:].strip()}
    return {"kind": "other", "text": text}
