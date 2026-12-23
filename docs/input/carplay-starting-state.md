# CarPlay STARTING-state investigation

## Result and scope

The shared startup-mode buffer issue applies to the retained
**MHI2Q_US_AUG22_P5145 / MU1316** software. It is not specific to native wireless:
the stock DSI path used with the external M2 Pro adapter reaches the same code.

The owner approved a full gate adaptation after reviewing its broader
arbitration scope. The candidate imports Luka's `CarPlayStartModeGate`
from `ac6817a38d68e34a8e8d38f08e84f2a08644af89`, repairs its deferred-release
handling described below, and adapts its controller boundary
to this project's existing owners. This is not a sleep, a periodic `showUI`, a
USB reset, or a new cluster-context controller.

This is **not a confirmed diagnosis of the M2 Pro cluster-only freeze**. That
report left main-screen CarPlay and audio working. The upstream buffer defect
can instead leave initial main-screen ownership wrong for a whole session.
Both can depend on startup ordering, but that does not make them the same fault.

## Evidence from the exact software

The retained stock `dio_manager` SHA-256 is
`e9862680d76ca2e6bb2eed067658f2ca8fa9b71b5446322384b76c9735c0e794`.
No proprietary binary or disassembly is included in this repository.

| Evidence | Observation | Limit |
| --- | --- | --- |
| Exact ARM disassembly | The mode-request path at `0x169ed0..0x169ed8` and startup path at `0x16a810..0x16a820` pass the same manager-relative `+0x244` address to helper `0x168434`. That helper clears 44 bytes at `0x168448..0x168454`; its PLT target resolves to `memset`. | Static binary evidence, not execution of the HU. |
| Exact stock Java | `CarPlayDSIManager.requestConstraintsChange` forwards the resource/app request immediately. A screen release can be followed by `requestUI(0)`. `CarplayDSILifecycleController` has no STARTING fence at this boundary. | The actual Java call chain is verified; phone timing is not. |
| Stock-only negative control | A reverse-camera release after startup overwrites the modeled initial screen/audio snapshot; an app-only request clears the modeled resources. | The receiver buffer is a host model grounded in the disassembly, not an ARM emulator. |
| Previous local controller | Running the same probe with the previous patch JAR first on the classpath reproduces the forwarding gap. | This establishes local exposure, not an observed failure in this car. |
| Unchanged upstream gate | A host probe withholds modes/UI during STARTING and flushes surviving intent only after activation. A separate probe confirms bind ordering waits for an in-flight writer even after reset/interruption. | The latter is a synchronous ordering contract, not proof of an OEM deadlock. |

Private evidence is retained in `carplay-build-inputs\build-logs`:
`dec22-starting-stock-manager.log`, `dec22-starting-stock-buffer.log`,
`dec22-starting-stock-callers.log`, `dec22-starting-stock-java-probe.log`
and `dec22-starting-gate-scope.log`.

## Why a delay or last-request cache is not equivalent

Screen and audio TAKE/UNTAKE intent is distinct from temporary BORROW holds.
Parking, native calls and paused/muted audio can overlap. A last-request-only
cache can release one owner's hold when another owner is still active.

The upstream gate therefore keeps IDLE, STARTING, FLUSHING and ACTIVE states,
separate resource/app snapshots, hold sources, device identity, binding epochs
and request ordering. It rechecks live state while flushing and after deferred
releases. Stop, failed start, deinit, device replacement and service replacement
invalidate the appropriate pending work. A successful bind does not revive a
superseded start.

DSI calls remain synchronous. Bind/start serialization can wait until an
in-flight stock call returns; reset invalidates pending work but does not cancel
an already executing OEM call. We do not add an arbitrary timeout that would
let a replacement DSI binding overtake that call. This remains an important
parked-vehicle observation, not a guarantee against every stalled OEM service.

## Local adaptation

- Keep the full gate state machine. The upstream base blob is
  `e9d788b85f4b5407eb5a0f41aa8719fb80d299e6`; the local release correction
  is an explicit source delta, not an unchanged import.
- Use the existing stock TerminalMode dispatcher, state handler and device
  callbacks. Only the main-screen/audio resource boundary changes; Java's
  `ClusterStateController` remains the sole cluster-context writer.
- Preserve local touchpad and VC wheel handling, native navigation-state
  filtering, Java/DSI call-state ownership and stock emergency/service actions.
- Route the existing diagnostic `requestUI(0)` through the gate. Tests use this
  real local caller instead of importing upstream's configurable console keys.
- Preserve numeric dialing through the existing phone worker. Each explicit
  dial sends its `tel:` URL once and cancels pending generic UI. Do not park
  that same URL for another send when the screen changes owner.
  Do not add another phone action registration or silently switch Audi menus.
- Preserve stock incoming audio-type reports and existing release policy.
  Upstream's separate persistent media-focus/mute suppression is not a
  prerequisite for the state machine and is not imported.

The exact stock Online POI callback publishes call-ended before clearing its
live audio restriction. A host reproduction ended the call during FLUSHING:
the upstream gate dropped the blocked UNBORROW, then had no release left to
send when the restriction cleared. The correction retains that release beside
any pending permanent return, on the same writer. It rechecks live state, holds,
device, binding and generation at dispatch. A successful release precedes a
pending UNTAKE; a renewed borrow or retired session invalidates the old release.
A newer permanent request replaces only the permanent intent, not the parked
temporary release, in both FLUSHING and ACTIVE.

## Verification and vehicle checks

`scripts/test_starting_mode.sh` runs the stock-only negative control, then the
adapted upstream suite against exact MU1316 classes. It covers request ordering,
independent holds, app-only requests, mutable caller arrays, activation order,
stop/reconnect, reentrant callbacks, failed DSI sends, service replacement,
pending URLs, stale callbacks and binding generations. The real stock state
handler and separate fixture queues participate; it is not only a gate-unit test.
Local audio-policy assertions replace the upstream-only audio filtering checks.

Keep the existing PDC, telephony, input, native-menu, lifecycle and stock-linkage
suites alongside it. Host success and cross-compilation do not prove QNX/iOS or
M2 Pro behavior.

Test while parked with stable power. Compare ordinary connection, early cold
connection, camera/OPS close during connection, and a call/Siri transition.
Check both displays and audio, then ordinary MENU/CarPlay return and reconnect.
Do not induce power loss or silently disconnect to hide a failure. If a screen
stalls, export diagnostics **before** reconnecting; keep captures private.
