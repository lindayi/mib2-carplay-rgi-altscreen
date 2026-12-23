# M2 Pro: early-connection cluster startup

## Latest vehicle result: 2026-12-22

The owner reports the fault again after installing `f2e2996e`. This time the
private full export independently identifies that running build and matches the
installed/card JAR pins (`529141` bytes, POSIX cksum `1348321851`).
The SD was captured read-only in
`carplay-build-inputs\vehicle-m2pro-return-20261222-235210`: 1,910 files,
192,924,914 bytes, hash-verified against the returned card.

The new export is `export_19700101_000154_23150735`. Hash comparison with the
pre-test card manifest identifies 22 new export files and 34 changed/new boot
files; their reset timestamps alone are not evidence of freshness.

| Time after boot | Captured observation |
| --- | --- |
| 32.365 s | The receiver's session START succeeds. The Java STARTING gate completes normally at 32.377 s. |
| 38.309 s | Main110-only teardown returns with `done=0`: the receiver remains alive. |
| 38.558 s | Replacement Main110 SETUP succeeds on the same receiver. No second receiver START appears. Main-screen frames continue afterward. |
| 39.878 s | The cluster mirror completes its first presentation; the two-frame startup gate and decoder have succeeded. |
| 50.064 s onward | Cluster tap counters remain at 46 H.264 packets and 45 decoded frames; the mirror reports 12 source presentations. |
| 52.373 s | OEM MapKombi becomes initialized. Its readiness command is queued at 52.474 s. |
| Export | The accepted HMI lease is absent and no project cluster-layout request is recorded. |

### Reproduced readiness defect

The native wrapper forgot the complete UI-session record after Main110-only
teardown. The replacement SETUP created a new epoch with `started=false`, but
the existing receiver does not have to repeat its session START. Our publisher
therefore stayed unavailable, blocking the Java HMI lease and layout request.

A focused host replay uses the production lifecycle wrappers and the captured
order. The pre-fix source reports a successful replacement SETUP but published
epoch zero; an extra receiver START makes it ready. That extra call is absent
from this vehicle trace. The older regression assumed SETUP followed by START
on every replacement, so it missed the actual sequence.

The source correction retains only the receiver's proven START state after an
admitted, completed per-stream stop with `done=0`. It retires the old UI epoch and requires a
fresh successful Main110 SETUP and current event channel. Receiver-wide and
per-stream close reasons remain separate, so a later Main110 stop cannot reopen
an unfinished full close. The existing UI queue is prepared before publishing
readiness, including a combined Main110/Type111 setup; a one-shot Java request
must not arrive before its native receiver queue exists. Full-session teardown,
failed cleanup, refused admission and old-generation callbacks retain their
fences. It does not reset USB, reconnect the phone, force a context or timer-send
layout requests. Both START/SETUP orders are covered in the host fixture.

This establishes a source defect on the captured path, not yet a successful
vehicle repair or proof that no other startup problem exists. The source
correction is separate from the installed `f2e2996e` package.

## Earlier same-day trial: c82d68fb

The owner tested the SD package prepared from `c82d68fb`, after INSTALL
reported PASS and a full MMI reboot. The launch-order problem remains:
main-screen CarPlay and audio still work, and unplugging/replugging the M2 Pro
recovers the cockpit. No diagnostics were manually exported.

The returned card's new installer-log suffix records `INSTALL_VERIFY=PASS` and
the matching JAR pins (`469503` bytes, POSIX cksum `1666915156`). Its package
checksum manifest still matches the prepared `c82d68fb` card. This corroborates
installation, not the build ID running during the failure. All 112 retained
boot-log files are byte-identical to the pre-test manifest; there is no new
failed-start runtime trace. A new adaptive log contains only binary-identification
lines. Do not diagnose the failure from historical boot logs or the 1970/1980
timestamps.

The returned card was copied read-only to private
`carplay-build-inputs\vehicle-m2pro-return-20261222-223530`: 1,631 files,
173,979,368 bytes, hash-verified. Its contents and captures remain private.

That package already includes the encoder-rate guard and same-session mirror
frame handoff described below. The report shows those changes did not resolve
the observed failure; it does not identify which startup stage still fails.
Keep their reproduced source defects separate from the unresolved vehicle cause.

The newer STARTING-mode gate was not on that SD. It protects a separate
main-resource startup boundary and is not a confirmed fix for this cluster-only
failure. See [the gate investigation](carplay-starting-state.md). Sport-mode
support and vehicle coding remain out of scope.

## Owner observation: 2026-12-09

The owner confirms installing the October 27 package and reports that the M2 Pro
wireless adapter works, with a cold-start ordering problem:

- Connecting CarPlay before the native Audi map is ready can leave the Virtual
  Cockpit black or showing a stuck image.
- Main-screen CarPlay and audio continue working.
- Waiting for the native Audi map before connecting avoids the failure.
- Disconnecting/reconnecting the adapter restores normal operation.

The latest prepared package was source `285d530e`. Installation is owner-confirmed;
its installed build ID has not been independently read back. There is no new
failed-boot diagnostic export, adapter firmware version or iOS version in this
report. Wake-from-standby behavior is not established.

This supersedes the earlier lack of a successful M2 Pro report. It does not prove
every adapter, every startup sequence, Master Off bypass, or the performance
changes in isolation.

## What the current code already does

The native stack is the source-built yuedizhibo-derived stock-OMX tap plus mirror.
It is **not** Luka's independent `altscreen_render` decoder or new native wireless
daemon.

`ScreenModule.pollPlatformState()` probes `MapKombi.isInitialized()` through
`OemMapStartupGate` before queuing the cluster UI request. The mirror launcher
waits asynchronously for Java context and a matching enabled receiver session.
Native recovery can request bounded keyframes without restarting the receiver.

Those gates do not defer the adapter's entire CarPlay connection. Nor does an
initialized map object prove that every decoder/display resource has finished
cold-start initialization. Adding a fixed delay to all CarPlay sessions would
change the working main-screen path without establishing the cause.

## Initial findings against the pre-fix source

### 1. Encoder-rate calls do not match this unit's stock branch

Luka commit
[`e085d2da`](https://github.com/luka-dev/mib2q-carplay-rgi/commit/e085d2da4160bc798a5ee6848df4a65dfea0214a)
stops calling `DisplayManager.setUpdateRate()` when `getSysConst(541) == 2`.
Upstream reports that these calls can wake an unused MOST encoder and interfere
with video decoding on direct-LVDS FPK units.

There are two independent local checks:

- Retained vehicle logs report `kombiType=1 sysConst(541)=2`.
- The exact retained MU1316 stock `CombiMapController` bytecode branches around
  `updateFrameRate()` for that value. It handles KDK and switches context instead.
  The non-2 branch still updates the encoder rate.

The investigated `ClusterStateController.selectContext()` called `setUpdateRate(1,30)` after
every context switch and temporarily sets zero on release. Thus the upstream
guard is relevant to the recorded hardware, not just another firmware's report.

**Included in `c82d68fb`:** apply the stock/upstream condition inside our sole context
writer. Keep existing rate handling for non-2/unknown variants, context readback,
renderer tickets and generation fences. Do not copy Luka's second context worker.
The earlier unconditional "return to 30" rule needs this hardware-specific
qualification.

This is a demonstrated contract difference. No failed M2 Pro log yet establishes
that an encoder storm or `VCD_HWTimeoutHandler` caused this owner's black screen.
Luka's independent decoder is also different from our stock-tap path.

### 2. Late mirror startup consumes two separate pairs of frames

The pre-fix `altscreen_native/mirror/src/main.cpp` contained two successive gates:

1. `ALT111_RECOVER_CURRENT_SESSION` reads two fresh frames to accept a live stream.
2. The normal startup loop resets its fresh-frame count and requires two more.

The launcher sets recovery mode even for the first delayed launch. If the phone
or adapter sends a short initial burst and then goes quiet, the first gate can
succeed while the second never creates displayable 3. More keyframe requests
only help if the sender produces more frames.

A bounded host probe executes the **production mirror main function**, replacing
only the frame source, sleep and QNX window backend:

| Supplied source behavior | Result in the pre-fix code |
| --- | --- |
| Two fresh frames, same receiver/generation/cookie, then quiet | Recovery gate accepts; normal startup waits with zero new frames; display initialization is never attempted. |
| Four fresh frames from that same session | Startup reaches display initialization. The fixture then intentionally refuses QNX backend creation. |

This reproduced a source startup stall. It does not establish that the
M2 Pro sends exactly this burst on the failed boot, or explain every frozen-frame
case. The fixture does not run a real decoder, adapter or QNX graphics stack.

**Included in `c82d68fb`:** retain the validated same-session frame and freshness
proof across the two phases. Recheck receiver, generation and stream identity
before publication; reject stale/single frames and reset on replacement. Cover
quiet bursts, delayed HMI, producer death, identity changes and reconnect.
Do not treat an active SHM flag or a stale ready file as proof of a new picture.

Upstream
[yuedizhibo/MHI2Q-CarPlay-AltScreen#62](https://github.com/yuedizhibo/MHI2Q-CarPlay-AltScreen/pull/62)
previously attempted startup/frame reuse, but the released Fix1 net tree withdrew
that change. Do not describe it as a new accepted upstream fix or restore the
whole withdrawn patch without the required local identity checks.

### 3. The current watchdog need not recover this failure

`mirror_health.sh` requires observed presentation-counter advances before it
classifies a later stall. A stream that never establishes presentation telemetry
can stay in `WAITING_FOR_TELEMETRY`. Native bounded keyframe recovery is separate.

This conservative rule avoids mistaking a stationary map, missing logs or idle
input for a hang. Do not weaken it to blindly kill the receiver, reset USB or
silently reconnect CarPlay. Fix the startup handoff and identify which counters
stop first.

## Related upstream fixes that are not direct ports

- Luka's
  [`bbe1fb3c`](https://github.com/luka-dev/mib2q-carplay-rgi/commit/bbe1fb3c86346e19e8ad3580aedeac0b1e5c66dd)
  and later readiness work defer the **native wireless daemon's** outbound
  connection. The current version waits on `startupFinishedFlag`; the older
  settings-file shortcut was too early. Our external M2 Pro does not use this
  daemon. This supports investigating readiness, not installing the whole new
  wireless stack as an adapter fix.
- [`d8944f50`](https://github.com/luka-dev/mib2q-carplay-rgi/commit/d8944f50b4810ee2f53dd3044ae40c3534fc47f3)
  and [`0373ff27`](https://github.com/luka-dev/mib2q-carplay-rgi/commit/0373ff277175a62db7bd98c2ad25cffdef4b14a7)
  fence fresh-picture readiness and replay by lifecycle epoch. Keep these
  semantics, but they use Luka's renderer/control protocol, not ours.
- [`3c94661a`](https://github.com/luka-dev/mib2q-carplay-rgi/commit/3c94661aaa30345f41bfa1ce53ba599ef379452b)
  and [`081cd37b`](https://github.com/luka-dev/mib2q-carplay-rgi/commit/081cd37b33cf2bab03cada5f13dfa4ce9b7311e4)
  add OMX startup settling around Luka's loader/context transition. There is no
  equivalent independent decoder-start call to copy into our mirror. An arbitrary
  2-second sleep is not a verified solution.
- [luka-dev/mib2q-carplay-rgi#81](https://github.com/luka-dev/mib2q-carplay-rgi/issues/81)
  reports Carlinkit corruption/keyframe behavior on a different Q5 firmware and
  decoder. It is relevant comparison evidence, not an M2 Pro diagnosis.

## Combined source correction and capture

The investigation was against local `dd4531c3`. The owner subsequently approved
one candidate with the startup repairs and compatible upstream changes.
The source now applies the conditional encoder-rate guard and carries validated
same-session frame evidence across startup. Single frames, producer/session
replacement and retired sources must not open the display gate.
These corrections shipped on the `c82d68fb` SD prepared on December 22. The owner
reports installing and testing it, with the unsuccessful result above. The
production-main probe and exact-stock inspection established the pre-fix behavior
described above, not the cause of the remaining vehicle failure.
Local evidence is retained in `build/upstream-study-20261209` and private build
logs named `upstream-study-20261209-startup-probe.log` and
`upstream-study-20261209-stock-rate-caller.log`.

The combined candidate excludes geometry, audio, native-wireless and new input
features. Compare these parked cases:

1. Cold boot with the M2 Pro already connected.
2. The same setup, but connect only after the native map is ready.
3. If case 1 fails, export before unplugging; reconnect and export again.

Use the existing session-verified Verbose setting and **EXPORT DIAGNOSTICS ONLY
(no restore)**. Do not use STORE LOGS + RESTORE. Record whether the main screen
and audio keep working, the installed build ID, adapter firmware and iOS version.
Keep raw exports private.

Compare Java map-ready/context edges, native receiver identity, UI acknowledgements,
H.264 packet progress, decoded-frame progress and actual presentation. In
particular, distinguish no Type111 stream, no decoded frames, the duplicate
first-frame wait and a display stall after presentation. No power interruption
or automated phone disconnection is needed for these checks.

While the cause remains unresolved, the owner's working sequence is to let the
native Audi map become ready before connecting the adapter.
