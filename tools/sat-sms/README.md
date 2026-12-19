# sat-sms

Receive-only decoder for short text messages relayed by satellites: APRS
packets from the **ISS digipeater** (145.825 MHz) captured with an RTL-SDR.

No transmit: sending on amateur bands requires a licence, so this tool only
listens and decodes.

## How it works

```
RTL-SDR audio (or WAV)
  -> Bell 202 AFSK demodulator   (1200 baud, 1200/2200 Hz)
  -> HDLC: NRZI, flags, bit de-stuffing, CRC-16/X.25
  -> AX.25 frame (source, destination, digipeaters)
  -> APRS: position, status, and ":ADDRESSEE:text{id" messages
```

Pure Python standard library - no dependencies.

## Usage

Decode a recording:

```bash
python -m satsms.cli --input capture.wav
```

Capture from an RTL-SDR and decode (needs `rtl_fm` and a 145 MHz antenna):

```bash
python -m satsms.cli --live --seconds 120
```

Example output:

```
N0CALL-1>RS0ISS -> APRS
  MESSAGE to BLUE-2: Hello from the ISS! (id 42)
```

## Receiving the ISS

- Frequency: **145.825 MHz** FM (the ISS APRS digipeater; also 437.550 MHz in some regions).
- Use a V-dipole or any 2 m vertical; passes last ~10 minutes.
- Find passes: https://iss.aprs.fi/ or https://www.ariss.org.
- Record during a pass, then decode: `python -m satsms.cli --input pass.wav`.
- APRS messages queued to the ISS are relayed to the destination callsign;
  the `:ADDRESSEE:text{id` format is the "SMS-like" part.

## Hardware

- RTL-SDR dongle (~$30) + antenna, or any APRS-capable receiver with an audio output.
- On Windows, install the RTL-SDR driver (Zadig) and `rtl_fm`; on Linux/macOS,
  install `rtl-sdr`.

## Tests

```bash
python tests/test_roundtrip.py
```

Generates an APRS message, modulates it to AFSK, adds noise, demodulates and
decodes it back, and checks that corrupted frames are rejected by the CRC.
