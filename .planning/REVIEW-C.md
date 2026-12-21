# REVIEW-C: Wobblestack engine + relay (pre-v0.1)

Scope: `wobblestack-engine/**` (rules, stability, ai, protocol, session, transport, net) and `relay-server/**`,
checked against PRODUCT-PLAN §1.1–1.8 and TECH-PLAN §5. `app-wobblestack/**` is out of scope. No source files
were edited.

**How this was verified.**
- `scripts/verify.sh :wobblestack-engine:test :relay-server:test`: BUILD SUCCESSFUL. All 59 tests pass.
- Probe tests ran in a throw-away copy of the three modules at `/tmp/reviewC-probe` (outside the repo), through
  that copy's own `scripts/verify.sh`, so the flock was respected. The probe files are
  `wobblestack-engine/src/test/.../ProbeTest.kt`, `Probe2Test.kt` and `relay-server/src/test/.../RelayProbeTest.kt`.
  The copy's engine was patched for two experiments (a `weakenedExponent` knob, and an AI that cannot see the
  roll), so do **not** copy its `main/` back. The probes are worth porting into real tests.
- CONFIRMED = reproduced by a probe or by a test result, or follows directly from the code with no runtime
  dependence. PLAUSIBLE = follows from reading the code but was not reproduced.

Line numbers are per file, at commit `c9cb5fd`.

---

## BLOCKER

### B1. Place steadiness is applied live but never recorded or sent, so the live game, its replay and the peer disagree. CONFIRMED
- **Where:** `stability/TowerState.kt:38` (`Move.Place` has no steadiness), `:357` (`applyPlace(slot, steadiness, …)`),
  `:399` (`applyMove` replays `applyPlace(move.slot)` at the neutral 0.5). `rules/TowerGame.kt:103-110`
  (`place(slot, steadiness)` records `Move.Place(moveIndex, seat, slot)`). `session/OnlineSession.kt:137-163`
  (the local `place(slot, steadiness)` uses the caller's value) against `:294` (the remote side uses
  `g.placeResult(msg.slot)`, i.e. 0.5). `protocol/NetMessage.kt` `Place` and `MoveLog` carry no steadiness for
  a place.
- **What's wrong:** place risk is `base*(1.5-steadiness)*0.25`. The engine exposes a steadiness for the place on
  `TowerGame.place`, `riskOfPlace`, `OnlineSession.place` and `AiTurn` (the tests pass `turn.steadiness` into
  `applyPlace`), but only the pull's steadiness survives into the move log and the wire. Any place made at a
  steadiness other than 0.5 is decided by a different `p` on replay and on the peer. This breaks AC 1.8
  ("same seed and same move list give the same final state and hash").
- **Failure scenario (probe P1):** over 3000 Medium-driven games, with every place at steadiness 0.0 (what the
  hold-and-release widget gives when the player releases at the end of the bar),
  `TowerGame.fromMoves(seed, history)` differs from the live game in **188/3000 (6.3%)** of games. Example: seed
  55, the live game has collapsed with loser 1, and the replay of the same history is still standing. Online,
  the placer's `applyLocal` calls `finish(Collapsed)` from the live result and shows "you lost". The peer
  computes p at 0.5, sees no collapse, gets a hash mismatch and asks for sync. The `sync_state` it receives was
  built from the placer's `fromMoves` game, which is not collapsed, so the "heal" succeeds. The peer then waits
  forever for a move from a session that is already `OVER` and ignores every frame.
- **Fix (no protocol change):** the spec's steadiness widget belongs to the *Pull* button, so have the place reuse
  the pull's steadiness, which is already in the log and on the wire:
  ```kotlin
  // TowerState: new field heldSteadiness: Double (0.5 when nothing is held), carried by copyWith
  // applyPull, Ok branch:
  MoveResult.Ok(copyWith(levels = after.levels, heldBlock = blockId,
      heldSteadiness = steadiness.takeUnless { it.isNaN() }?.coerceIn(0.0, 1.0) ?: 0.5,
      phase = Phase.PLACE, moveIndex = mi + 1))
  fun placeRisk(slot: Int): Double  { … chance(base, heldSteadiness, place = true) }
  fun applyPlace(slot: Int, rollIndex: Int = moveIndex): MoveResult   // no steadiness parameter
  // stateHash(): h = MixHash.mix64(h, java.lang.Double.doubleToLongBits(heldSteadiness).toInt()) (both halves)
  ```
  Remove the steadiness parameter from `TowerGame.place/placeResult/riskOfPlace` and `OnlineSession.place`. The
  same change fixes a latent NaN hole: `NaN.coerceIn(0.0, 1.0)` is NaN, so `p` is NaN and `u < NaN` is always
  false, which makes the move un-collapsible. Add a property test: for 500 seeds with random pull steadiness,
  assert `fromMoves(seed, live.history).stateHash() == live.stateHash()`.

### B2. The relay has no frame-size limit and unbounded outboxes, so one client can OOM the public server. CONFIRMED
- **Where:** `relay-server/.../RelayModule.kt:22` (`install(WebSockets)` with defaults, `maxFrameSize = Long.MAX_VALUE`,
  no ping), `RelayState.kt:34` (`Channel<String>(Channel.UNLIMITED)` per client), `:116` (`peer.outbox.trySend(text)`).
- **What's wrong:** the server reads every text frame fully into a `String` whatever its size, and queues it without
  bound for the peer. A client that never reads its socket makes its own outbox grow too, because each
  unpaired frame gets a `NO_ROOM` reply. Connections, rooms and memory are all unbounded.
- **Failure scenario (probe R5):** a paired client sent one 32 MiB text frame, and the relay accepted and
  forwarded it intact (33,554,459 chars). A loop of 1 GB frames, or two clients that pair and stop reading
  while flooding, exhausts the heap, and every room on the instance drops.
- **Fix:**
  ```kotlin
  install(WebSockets) {
      maxFrameSize = 8 * 1024            // largest legit frame is sync_state: ~120 moves * ~60 B
      pingPeriod = 15.seconds
      timeout = 30.seconds               // also gives half-open sockets an eviction path (see M6)
  }
  class Client(val id: Long, val session: DefaultWebSocketServerSession) {
      val outbox = Channel<String>(capacity = 64)
  }
  private fun Client.offer(text: String) {
      if (outbox.trySend(text).isFailure) session.launch { session.close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "slow consumer")) }
  }
  ```
  Also cap connections per remote host (for example 8, keyed by `call.request.origin.remoteHost`) and the total
  number of rooms (for example 5,000; refuse `create_room` with `error SERVER_FULL` above it).

---

## MAJOR

### M1. The online session trusts the peer for game-ending and game-resetting frames. CONFIRMED
- **Where:** `session/OnlineSession.kt:370-371` (`onResign` uses `msg.seat`), `:238-253` (`onGameStart`
  accepted in any state and by the host too), `:348-368` (`onSyncState` accepted unsolicited, uses `msg.seed`,
  and replaces the whole log, including my own moves).
- **Failure scenarios (probes P5c–P5e):**
  - The guest sends `{"t":"resign","seat":0}`. The host goes to `OVER` with `Finished` and loses, even though it
    never resigned.
  - A `game_start` with seed 999 mid-game resets the host from moveIndex 2 to 0 and changes its seed. A losing
    player can wipe the game, and a duplicate `game_start` from a buggy rematch does the same.
  - An unsolicited `sync_state` that rewrites **seat 0's own moves** into a certain-collapse pull, with a new
    seed, is adopted. The host's game becomes `collapsed=true, loser=0`.
- **Fix:**
  ```kotlin
  private val peerSeat get() = 1 - mySeat
  private suspend fun onResign(msg: NetMessage.Resign) { if (state == State.IN_GAME) finish(GameEnd.Resigned(peerSeat)) }
  private suspend fun onGameStart(msg: NetMessage.GameStart) {
      if (isHost || state != State.WAITING_HOST) { rejectRemote("ILLEGAL_MOVE", "unexpected game_start"); return }
      …
  }
  private suspend fun onSyncState(msg: NetMessage.SyncState) {
      val g = game ?: return
      if (!syncRequested) return                                   // unsolicited
      if (msg.seed != g.state.seed) { markDesync("seed changed"); return }
      if (replay.size < moves.size || replay.subList(0, moves.size) != moves) { markDesync("peer rewrote history"); return }
      val rebuilt = TowerGame.fromMoves(g.state.seed, …)            // own seed, append-only
      …
  }
  ```
  Steadiness is self-reported, so a modified client can always claim 1.0. That is inherent to the design. Note it
  in the "Beta" copy and don't add ranking.

### M2. Sync healing only covers one case: a dropped *pull*. The other cases deadlock or end the game wrongly. CONFIRMED (a, b), PLAUSIBLE (c, d)
- **Where:** `OnlineSession.kt:255-305` (moves), `:318-336` (mismatch handling), `:348-368` (sync replay),
  `:225-226` (ping/pong carry no game position).
- **What's wrong and failure scenarios:**
  - **(a) A dropped final frame is never detected.** Sync starts only when the *next* move frame shows a mismatch.
    Probe P5a drops the host's `place`. The host thinks it is seat 1's turn, and the guest thinks it is seat 0's
    turn. Pings keep both sides "alive", so neither forfeits. The guest's `pull` returns `NOT_YOUR_TURN`, and
    the game hangs for ever. The same happens when the dropped frame is the collapsing move.
  - **(b) A collapse reached through `sync_state` never ends the game.** In probe P5d the rebuilt game is
    `collapsed=true`, but the session stays `IN_GAME` and emits only `MoveApplied`: no `Finished`, and the pumps
    keep running.
  - **(c)** Any move frame that arrives while a `sync_request` is in flight counts as a second mismatch, at
    `:319-321`. That gives an immediate `DESYNC` (the spec's "connection problem") where a wait would have
    healed it. This is likely after any real gap where more than one frame was lost.
  - **(d)** `onRemotePull` checks legality (`:258`) before `moveIndex` (`:267`). A receiver that is behind
    answers `ILLEGAL_MOVE` instead of syncing, and the sender has already applied the move locally.
- **Fix:**
  1. Add game position to the keep-alive. The fields are optional, so this stays wire-compatible because of
     `ignoreUnknownKeys`:
     `Ping(ts, moveIndex: Int = -1, stateHash: Long = 0)` / `Pong(…)`. On either one: if
     `peer.moveIndex > g.moveIndex`, call `requestSync`. If the indices are equal and the hashes differ, call
     `handleHashMismatch`.
  2. In `onSyncState`, after adopting: `if (rebuilt.state.collapsed) finish(GameEnd.Collapsed(rebuilt.state.loserSeat))`.
  3. Keep a `syncInFlight` flag. While it is set, drop `pull`/`place` frames (the coming `sync_state` already
     contains them, since frames are ordered). Clear it in `onSyncState`.
  4. Check `msg.moveIndex` first, then seat, then legality.
  Add tests that drop a `place` and that drop the collapsing move.

### M3. End-of-game plumbing is incomplete: no result, relay `peer_left` ignored, forfeit has no winner, rematch is impossible. CONFIRMED
- **Where:** `OnlineSession.kt:389-397` (`finish` discards its `GameEnd`), `:232-234` (`PeerLeft` from the relay falls
  into `else -> BAD_FRAME`), `:414-428` (forfeit), `:215` (every frame dropped after `OVER`), `:374-376`
  (`RematchOffered(-1)`, `accept` ignored), `:78` (`startAsHost` requires `IDLE`).
- **Failure scenarios:**
  - **P5b:** the relay's `peer_left` gives the UI `Error(BAD_FRAME, "unexpected message PeerLeft…")`, and the
    session stays `IN_GAME` until the 30 s forfeit.
  - **P5h:** forfeit emits `PeerLeft`, not `Finished`, with no loser, although the spec says "disconnect timeout
    is a loss". `pump()` is still active afterwards, because the transport is never closed.
  - **P5f:** after `OVER`, the peer's `rematch(true)` is dropped (no `RematchOffered`), and `startAsHost` throws
    "session already started". The spec's Rematch button (§1.3 step 9) cannot work online.
  - `SessionEvent.Finished(game)` cannot tell a resign from a collapse, and for a resign the game is not
    collapsed, so the result card has nothing to show.
- **Fix:**
  ```kotlin
  data class Finished(val game: TowerGame, val end: GameEnd, val winners: List<Int>) : SessionEvent()
  sealed class GameEnd { Collapsed(loser) ; Resigned(loser) ; Forfeit(loser) ; ConnectionProblem }
  // onMessage: is NetMessage.PeerLeft -> finish(GameEnd.Forfeit(peerSeat))   (or start a 30 s rejoin grace first)
  // forfeit watch: finish(GameEnd.Forfeit(peerSeat)); transport.close()
  // onMessage guard: in OVER, still handle Rematch, GameStart (guest), Ping/Pong
  private var myRematch = false; private var peerRematch = false
  suspend fun rematch(accept: Boolean) { myRematch = accept; send(Rematch(accept)); maybeRestart() }
  private suspend fun maybeRestart() { if (isHost && myRematch && peerRematch) { resetForNewGame(); startGame(newSeed, firstSeat = 1 - lastFirstSeat) } }
  private fun resetForNewGame() { moves.clear(); ended = false; syncRequested = false; myRematch = false; peerRematch = false; startForfeitWatch(); startPingLoop() }
  ```

### M4. `firstSeat` is ignored and `rulesVersion` is hard-coded and never checked, so a future tuning change silently desyncs. CONFIRMED
- **Where:** `OnlineSession.kt:84` (`rulesVersion = 1`), `:238-253` (`firstSeat` and `rulesVersion` are never read),
  `stability/TowerState.kt:446-462` (`fresh` always starts at seat 0), `:410-419` (`stateHash` has no seed or
  rules fingerprint).
- **Failure scenarios:**
  - **P5g:** `game_start` with `firstSeat=1` gives `currentSeat=0`. The host always moves first, which with the
    measured first-move edge (M10) means the host wins about 54%, and rematches cannot alternate.
  - v0.2 ships with retuned `RulesConfig` (see M10) and plays a v0.1 peer. Both build "the same" tower and the
    hashes match move after move, until the first roll `u` lands between the two versions' `p`. Then one side
    collapses, and after a sync the game ends `DESYNC`: a real result becomes "connection problem", with no hint
    to update the app.
- **Fix:** `TowerState.fresh(config, seatCount, seed, firstSeat = 0)` and
  `TowerGame.newGame(…, firstSeat)`. Pass `msg.firstSeat` through. Add
  `fun RulesConfig.fingerprint(): Int`, a `MixHash.hashParts` over every rule field (levels, slots, all risk
  constants, placeScale, maxRisk, thresholds, divisor). Send it as `rulesVersion`. If it differs, refuse with
  `Error("BAD_VERSION", "Your opponent has a different game version")`. Seed `stateHash()` with
  `hashParts(fingerprint, seed)`.

### M5. The Hard AI sees the real collapse roll, and that peek is its whole edge over Medium. CONFIRMED
- **Where:** `ai/TowerAi.kt:106-110` and `:112-114` (Hard runs `applyPull`/`applyPlace`, which roll
  `hash(seed, moveIndex)` for the real move, and `continue`s past any candidate whose roll collapses). Also
  `:90`, `:131` and `:145` (Medium and the place search do the same, with no effect measured for Medium).
- **What's wrong:** all pulls at one moveIndex share one roll `u`, so skipping the "would collapse" candidates
  amounts to filtering on `p < u`, i.e. the AI knows the future.
- **Evidence (probe P2 and the no-peek rerun):**

  | Hard self-play | expected pull collapses (Σp) | actual |
  |---|---|---|
  | as shipped | 448.0 | **348** (−22%, about 4.7σ) |
  | AI changed to probe without rolling | 354.2 | 347 |

  Seat-balanced win rates: Hard vs Medium falls from **0.600 to 0.517** without the peek. Hard vs Easy falls from
  about 0.715 to **0.666** over 500 games, just above the 0.65 AC with σ≈0.021, so the AC test would fail on some
  seed sets. Players will see a Hard AI that "never falls on a 30% pull".
- **Fix:** expose pure probes and use only them in the AI:
  ```kotlin
  fun previewPull(blockId: BlockId): TowerState = rawPull(blockId)       // no roll
  fun previewPlace(slot: Int): TowerState? = rawPlace(slot)?.copyWith(currentSeat = (currentSeat + 1) % seatCount)
  ```
  Give Hard real search value. One option scores `oppValue − 2*ownRisk` over the window and adds the
  opponent's place risk. Then retune `HARD_WINDOW_POINTS` until Hard vs Medium is at least 0.58. Add a no-peek
  test: two states with the same move list but different match seeds must give the same `TowerAi.turn(state,
  d, aiSeed)`.

### M6. Relay room lifecycle: ROOM_FULL is never sent, a host-less room crashes the joiner, and nothing is evicted. CONFIRMED
- **Where:** `RelayState.kt:100` (`room == null || room.isFull` → `NO_ROOM`), `:104-106` (`room.guest = client`
  then `room.host!!`), `:130` (a room is removed only when both members are gone), `RelayModule.kt:22` (no ping).
- **Failure scenarios (probes R1–R3):**
  - A third joiner gets `NO_ROOM`, not `ROOM_FULL`. That is an AC 1.8 failure, and `RelayTest.kt:96` accepts
    either code, so CI hides it.
  - A creates, B joins, A drops. Room `SZGN4` stays open with only B. Stranger C joins `SZGN4`:
    `room.guest = C` overwrites B, and then `room.host!!` throws `NullPointerException`. C's socket dies, and B
    is orphaned: its next frame gets `NO_ROOM "not in a room"`.
  - With no WebSocket ping, a phone that loses network leaves a half-open socket. Its room and client are never
    evicted, and its peer never gets `peer_left`. TECH-PLAN §5 requires "evicts idle rooms".
  - Frames sent before the guest joins are dropped with `NO_ROOM`. A host app that calls `startAsHost` on
    `room_created` (the natural place) loses `game_start`, and the guest waits for ever.
- **Fix:**
  ```kotlin
  val room = rooms[code] ?: return reply(client, "NO_ROOM", "no room $code")
  if (room.isFull) return reply(client, "ROOM_FULL", "room $code is full")
  if (room.host == null) return reply(client, "NO_ROOM", "host left")
  // onDisconnect: if the host leaves, remove the room and send peer_left to the guest (no host-less rooms in v0.1)
  // Room.lastActivity updated on every frame; a coroutine every 30 s removes rooms unpaired > 10 min or silent > 2 min,
  //   closing both sockets with CloseReason(GOING_AWAY, "idle") so each side gets a clean close.
  ```
  Plus the `pingPeriod` and `timeout` from B2. On the client, send `game_start` only after `room_joined`
  (see M12), or have the relay hold up to 4 frames for an unpaired host.

### M7. Room codes can be brute-forced at about 50,000 guesses/s per socket. CONFIRMED
- **Where:** `RelayState.kt:89-108` (no attempt limit), `:21`/`:30` (`Random.Default`, not cryptographic).
- **Failure scenario (probe R6):** one socket sent 20,000 `join_room` guesses and got 20,000 answers in 400 ms,
  with the connection still open. The space is 31^5 ≈ 28.6 M codes. With 100 rooms waiting for a guest, one
  socket hits a stranger's room about every 6 s and joins their game (a griefing hijack).
- **Fix:** add `var failedJoins = 0` to `Client` and close the socket after 5 misses. Add a per-remote-host token
  bucket (10 joins/min). Use `java.security.SecureRandom().asKotlinRandom()` for codes. Expire unjoined rooms
  after 10 min (M6). Six characters (887 M codes) would also be fine to read aloud.

### M8. `KtorWebSocketTransport`: send errors crash the caller, sends after close vanish, the reader coroutine leaks, and there is no reconnect. CONFIRMED by reading, crash path PLAUSIBLE
- **Where:** `net/KtorWebSocketTransport.kt:47` (`CoroutineScope(Dispatchers.Default).launch`, owned by nobody),
  `:61` (reader errors swallowed, so the channel closes with no cause), `:70` (`if (closed) return`: the send
  silently does nothing), `:76` (`incomingChannel.close(e)`), `:85` (`close()` only closes `outgoing`, without
  cancelling the reader or giving a close reason), `:35` (`lateinit session`: `send` before `connect` silently
  closes the transport).
- **Failure scenarios:**
  - `send()` fails mid-game and closes `incoming` with `e`. `OnlineSession.pump()`'s `collect` then rethrows `e`
    after emitting `PeerLeft`. In a `viewModelScope.launch { session.pump() }` with no handler, the app crashes.
  - After the socket drops, `pull()` applies the move locally and `send` returns normally, so the player sees
    their move while the peer never receives it.
  - Android backgrounding kills the socket. There is no reconnect or rejoin (the spec's `sync_request` "or
    rejoin"), so the manual AC "app survives backgrounding mid-game" fails online.
- **Fix:** take a `parentScope: CoroutineScope` and run the reader in `scope.launch` under a `SupervisorJob`
  child. Expose `val connection: StateFlow<ConnectionState>` (Connecting/Open/Closed(cause)). Make `send` throw
  `TransportClosedException` when closed. Close `incomingChannel` without a cause, and report the cause through
  `connection`. Have `close()` call `session.close(CloseReason(CloseReason.Codes.NORMAL, "bye")); job.cancel()`.
  Wrap the collect in `OnlineSession.pump()` in `try/catch (e: Exception)` and turn it into a `PeerLeft`.
  Document that the injected `HttpClient` must set `install(WebSockets) { maxFrameSize = 64 * 1024 }`, so that a
  hostile peer cannot push 32 MiB frames to the phone (R5). Reconnect can be v0.2, but it needs a rejoin token in
  `room_created`/`room_joined`, so reserve the field now.

### M9. `OnlineSession` has no thread confinement. PLAUSIBLE
- **Where:** `OnlineSession.kt:52-71` (plain `var`s and an `ArrayList` `moves`). These are mutated by `pump()`, by
  the ping and forfeit jobs in the injected `scope` (`:399-428`), and by UI calls to `pull`/`place`/`resign`.
- **Failure scenario:** the ViewModel runs `pump()` on `Dispatchers.IO` (a common reflex for network code) and
  calls `pull()` from Main. `onSyncRequest` maps `moves` (`:339`) while `applyLocal` appends to it (`:204`),
  which throws `ConcurrentModificationException`, and `game`/`state` reads are racy. `E2ETest` already does this:
  the pumps run on `Dispatchers.Default` (`E2ETest.kt:63-64`) while `pull` runs on the `runBlocking` thread.
- **Fix:** add a `Mutex` around `onMessage`, `pull`, `place`, `resign` and the forfeit check, or require and
  document a single-threaded dispatcher (`limitedParallelism(1)`). Expose state as
  `val snapshot: StateFlow<SessionSnapshot>` (game, mySeat, state, step) instead of mutable getters.

### M10. Balance: the game is a luck-driven timer with a first-mover edge and a parity-decided forced ending. CONFIRMED (measured)
- **Where:** `rules/RulesConfig.kt:20-23`, `stability/TowerState.kt:219-229`, `TowerAiTest.kt:90-98`,
  `:128-136`.
- **Measurements (1000 Medium-vs-Medium games, default config; other rows are seat-balanced):**

  | config | median | p10 | p90 | games ending in ≤4 turns | seat-0 win | ended by a forced certain pull | M vs E | H vs M |
  |---|---|---|---|---|---|---|---|---|
  | default | 13 | 5 | 25 | 9.3% | **0.542** | 9.2% | 0.648 | 0.600 (0.517 without the peek) |
  | spec numbers (0.02/0.45/0.012) | 8 | 3 | 17 | – | 0.487 | – | 0.66 | – |
  | D: weakened 0.004, above 0.003 | 15 | 5 | 26 | – | 0.569 | 15.1% | 0.618 | 0.603 |
  | E: base .006, margin .10, weakened .004, above .002 | 15 | 5 | 26 | – | 0.572 | 16.5% | 0.605 | 0.590 |
  | **G: base .003, weakened .0005 × w², above .002** | **15** | **7** | **23** | **3.9%** | **0.509** | **3.4%** | 0.620 | 0.583 |

- **What this means:**
  1. **Choice barely matters.** On a fresh tower a middle pull costs about 0.013 and an edge pull about 0.080,
     because the edge pull sets m to 0.33. A Medium game is 10 middle pulls out of 10 (probe P3b). The "middle
     vs edge" tension promised in §1.2 does not exist until the middles run out. Risk then climbs by roughly
     `0.005 × weakenedLevels` per turn whatever anyone does.
  2. **Swingy:** about 9% of games end within 4 turns, i.e. 2 turns each.
  3. **Wall at turn 26:** greedy middle pulling leaves only `{0,2}` levels, so by about turn 26 every legal pull
     is a certain collapse and turn parity picks the loser. Constant-only retunes (D/E/F) lengthen the game by
     pushing more games into this wall, which *raises* the seat-0 bias to about 0.57.
  4. The reported median of 12 sits on the floor of the 12–30 band only because of the test's seeding. I get 13
     with another seed scheme.
- **Recommendation:**
  - Make the weakened term convex. That needs one new `RulesConfig` field and a one-line formula change, so
    amend §1.2.4:
    `weakenedExponent = 2.0`, `weakenedRisk = 0.0005`, `baseRisk = 0.003`, `abovePulledRisk = 0.002`, the rest
    unchanged.
    In `pullRisk`/`placeRisk`: `config.weakenedRisk * Math.pow(after.weakenedLevels().toDouble(), config.weakenedExponent)`.
  - Why convex works: the early game becomes nearly safe (fewer 2-turn games), risk ramps hard after about 10
    weakened levels, most games end before the parity wall, and the seat-0 bias goes away (0.509).
  - Alternate `firstSeat` between rematches (needs M4) and in pass-and-play, so any remaining first-move edge
    cancels over a series.
  - This does not create the edge-vs-middle tension. Variant "I" (G plus marginRisk 0.08) gave the same
    numbers. That is a rules-design question: for example, count an edge-pulled level as half-weakened, or have
    a middle pull also reduce the margin. Raise it with product before v0.2.
  - Extend the balance test (see M11): seat-balanced pairs, an assert that the seat-0 win rate is in
    [0.46, 0.54], games ending in ≤4 turns < 5%, and Hard vs Medium ≥ 0.58 once M5 is fixed.

### M11. Tests that pass without testing their claim, or that hide the bugs above. CONFIRMED
| Test | Problem | Fix |
|---|---|---|
| `RelayTest.kt:96` `thirdClientGetsRoomFull` | Accepts `NO_ROOM`, which hides M6. | Assert `"ROOM_FULL"` only. |
| `TowerAiTest.kt:50-62` `aiNeverPicksCertainCollapse…` | Runs only on fresh towers, where no pull is certain. Vacuous. | Build states with `{0,2}` and `{1}` levels (pull L*n*S1, then try S0), plus a state where *all but one* pull is certain. |
| `TowerAiTest.kt:76-98`, `:128-136` | The stronger AI is always seat 0 (worth about +4%). The place uses `turn.steadiness`, which hides B1. The Hard result is inflated by M5. | Seat-balanced pairs; pull-only steadiness; no-peek test. |
| `OnlineSessionTest.kt:100` `illegalMoveYieldsError…` | Both "illegal" moves are rejected locally before sending. The receive-side paths `onRemotePull`/`onRemotePlace` are never exercised. | `pair.bob.send(NetMessage.Pull(moveIndex = 0, seat = 0, blockId = 53, …))`, then assert the host's hash is unchanged and an `Error(ILLEGAL_MOVE)` arrives on `pair.bob.incoming`. |
| `OnlineSessionTest.kt:128` `droppedFrameHealed…` | Drops only a pull, the one healable case (M2a). | Also drop a `place` and the collapsing move. |
| `OnlineSessionTest.kt:147` `thirtySecondsOfSilence…` | Checks only that some `PeerLeft` exists. No loser. No check that a *live* peer's pings prevent a forfeit: the pings use `delay`, the forfeit uses `FakeTimeSource`, and the test never shows they agree. | Assert `Finished(end = Forfeit(peerSeat))`; add a test where pings flow and the clock advances 60 s with no forfeit (use `runTest` with a `TimeSource` bound to `testScheduler.currentTime`). |
| `OnlineSessionTest.kt:170` `resignEndsGame` | Only the resigner's own state is checked. | Assert the peer gets `Finished(Resigned(1))`, and that a forged `resign(seat=0)` from the guest is ignored (M1). |
| `E2ETest.kt:79-84` | The scripted pull `BlockId((mi/2)%8, 1)` can be illegal, so the loop `break`s on `Rejected` and compares two unfinished games. It passes whether or not a game was played, and relies on `delay(30)` for ordering. | Pick `legalPulls()` with the lowest risk, await `MoveApplied` on the peer instead of sleeping, and `assertTrue(ga.state.collapsed)`. |
| `PassAndPlayTest.kt:83,93` | `assertEquals(pulled.loserSeat, game.currentSeat)` restates the implementation, and the winners come from a hand-built `GameResult`. | Track the mover independently (`i % seats`) and assert `game.winners(game.result()!!)`. |
| `TowerGameTest.kt` `sameSeedSameMoves…` | Fixed 0.5 steadiness for every move, which misses B1. | The property test from B1. |

### M12. The API is hard to drive from a ViewModel. CONFIRMED
- **Where and what:**
  - `TowerGame.kt:90-110`: `pull`/`place` silently return `this` when rejected. `pullResult`/`placeResult`
    return a `MoveResult` whose state is a `TowerState` with no history, so a VM must call both and roll twice.
  - `TowerGame.kt:124` / `:43`: `resign()` returns a `GameResult` but records nothing. After a resign,
    `isOver=false` and `result()=null` (probe P5j). `isOver` also disagrees with `result()` on `NoLegalMoves`,
    because the `history.isEmpty() &&` term makes `isOver` true only before the first move.
  - The facade lacks `phase`, `heldBlock`, `placeLevel` (needed for ghost placement poses) and `isLegalPull`.
    `riskOfPull` (`:65`) returns a real probability, usually SAFE, for illegal blocks such as the top level, so a
    risk tint would paint unpullable blocks green.
  - `OnlineSession`: `pull()` still works after your own resignation (probe P5i). Names are hard-coded
    `"player0"/"player1"` (`:91`, `:244`), and `RoomJoined.peerName` is never used. There is no lobby helper, so
    the app must speak `hello/create_room/join_room` on the raw transport, must not let that collection race
    the pump (one `receiveAsFlow`, where concurrent collectors split frames), and must call `startAsHost` only
    after `room_joined` (M6).
- **Fix:**
  ```kotlin
  data class Step(val game: TowerGame, val result: MoveResult)
  fun tryPull(id: BlockId, steadiness: Double): Step; fun tryPlace(slot: Int): Step
  val phase: TowerState.Phase; val heldBlock: BlockId?; val placeLevel: Int
  fun isLegalPull(id: BlockId): Boolean
  fun riskOfPull(id: BlockId, steadiness: Double): RiskInfo?          // null when illegal
  fun placePose(slot: Int, scale: Float = 1f): Pose3 = blockPose(BlockId(placeLevel, slot), scale)
  fun resigned(seat: Int): TowerGame                                   // records GameResult.Resigned; result() returns it
  val isOver get() = result() != null
  // session: class RelayLobby(transport) { suspend fun host(name): String; suspend fun join(code, name): Int /*seat*/; suspend fun awaitPeer(): String }
  // OnlineSession: reject pull/place unless state == IN_GAME; take players from the lobby
  ```

---

## MINOR

- **m1. `TowerState.levels` is a public mutable `IntArray`** (`TowerState.kt:54`). Probe P6: `game.state.levels[0] = 0`
  changes the hash and makes `certainFailure()=0` on an "immutable" game, and states share arrays.
  CONFIRMED. *Fix:* make it a `private val masks: IntArray` with `fun levelMask(i): Int` and
  `val levelCount`.
- **m2. Easy and Medium randomness ignores the state** (`TowerAi.kt:58`, `:86`). If the VM passes the match seed
  each turn, the 20% "riskiest of 3" branch is fixed for the whole match: always on in 19.5% of matches and never
  in the other 80.5% (probe P7). Medium's noise is keyed only by block index. CONFIRMED. *Fix:* inside `turn()`,
  `val s = MixHash.hashParts(seed, state.moveIndex.toLong(), state.stateHash())` and use `s` for every draw.
- **m3. Forfeit uses wall-clock time** (`core-logic/.../TimeSource.kt:8`, `currentTimeMillis`). An NTP or
  user clock change gives a spurious forfeit or none. PLAUSIBLE. *Fix:* use a
  `MonotonicTimeSource` (`System.nanoTime()/1_000_000`, or `SystemClock.elapsedRealtime()` on Android) for
  sessions.
- **m4. The relay forwards relay-only types from clients** (`RelayState.kt:109-117`). A peer can forge
  `peer_left`, `room_joined` or `room_created` to the other side. CONFIRMED by reading. *Fix:* in `else`, drop
  `t in setOf("room_created","room_joined","peer_left","hello_ack")`.
- **m5. No version check at `hello`, and `hello_ack` is not a protocol type** (`RelayState.kt:72-75`). The
  spec says to refuse a version mismatch at `hello` with a readable message, but the relay never reads `v`. The
  client skips `hello_ack` as `BAD_TYPE`. CONFIRMED. *Fix:* parse `v`; if it is not 1, reply
  `error BAD_VERSION "Update the app"` and close. Either add `HelloAck` to `NetMessage` or stop sending it.
- **m6. `TowerGame.fromMoves` keeps the full input list as `history` even when the replay stopped at a rejected
  move** (`TowerGame.kt:159-166`). `history` then disagrees with `state`, and `OnlineSession.applyLocal` and
  `onSyncState` both depend on it. CONFIRMED by reading. *Fix:* return the applied prefix, and expose the
  failure: `fromMoves(...): Pair<TowerGame, MoveResult?>`.
- **m7. `TowerAi.turn` accepts a state in the PLACE phase** and returns a pull (`TowerAi.kt:34-37`). *Fix:*
  `require(state.phase == PULL && !state.collapsed)`.
- **m8. Pings start before pairing** (`OnlineSession.kt:399-412`). Every 10 s the relay answers `NO_ROOM`, which
  becomes an `Error` event in the UI. *Fix:* start the ping and forfeit jobs in `startAsHost` and `onGameStart`,
  not in `pump()`.
- **m9. `RelayState.newClient` does `nextId++` outside the mutex** (`RelayState.kt:56`), so ids can repeat. One
  global `Mutex` serialises every frame on the server. That is fine at hobby scale, but make the id an
  `AtomicLong` and lock per room if it grows.

---

## Checked and correct
- **Rules (§1.1):** pull-then-place by one seat, with the turn passing only after the place; legal pull strictly
  below the highest complete level; place on a free top slot, or on a new level (the array grows) when the top
  is full; orientation alternates by level parity in the poses and in the centre-of-mass rule.
- **Collapse (§1.2):** collapse is checked after both steps; the 2–4-seat winners are right.
- **Stability model (§1.2):** the structural rule (the 5 allowed masks; `and`/`!=` precedence checked), the
  centre-of-mass rule with same-orientation offsets over the count of all blocks above, and the margin (fresh
  tower 1.0; middle-only level 0.333, probe P3b). The wobble formula has the spec's structure: clamp to 0.95,
  ×(1.5−s), place ×0.25 with levelsAbovePulled = 0. The constants differ from §1.2's numbers. That is allowed,
  and justified: the spec numbers give a median of 8.
- **Roll:** `hash(seed, moveIndex)`, with a separate salt for the place and no shared RNG.
- **Determinism:** fixed-order IEEE double arithmetic with no `Math.fma`, no map iteration in the engine, and
  seat order fixed (host = 0). Pull steadiness round-trips exactly through kotlinx JSON (shortest repr), and NaN
  is rejected by the default `Json`. `stateHash` covers every level, including the count, plus phase, seat,
  moveIndex, held block and collapsed. The gaps (seed and rules fingerprint, held steadiness) are in M4 and B1.
- **Protocol:** every message round-trips; unknown `t`, wrong or missing `v`, and malformed JSON map to
  `ProtocolException` with the right codes.

---

## Summary

**2 BLOCKER, 12 MAJOR, 9 MINOR.** The rules and stability model match the spec, and lockstep is deterministic
*if* every input is on the wire. It isn't: place steadiness is applied live but never logged or sent (B1). The
online layer handles the happy path and the one healing case its test covers. It trusts the peer for resign,
`game_start` and `sync_state`, cannot finish or rematch cleanly, and deadlocks on a dropped final frame. The
relay is not yet safe to expose publicly.

**Top 5 must-fix:**
1. **B1:** derive the place steadiness from the pull, and add the replay property test.
2. **B2 + M6:** frame size, ping/timeout and bounded outboxes on the relay; `ROOM_FULL`; no host-less rooms; idle
   eviction.
3. **M1:** ignore `Resign.seat`, accept `game_start` only while waiting, accept `sync_state` only when requested,
   append-only and with your own seed.
4. **M3 + M2(b):** a `Finished` event that carries `GameEnd` and winners, handling of `peer_left`, a forfeit with a
   loser, a working rematch, and a finish after a sync replay ends in collapse.
5. **M5:** stop the AI from reading the roll. Without the peek, Hard is no better than Medium (0.517) and barely
   passes the 65% AC against Easy (0.666), so retune it together with the balance fix in M10.
