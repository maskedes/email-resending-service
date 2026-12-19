"""Satellite SMS - receive-only APRS/AX.25 text messages from the ISS.

The International Space Station runs an APRS digipeater on 145.825 MHz that
relays short text messages ("SMS-like") between amateur radio stations.
This package demodulates Bell 202 AFSK audio (from an RTL-SDR or a WAV
recording) and decodes the AX.25/APRS message payloads.

Transmit is intentionally not implemented: transmitting on amateur bands
requires a licence.
"""

__version__ = "0.1.0"
