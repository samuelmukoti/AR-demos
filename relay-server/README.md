# relay-server

The Wobblestack online relay: one small JVM process that pairs two WebSocket clients by
room code and forwards their game frames byte-for-byte. It has no database, no accounts and
no game logic — the devices run the identical engine and exchange only inputs.

## Run it

```bash
scripts/verify.sh :relay-server:run          # listens on :8080
PORT=9000 scripts/verify.sh :relay-server:run  # or pick a port
```

`main()` reads the `PORT` environment variable (default 8080) and serves CIO WebSocket on
`/v1`. No Docker, no assets, no config file.

## Test it

```bash
scripts/verify.sh :relay-server:test
```

The tests use Ktor's `testApplication` (a real in-JVM WebSocket server) and cover pairing,
`ROOM_FULL`, `NO_ROOM`, byte-for-byte forwarding, and `peer_left` on disconnect.

## Protocol

Clients speak the Wobblestack wire protocol (see `wobblestack-engine` `protocol` package):
every frame is one JSON object with `"v":1` and `"t"`. The relay itself only interprets
`hello`, `create_room` and `join_room`; every other frame is opaque game traffic that is
forwarded unmodified to the paired peer.

Room codes are 5 characters from `ABCDEFGHJKMNPQRSTUVWXYZ23456789` (no 0/O/1/I), so they
can be read aloud over voice chat.

## Notes

- One room holds exactly two clients; a third join gets `ROOM_FULL`, an unknown code gets
  `NO_ROOM`.
- When either client disconnects, the other receives `peer_left`.
- Rooms are evicted when both members leave; the process keeps no state between runs.