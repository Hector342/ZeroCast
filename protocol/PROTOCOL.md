# ZeroCast protocol v1 (draft)

Datagram header, big-endian, 16 bytes:
- magic: 4 bytes, ASCII `ZCST`
- version: uint8, currently 1
- channel: uint8 (1 video, 2 audio, 3 control)
- flags: uint16, reserved
- frame_id: uint32
- fragment_index: uint16
- fragment_count: uint16
- remaining bytes: payload

Video starts with H.264/AVC Annex-B access units. Target fragment payload <=1200 bytes.
Incomplete frames expire quickly; stale video is dropped instead of queued. SPS/PPS must be sent
at session start and after encoder format changes.

Audio channel 2 is reserved. Planned codec: Opus, 48 kHz stereo, with timestamps in protocol v2.
Adaptive feedback will report loss, receive rate, decode time and queue depth.
