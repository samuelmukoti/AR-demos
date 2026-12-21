# REVIEW-FINAL: v0.1 release-blocker pass

Scope: things that would make a user's first session fail (crash, a main flow that can't be finished, an Aura dead end).
I only read code. No source was edited and no build was run. `MatchControllerTest` results already on disk show 6/6 passing.

## Verdict

**No BLOCKERs found.** I found nothing that crashes on launch, nothing that stops a main flow, and no Aura dead end in any of the five apps.
The items below are SHOULD-FIX, ranked. W1-W4 and H1 are small enough to apply today.

## Earlier BLOCKERs (spot-checked, all fixed)

- A-B1: the XR pad is parented to `activitySpace` (XrStage.kt:300).
- A-B2: the pad effect is keyed on `(session, resetRequests)` only, and entities are re-created when `isDisposed`.
- A-B3: NETWORK is now low-is-bad (Dashboard.kt:96).
- A-B4: tests use `autoStart = false`.
- A-B5: the Orbit Dash pick uses `modelKey`.
- B-B5: layout file names are sanitised (RoomcraftViewModel.kt:296).
- C-B1: place reuses `heldSteadiness`.
- C-B2: the relay has `maxFrameSize` and bounded outboxes.

## Ranked findings

### W1. SHOULD-FIX, CONFIRMED: Wobblestack: a move animation still running survives Restart/Rematch and overwrites the new match
- **Where:** `app-wobblestack/.../game/MatchController.kt:168` and `:175`. These `scope.launch { doPull/doPlace }` calls are not tracked. `start()` (`:113`) and `startWith()` (`:127`) cancel only `aiJob`.
- **Scenario:**
  1. A human pull topples the tower. That starts a 1.95 s topple coroutine.
  2. During it, the user taps Menu > Restart, or Restart on the Aura HUD, or Back and then quickly starts a new game.
  3. The old coroutine resumes. It writes the old `step.game` into the new match and shows the previous match's "Tower down!" card.
  4. The same happens within 480/520 ms of a normal pull or place: the new tower is replaced by the old one.
- **Fix:**
  ```kotlin
  private var turnJob: Job? = null
  // pullSelected():
  turnJob = scope.launch { doPull(block, steadiness, local = true) }
  // place():
  turnJob = scope.launch { doPlace(slot, local = true) }
  // first line of start() and startWith(), next to aiJob?.cancel():
  turnJob?.cancel()
  ```

### W2. SHOULD-FIX, PLAUSIBLE: Wobblestack online: an exception in the lobby collector or event collector kills the app
- **Where:** `app-wobblestack/.../game/OnlineLink.kt:124` and `:122`. Both run on `viewModelScope` with no handler.
  - `onLobby` → `s.startAsHost(...)` (`:142`) has a `require(state == IDLE || OVER)` and an unguarded `transport.send` (OnlineSession.kt:115).
  - `send` throws `TransportClosedException` if the socket drops at the moment `room_joined` arrives. The `require` throws if a second `room_joined` is handled before the pump has processed the earlier `peer_left`.
- **Scenario:** the host's Wi-Fi blips just as the guest joins, and the process crashes. This is rare, but it is the one network error path that is not caught.
- **Fix:** wrap both collectors.
  ```kotlin
  jobs += scope.launch { s.sessionEvents.collect { runCatching { onEvent(it) }.onFailure { e -> if (e is CancellationException) throw e } } }
  jobs += scope.launch {
      t.incoming.collect { msg ->
          try { onLobby(msg) } catch (e: CancellationException) { throw e }
          catch (e: Exception) { _status.value = OnlineStatus.Failed("Could not start the game (${e.message ?: "error"})") }
          fwd.sink.send(msg)
      }
      ...
  ```
  Import `kotlinx.coroutines.CancellationException`.

### W3. SHOULD-FIX, CONFIRMED: Wobblestack online: cancelling a connect shows a false "Could not reach the relay" error
- **Where:** `OnlineLink.kt:112`. `catch (e: Exception)` also catches the `CancellationException` that `close()` triggers.
- **Scenario:**
  1. The user taps Create room twice, or Back, while connecting.
  2. The cancelled job writes `Failed("Could not reach the relay ... (StandaloneCoroutine was cancelled)")` after `close()` has set `Idle`.
  3. The user sees a red error on the next visit, or for a moment before `WaitingForGuest`.
- **Fix:**
  ```kotlin
  } catch (e: CancellationException) { throw e
  } catch (e: Exception) { _status.value = OnlineStatus.Failed(...) ; return@launch }
  ```
- **Same file, cosmetic:** `join()` sets `Joining` and then `open()` → `close()` resets it to `Idle`, so `Joining` never shows. Move `_status.value = OnlineStatus.Joining(c)` into `open()` after `close()`, for example by passing it as a parameter.

### W4. SHOULD-FIX, CONFIRMED: Wobblestack: system Back from Play Online leaves the room open
- **Where:** `app-wobblestack/.../MainActivity.kt:34`. Only the on-screen back arrow calls `online.close()` (Menus.kt:233).
- **Scenario:**
  1. The host creates a room, then presses system Back.
  2. A friend joins later. The session starts and `startWith` silently replaces the match.
  3. Reopening Play Online jumps straight into that game. If the host meanwhile starts a solo game, the friend gets "left the game".
- **Fix:**
  ```kotlin
  BackHandler(enabled = screen != Screen.HOME) {
      when (screen) {
          Screen.GAME -> vm.quitToMenu()
          Screen.ONLINE_SETUP -> { vm.online.close(); vm.go(Screen.HOME) }
          else -> vm.go(Screen.HOME)
      }
  }
  ```

### H1. SHOULD-FIX, CONFIRMED: Hub: a demo stays "Not installed" after the user installs it via "Get it"
- **Where:** `app-launcher/.../LauncherScreen.kt:126`. `remember { DemoLauncher.isInstalled(...) }` is computed once per composition.
- **Scenario:** the user opens the Hub first, taps "Get it", installs the APK and returns. The card still says "Not installed" and there is no Open button until the Hub is killed and reopened.
- **Fix:** use `lifecycle-runtime-compose` 2.11, which is already an `api` dependency of core-xr.
  ```kotlin
  var installed by remember { mutableStateOf(DemoLauncher.isInstalled(context, demo.packageName)) }
  androidx.lifecycle.compose.LifecycleResumeEffect(demo.packageName) {
      installed = DemoLauncher.isInstalled(context, demo.packageName)
      onPauseOrDispose { }
  }
  ```

### H2. SHOULD-FIX, PLAUSIBLE: Hub: "Get it" crashes on a device with no browser
- **Where:** `app-launcher/.../DemoLauncher.kt:41`. `startActivity(ACTION_VIEW)` is not guarded, so a missing browser throws `ActivityNotFoundException`. `launch()` at `:28` has the same pattern.
- **Fix:** `runCatching { context.startActivity(intent) }`. In `launch()`, return `runCatching { context.startActivity(intent) }.isSuccess`.

### R1. SHOULD-FIX, PLAUSIBLE (not verified on device): Roomcraft on Aura: Save and Open dialogs may not appear in Full Space
- **Where:** `app-designstudio/.../ui/RoomcraftXRScreen.kt:148-168`. These are plain `androidx.compose.ui.window.Dialog` (TopBar.kt:145, :198), composed outside any `SpatialPanel` while `Subspace` has disabled the main panel.
- **Scenario:** on Aura the user taps Save or Open and nothing visible happens. Place, select and move are not affected.
- **Fix:** in TopBar.kt, use `androidx.xr.compose.spatial.SpatialDialog(onDismissRequest = onDismiss) { ... }` instead of `Dialog`. It falls back to a normal `Dialog` on phones.

## Per app

- **Wobblestack:** no BLOCKER. I traced these flows end to end:
  - **Solo:** select → hold-to-pull → place → AI turn (`aiJob`; `legal.first()` only on a non-empty list) → topple → result → rematch, with seats alternating.
  - **Pass-and-play:** hand-over at the start and after every place.
  - **Online:** lobby → `room_joined` → `startAsHost`/`join` → `Started` → `startWith` → navigation. Peer moves go through `applyRemote`. Own echoes are filtered. Collapse, resign, forfeit and desync each lead to a result. Rematch is handshaken by the host.

  Other checks:
  - `AndroidViewModel` gets the Application through `by viewModels()`.
  - The manifest has INTERNET, cleartext, CAMERA and SCENE_UNDERSTANDING.
  - The panel and orbiter are inside `Subspace`/`SpatialPanel` only when `isSpatial()`.
  - On Aura in Home Space the app falls back to Preview.
  - The Aura HUD has Restart, Resign, Menu, Flat view and Home Space.
  - `NoLegalMoves` (game over with no result card) is unreachable in practice, because a 1-block level pull is a certain collapse.
- **Roomcraft:** no BLOCKER. R1 only.
- **Spotlight:** no BLOCKER. Carousel → `selectProduct` → viewer → bag/compare works. Back works. The XR viewer uses `SpatialLayout` and an orbiter inside the panel.
- **Orbit Dash:** no BLOCKER. Live ticker panels work. On Aura, Home Space shows a 2D dashboard plus "Enter the spatial wall". The XR orbiter has a Home Space button. The layout editor, which can hide Overview, is phone-only.
- **Hub:** no BLOCKER. The `<queries>` list all four packages. H1 and H2 only.
- **core-xr:** no new lifecycle issues. The SceneView nodes are keyed per model and part. The XR pad and entities are disposed with the session.
