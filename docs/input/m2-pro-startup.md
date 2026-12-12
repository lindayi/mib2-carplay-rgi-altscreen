# M2 Pro: early-connection cluster startup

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

## Findings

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

Our `ClusterStateController.selectContext()` calls `setUpdateRate(1,30)` after
every context switch and temporarily sets zero on release. Thus the upstream
guard is relevant to the recorded hardware, not just another firmware's report.

**Recommended port:** apply the stock/upstream condition inside our sole context
writer. Keep existing rate handling for non-2/unknown variants, context readback,
renderer tickets and generation fences. Do not copy Luka's second context worker.
The earlier unconditional "return to 30" rule needs this hardware-specific
qualification.

This is a demonstrated contract difference. No failed M2 Pro log yet establishes
that an encoder storm or `VCD_HWTimeoutHandler` caused this owner's black screen.
Luka's independent decoder is also different from our stock-tap path.

### 2. Late mirror startup consumes two separate pairs of frames

The actual `altscreen_native/mirror/src/main.cpp` contains two successive gates:

1. `ALT111_RECOVER_CURRENT_SESSION` reads two fresh frames to accept a live stream.
2. The normal startup loop resets its fresh-frame count and requires two more.

The launcher sets recovery mode even for the first delayed launch. If the phone
or adapter sends a short initial burst and then goes quiet, the first gate can
succeed while the second never creates displayable 3. More keyframe requests
only help if the sender produces more frames.

A bounded host probe executes the **production mirror main function**, replacing
only the frame source, sleep and QNX window backend:

| Supplied source behavior | Result in current code |
| --- | --- |
| Two fresh frames, same receiver/generation/cookie, then quiet | Recovery gate accepts; normal startup waits with zero new frames; display initialization is never attempted. |
| Four fresh frames from that same session | Startup reaches display initialization. The fixture then intentionally refuses QNX backend creation. |

This reproduces a startup stall in current code. It does not establish that the
M2 Pro sends exactly this burst on the failed boot, or explain every frozen-frame
case. The fixture does not run a real decoder, adapter or QNX graphics stack.

**Recommended correction:** retain the validated same-session frame and freshness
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
The installed/prepared package remains the October candidate until a separate
deployment. The production-main probe and exact-stock inspection established the
pre-fix behavior described above.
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

Until a corrected build is tested, the owner's working sequence is to let the
native Audi map become ready before connecting the adapter.
