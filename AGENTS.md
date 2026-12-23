# Project knowledge and working agreements

Maintain this file when discovering a durable project-specific lesson or changing
a build/deployment invariant. Commit the update with the related project changes.
Keep observations, hypotheses, and host versus vehicle validation clearly separate.
Do not turn this into a raw conversation log or store credentials/private captures.

## Scope

- Personal project for a 2020 Audi Q5 with **MHI2Q_US_AUG22_P5145 / MU1316** and an
  iPhone using **iOS/CarPlay**. Do not broaden work to Android Auto, other Audi models,
  MHI2/Harman, MIB3, or a general retrofit product unless explicitly requested.
- The menu name requested by the owner is **Carplay Altscreen**.
- Normal-MMI preferences must never require or trigger a full MMI reboot. Apply
  live when safe; explicitly request a CarPlay reconnect for connection-dependent
  changes. Never silently disconnect the phone to apply a setting.
- Initial installation of a new HMI patch still requires the documented reboot
  sequence. This is different from changing a preference after installation.
- Master Off must disable the extra stream on the next receiver session, not just
  hide the map. Return control to the original Audi behavior; do not force a native
  map or enable dual navigation. Wireless-adapter success must be tested, not assumed.
- Keep everyday controls in normal MMI where practical. Install/uninstall, full
  restore, firmware operations and vehicle coding are not normal-MMI menu actions.
- English documentation only. Ukrainian READMEs were intentionally removed.
- README generated previews use public synthetic host fixtures, composed by
  `tools/render_readme_previews.py`; keep their host-preview labels and provenance
  in `assets/readme/README.md`. Separately approved vehicle-photo derivatives need
  metadata removal and privacy/licensing review; document retouching and evidence
  limits in the image notes. Never publish raw private inputs or redistribute
  private mascot packs, or present an upstream reference as Q5 validation.

## Resume here: workspace and source history

### Canonical RGI baseline and source paths

- Q5 development remains on `q5-mu1316-build-fixes`; use temporary branches and
  PRs into Q5. Do not change `main` or the GitHub fork relationship as a side
  effect of source integration. The original integration branch was fast-forwarded
  into Q5 at `b2133b9` and deleted after verifying both tips.
- GPL RGI source now uses yuedizhibo's `Toolbox/carplay_alt_screen` layout:
  `rgi_native/src` replaces root `hook`, `hmi/src` replaces `java_patch`,
  `hmi/resources` replaces `java_resources`, and `rgi_renderer/src`, `common`,
  `toolchain` replace the corresponding old renderer roots. Historical paths
  below refer to those earlier locations. The independent PolyForm
  `altscreen_native/hook` did not move.
- Java uses upstream `com.luka.carplay.routeguidance`, not `.rgd`. Update direct
  imports, reflection/ASM names, tests and resource paths together; do not compile
  a second legacy package or substitute the opaque upstream baseline JAR.
- `Toolbox/carplay_alt_screen/UPSTREAM.json` pins 110 upstream source/data files,
  including the Unicode table/license and renderer flag atlas. Binary updates
  use exact bytes; divergent edits require review, never text normalization.
  The 9 explicit integration replacements are not claimed as identical upstream
  behavior. In particular, keep MU1316 context roles, the single zoom sender,
  NavigationJobs model writes, and SI-owned supervision until an explicit
  migration reconciles their contracts. Never silently omit a changed adapter
  or newly added upstream file during synchronization.
- `tools/yuedizhibo_baseline.py check` verifies complete upstream inventory and
  raw blob hashes. `plan` uses the pinned upstream blob as the merge base, current
  source as ours, and the fetched revision as theirs. It writes only a new
  ignored build directory; conflicts, additions/deletions and changed replacements
  require review. The live source and pin never advance automatically.
- Python 3.9+ and Git are needed for the baseline tool/tests. The native test
  image now includes Git; local `mib2-rgi-baseline-test` also adds it to the
  existing FFmpeg-capable image. Compare runtime artifact names separately from
  source paths: installed `maneuver_render` and `/tmp/maneuver_render.log` did
  not acquire the new source-directory prefix.
- See `docs/upstream-baseline.md`. This is a component baseline with documented
  local deltas, not a merge of every upstream file or a whole-fork reparenting.
- The first Opus review rejected path-only lifecycle/context adoption. Source now
  runs upstream `CarPlayHook` and `ClusterStateController`: CarPlayApp is an API
  facade, ScreenModule has no context loop, and RgdModule is removed. Keep the
  local feature hooks separate; never reintroduce a competing actor or writer.
- Preserve 80/Audi-map, 81/video, 82/video-refresh roles in the upstream state
  machine. Reject old-generation readback/failures; acknowledge only the current
  verified target and renderer ticket. Return cluster rate to 30 after release
  only on the MOST-encoder branch; `sysConst(541)==2` keeps stock rate handling.
  The upstream refresh-table hook is called before MU1316 DSI declaration.
- Upstream observer diagnostics follow session-verified Verbose logging. Their
  `/ramdisk/carplay_upstream_*` snapshots are diagnostics, not native ownership
  leases. Full private export includes them; atomic writes never fall back to
  `/tmp` rename or delete-before-rename.

### Source integration candidate: 2026-10-18

- The October 27 candidate includes the owner's approved Maps30, decoder2 and
  MCD200/priority3 updates. Keep one installer; stock-file performance changes
  are installation-level, not live normal-MMI preferences or Master Off.
  `deploy/performance/binpatch.py` pins Luka's upstream transforms; the native
  SHA256-guarded helper accepts only exact P5145 stock/optimized files because
  this Toolbox has no MicroPython runtime. Unknown/partial bytes must fail.
  Preserve immutable `backup/performance-original`, modes and unit binding;
  transaction rollback returns pre-operation state, RESTORE returns stock, and
  rescue undo returns its exact pre-rescue state. Never restart MCD during apply.
  The helper writes only a new file; the shell owns verified atomic publication.
- Performance helpers are copied and byte-checked into `/ramdisk`, made executable
  and self-tested before PREPARED; never execute directly from a FAT SD. Path-only
  cleanup and legacy restores without performance originals require no helper.
  Write the decoder through `/mnt/app/eso/lib/libairplay.so` only after proving it
  aliases `/eso/lib/libairplay.so` (same device/inode, one link). Rescue must retain
  its recorded original mode, not replace it with the generic native-file 0755.
- INSTALL persists a checksummed, unit-bound performance-only recovery kit at
  `/mnt/app/root/carplay-performance-rescue` before patching stock files. Its
  explicit GEM action works without SD, retains originals/evidence for retries,
  never restarts MCD and requires a full reboot after PASS. It is not full stock
  rescue and still needs working OS/HMI/Green Menu access. Full stock restore
  removes the kit; transaction rollback/rescue undo restore its pre-operation state.
  SD transactions and internal recovery share an inherited, non-listening loopback
  token on TCP 19804, including surviving installer children. Never replace it with
  a stale PID-only lock; verify the descriptor survived shell re-exec before APPLY.
  An internal kit with no matching SD performance originals is not a legacy
  installation: refuse full restore/rescue before PREPARED and retain the kit.
  Leaf restoration/stock verification must also reject that missing-backup state.
  Stored priority bytes and active `/etc/mcd.conf` are reported
  separately; neither file hash proves the running MCD/decoder was restarted.
- Maps30 shares `framework/identify_buffer.h` with RGD. Preserve the ARM32
  NmeArray layout, current length/capacity checks, existing PPIDs and module
  ordering. Gate the selector by exec-time ALTSCREEN_PHONE_PROFILE; Master Off
  and Audi-map-only sessions do not add it. Native ThemeAssets remains observe
  by default; the separate wire-handoff fixture is not permission to enable it.
- Performance installer fixtures require the exact MCD export via
  `PERFORMANCE_FIXTURE` in addition to the prior `FIXTURE` stock backup. The
  host helper is compiled from production source; only ARM execution is replaced.
  Run final package fixtures in staged mode, without weakening hash or rollback checks.
  Build `tests/installer/Dockerfile` as `mib2-installer-test:local` after the native
  test image; the installer runner requires mksh rather than a silent Bash fallback.
  Host ksh/ELF checks do not establish QNX shell, ARM execution or iOS acceptance.

- The 2026-10-25 source sync advances yuedizhibo to V3.8 Fix1 `652448d`.
  Keep the released net diff: upstream withdrew PR 62 startup/frame reuse.
  Preserve Solid/Reduced backing choices while porting arrow fades. Mirror
  black/fade transitions remain on its one loop; cached swaps never advance
  source-progress counters. Phone-key duplicate suppression is gated by live
  receiver/call/emergency state; the exact-stock getter weave never overwrites
  the volatile OEM controller. Reflection-based install/re-arm/restore races
  stock's unsynchronized active-device assignment.
- The owner approved Fix1's SMALL safe area for both map/card profiles:
  `(490,72,460,378)`, with Sport `-476`; only FULL retains the wider card area.
  This supersedes the historical card `-445`/500-pixel SMALL policy below.
- Luka's new performance features were investigated, not enabled. The exact
  retained P5145 libairplay matches both queue-depth patch sites, but byte
  compatibility is not install/rollback or vehicle validation. The October 26
  private MCD export now matches upstream's stock daemon/config exactly; its
  five-byte patch and 13 priority edits reproduce upstream candidate hashes in
  memory. No optimization is enabled. Maps30 can share the existing RGD resize
  helper (same body as upstream hook_identify_grow), but needs full Identify-chain
  tests, including the native ThemeAssets size boundary.
- Correct the earlier main-screen-only decoder assumption: this integration's
  private111 path also calls stock ScreenStreamCreate and uses OmxVideoImpl.
  The queue-depth library patch is not stream-specific; evaluate both displays.
  Do not weaken original-binary equality checks to install it: add explicit
  known-transform identity, rollback, restore and rescue support first.
- On October 26 the owner reports the latest build is running fine. The last
  prepared package is 4f24de2e (merged into Q5 at 7fc31c21); this is an owner
  report, not independent installed-ID readback or approval of new optimizations.
  Fresh upstream fetches still show Allemon `1289981`, yuedizhibo `652448d` and
  Luka `a63d5474`. See docs/upstream-baseline.md for the detailed feasibility map.
- `altscreen/Toolbox/scripts/export_mcd_originals.sh` is a standalone, private
  SD export, not an installer or optimization. Copy it as SD-root `test.sh`
  for Toolbox's existing Various -> DEV entry. It must preserve source files,
  old exports and explicit failure results; SDK daemon/config copies are not
  vehicle originals. Stage it with the SD checksum manifest, never run it from
  INSTALL or ordinary log export.
  Explicitly chain its checksum command after successful `cd`; an OR-list
  subshell suppresses `set -e` and can otherwise write outside the export.

- Prefer upstream implementation with local additions and narrow MU1316 adapters.
  Do not treat an existing local path as a reason to omit an upstream feature.
  Discuss true behavior/ownership conflicts before changing policy. Keep a
  component/fix coverage map; passing existing tests is not upstream parity.
- Agreed next-implementation policies: retain always-real arrows as the default
  and add upstream approach mode; allow live phone-card position changes while
  connection-dependent mode/geometry changes still require reconnect; target
  upstream one-step installation with integrated transaction recovery/rescue.
  These are not implemented in `490dce9`. Keep its existing deployment procedure
  until the replacement is built and fault-tested; never disconnect silently.
- VC More settings -> Map cards now includes the shared Speed / limit badge
  switch alongside media and Trip. Keep native-MMI and VC page membership aligned;
  this source correction alone does not rebuild or approve the held SD candidate.
  Shared-save fixtures need valid receiver session/owner records or the settings
  worker correctly withdraws video eligibility. VC worker fixtures also need a
  child JVM PID above 1; keep the Docker shell alive after a standalone Java test.
- `integrate-upstreams-20261018` merges Allemon `1289981`; PR 7's checksum fix
  is included. PR 14 is not: its `0x0117` night command collides with `CMD_TEL`
  and its delayed mode sends are not session-safe.
- Native V3.8 source is pinned at yuedizhibo `141e7ed`. The owner accepted
  PolyForm Noncommercial plus additional terms, not an unrestricted open-source
  claim. Keep `altscreen_native` separate from GPL RGI/Java and stage its notices.
  Do not import upstream's incomplete baseline Java JAR.
- `scripts/build_altscreen.sh` builds the hook/mirror in a Linux volume using
  `mib2-altscreen-native:local`. Staging verifies both binaries and the source
  manifest from that same compilation snapshot. No old FPS binary patch,
  logo/watermark or Window58 bridge is deployed.
- Normalize newly added text sources/tests to LF before the final build, not
  only shell scripts. `git diff --cached --check` includes added files that an
  unstaged diff misses. A clean Git status alone does not prove byte identity:
  verify native source-manifest hashes against committed blob bytes too.
- Run native host fixtures through `altscreen_native/tests/run_docker.sh` on
  Windows. Concurrent rename/read fixtures need its Linux volume, not the host
  bind mount. Seed initial HMI geometry before starting the fixture worker;
  preserve runtime PID/epoch/lease checks when testing later updates.
- Preserve one UI/zoom/context/placement owner. The corrected source uses one
  native UI queue, with Java selecting content, contexts and physical placement.
  `EVT_ALT_SESSION` is exactly eight BE bytes: epoch then receiver PID. Startup
  also needs OEM readiness and the matching exec-time receiver selection.
  Replay native identity to late observers without blocking registration on the
  bus dispatch lock; clear replay on receiver replacement. Send the cached URL
  before first video, coalesce that video edge, and never timer-resend success.
- Main110 per-stream teardown must retire its UI epoch after the admitted stock
  call returns, even when `stock_done=0` (the receiver is still alive). The
  `490dce9` integration wrongly required full receiver completion and left the
  slot permanently closing. Retain closing fences on unfinished full teardown,
  refused admission or cleanup failure; never reopen a slot merely in `begin`.
  The December return shows Main110 replacement without a second receiver START.
  Preserve that receiver-level START fact only after a completed per-stream stop;
  retire stream/channel readiness and require fresh successful Main110 SETUP.
  Full receiver teardown still forgets START. Reject old epochs and do not let
  an older receiver replace a newer owner. The production-wrapper fixture covers
  both START/SETUP orders, stream scope, reentrancy and failed teardown.
  Keep receiver-wide and Main110 close reasons separate: a later partial stop
  cannot reopen an unfinished full close. Prepare the existing UI queue before
  publishing a ready epoch; Java's successful bus enqueue is not native acceptance.
- A single owner is not proof of feature parity. AirPlay `updateViewArea` selects
  an advertised FULL/SMALL safe area; `showUI` selects phone content, and Java
  `DisplayManager.setPosition` moves the output plane. They are not substitutes.
  The audit of `490dce9` found native view-area selection disabled without a Java
  replacement. Verify replacement wire commands, not only blocked native calls.
- V3.8's phone maneuver card uses `/car/instrumentcluster`, not the legacy `/map`
  URL, plus a wider FULL safe area. The wrapper selects map/card before exec and
  records layout/sign/ETA from one preference parse. Java must use that PID-bound
  selection, not preferences edited after negotiation. The old five-field receiver
  record remains readable for status, but cannot prove a negotiated phone profile.
  Accepted geometry is published on `/ramdisk/mmi-mirror-hmi.state`, with epoch,
  PID and a 1500 ms realtime lease. Fallback geometry is not accepted stock state.
  Never place HMI publication behind video readiness: that creates a startup cycle.
  Map Sport uses stock -476; the recognized card profile uses -445. Legacy shift
  and safe-area files remain untouched but inactive. GEM no longer writes settings;
  old script entry points fail explicitly. Normal-menu Reset changes preferences,
  not retained legacy files.
- Keep Fct19 lower-bar text, Fct22 destination arrival, the small maneuver
  distance/next-road footer, and passive Trip cards distinct. V3.8 appends ETA
  to Fct19 road text but still retains a Road/Trip toggle. That suffix is absent
  from `490dce9`; adding it must preserve local road choice, scrolling and timezone
  behavior, without importing a second publisher. See the functionality audit.
- The deployed RGI is still the local Luka/Allemon-derived stack with selective
  ports, not wholesale V3.8 RGI. Top-upstream paths/packages differ and its pin
  is not a merged ancestor. Do not call it latest Luka after fetching newer refs.
- The deeper audit of `490dce9` found missing count-zero/valid-list and absent-junction fixes,
  Java bus/renderer dead-worker recovery, and 64-bit renderer elapsed arithmetic.
  It also found disabled stopUI and no-frame recovery. Corrected source now covers
  those gaps. The old `490dce9` package remains held; a later build is a separate
  artifact and does not imply an SD update or vehicle validation.
- Upstream context 81 is a map-preserving refresh context; local 81 is the active
  CarPlay composition. Do not transplant the context fallback numerically.
  Local transient context 82 is `{101,102,3}`: retain video/backings, omit 98,
  verify readback, then restore verified 81. Fall back to 72 only if refresh fails.
  The one Screen worker confirms a renderer binding after FRAME_READY and a real
  context readback; socket peer changes need a new binding even if the worker
  missed the brief unready state. Context tickets must not survive reconnect.
  Lower-bar-only mode owns Fct19/20, not renderer, contexts, native navigation or
  KOMO/models. Its Road/Trip input is gated by the active RGI listener, not by
  custom-renderer context ownership.
  Full-mode `LowerBarKomo` coalesces onto NavigationJobs. The ClusterService
  adapter writes models/KOMO without mutating stock BAP listener fields, so later
  `updateAll()` cannot cache project values as native. Native callbacks keep the
  latest independent samples; release restores those samples, including time mode.
  Track ownership before a setter can partially fail; clear it only after the
  setter/flush succeeds. Old failed clears cannot erase newer owners, and obsolete
  services cannot clear a replacement's shared output. Never hold the pending-work
  monitor across model/DSI calls: route callbacks and teardown must remain free.
  Upstream `ElapsedClock` filters backward wall jumps, not forward jumps; it is
  not a true monotonic clock or a drop-in cross-process lease timestamp.
- Shared native module `on_tick` callbacks use one framework dispatcher. Drain
  it before module shutdown; do not overwrite the bus timer from a module.
  Tracked iAP2 completion rechecks generation after the actual stock send.
- `PatchNativeRouteState` hash-guards the stock synchronized setter before
  preserving real DSI updates under the temporary CarPlay overlay. Keep this
  weave in Java builds and its strict verification tests.
- Accepted Fct44/Fct54 Status forwarding belongs in `GatedCombiService`, including
  initial replay. Do not also forward request intent in `ScreenCombiBAPListener`.
  Keep VC-panel and speed-badge replay notifications.
- Keep upstream CarPlayHook's queued actor, resident monitor and bounded-cadence
  retry worker. Serialize module/service work with `RGI_LOCK`, never the small
  publication lock. Pending intent/service generations block monitor/retry work;
  a captured retry generation must survive every blocking call unchanged.
  Retried cleanup must eventually initialize the new context, not retain the old
  FrameworkRef or wait for another physical reconnect. Maintenance must not
  restart every module.
- A service-generation edge must retire the old RGI even when another cleanup
  is pending. Only initNow pairs the active context and FrameworkRef; do not
  publish a new context over a FrameworkRef retained for old-session teardown.
  Keep upstream's temporary restore handshake and device-running start/stop
  policy out of this local SI/session contract.
- Fixed TCP 6031 rules must cover applicable per-uplink PF files, not just pf.conf.
  Keep exact original variant backups, candidate validation and rollback.
- The returned58c7ea0 card failed INSTALL while complete pf.ppp0.conf validation
  made pfctl query an ALTQ interface MTU. Both attempts logged pre-operation
  rollback; this is not a successful Fix1 installation. Validate only the
  inserted literal filter fragment and byte-check the unchanged OEM remainder,
  including CRLF/final-newline state. Never bypass the validator in host fixtures.
  Dynamic `-sr` snapshots may load only with `-R`; preserve scrub/queue rules and
  refuse detected concurrent reloads. The process lock does not serialize OEM
  loaders, and filter-only loading is not an atomic insertion guarantee.
  Preserve a failed capture's errno/stage; reserve concurrent-reload diagnostics
  for a successfully captured ruleset that actually differs.
- After partial opacity writes, record success or invalidate cached state so
  a later hide cannot be skipped. A cancelled map veil must finish a cached
  full-opacity swap even without phone frames or active overlays; geometry
  gaps must not strand black pixels. Test the real reconciliation path.
- Corrected INSTALL includes boot-only START arming inside a unit-bound,
  checksummed transaction. Keep runtime boot-inert until commit/activation.
  Preserve pre-operation snapshots separately from original stock backups;
  failed rollback keeps recovery evidence. Final tests must use
  `INSTALLER_PACKAGE_MODE=staged` and explicit `SD_DIR`, not source overlays.
  `INSTALLER_CASES=all` includes the existing preference-aware mirror suite.
  The local Bash fixture is not QNX pdksh or actual ARM execution.
- Rescue requires the matching SD and explicit arguments. Installed helper:
  `/mnt/app/root/carplay-altscreen/bin/altscreen_rescue.sh recover`, or
  `restore-original --confirm-stock-rescue`. Successful stock rescue removes
  that directory; run `undo --confirm-pre-rescue` from the matching SD helper.
  Undo restores pre-rescue state, not necessarily a working installation.
- This is a host-verified candidate, not a vehicle result or an SD deployment.
  See `docs/upstream-integration.md` for retained policies, exclusions and trials.

The complete workspace was moved from the Windows profile to these sibling folders:

| Location | Contents |
| --- | --- |
| `E:\Projects\mib2-carplay-rgi-altscreen` | This Git repository, ignored build outputs and package ZIPs |
| `E:\Projects\qnx65-armv7-toolchain` | QNX cross-toolchain source |
| `E:\Projects\carplay-build-inputs` | Private firmware, converter, Windows helpers, SD backups, build logs and records |

The old project folders under `C:\Users\Dayi` no longer exist. Historical logs can
still mention them; use the relocated paths, not those old log strings. Docker's
managed image storage was not moved.
The relocation was verified against hashes for every file, including hidden Git
data. If moving again, preserve the source-equivalent private folder permissions:
the destination drive initially inherited broader access. Robocopy's security-copy
attempt logged `ERROR 5` yet returned zero; inspect its log and verify contents,
not just its exit code. Do not loosen access on the shared workspace root.

Three superseded full SD snapshots (`sd-before-mcd-exporter-20261026-010959`,
`sd-before-285d530e-20261027-090109`, `sd-before-c82d68fb-20261222-094628`) now
live in the private, self-contained `sd-history-20261222` deduplicated archive.
Every snapshot was restored and rehashed before its duplicate folder was removed.
Historical records still name those directories; use the archive restore helper.
Keep the original stock fixture, current rollback and unique vehicle captures
outside disposable build cleanup. Cleanup never deletes files from the SD.

- `origin`: `https://github.com/lindayi/mib2-carplay-rgi-altscreen.git`
- `upstream`: `https://github.com/Allemon/mib2-carplay-rgi-altscreen.git`
- `rgi-upstream`: `https://github.com/luka-dev/mib2q-carplay-rgi.git`
- Original custom work is on `q5-mu1316-build-fixes`; the source candidate uses
  `integrate-upstreams-20261018`. Check the actual branch, worktree and
  remotes before changing anything. Push only to the owner's fork, never upstream.
- Initial review compared Allemon `404ccc2` against RGI upstream `72d321c`:
  17 additional commits, including the AltScreen import at `acfb57f`.

Historical checkpoints, not instructions to reset to an old revision:

| Commit | Change |
| --- | --- |
| `cfae41e` | Configurable Java tools path, missing SD HMI-directory fix, initial owner report |
| `a13ac95` | Restore/cleanup/reconnect fixes and English-only READMEs |
| `5dae369` | Custom distance/road footer and renderer tests |
| `cb64eee` | Top-card default, explicit original-layout preset, upgrade preservation |
| `d3a5086` | Export-only diagnostics and conservative mirror recovery |
| `21d5b20` | Experimental native MMI menu and its runtime controls |

Read `E:\Projects\carplay-build-inputs\build-status.json` for the current built
package, input provenance, checksums and deployment record. It describes a built
artifact, which can lag a documentation-only Git commit. `build-logs\` contains
retained execution logs; `sd-deployment-*.json` records actual card preparation.
Earlier JSON reports are historical, not necessarily the current build.

## Vehicle evidence and the current open issue

### M2 Pro cold-start ordering: 2026-12-09

- The later December 22 full export verifies running `f2e2996e` and matching
  JAR pins `529141 / 1348321851`; the fault persists. Private hash-verified return:
  `vehicle-m2pro-return-20261222-235210`. Receiver START succeeds at 32.365 s,
  then Main110-only teardown/re-SETUP occurs at 38.309/38.558 s without another
  receiver START. The cluster decodes/presents before its counters plateau;
  OEM map readiness arrives at 52.373 s, but the HMI lease/layout request is absent.
  A production-wrapper host replay reproduces lost receiver START evidence after
  that per-stream reset. The narrow source correction preserves receiver-level
  START while retiring stream readiness; vehicle repair remains unconfirmed.
- December 22 vehicle follow-up: the owner tested the last prepared `c82d68fb`
  package after INSTALL PASS and a full MMI reboot. The launch-order failure
  persists; main CarPlay/audio work and M2 Pro replug recovers the cockpit.
  The returned card's appended installer log matches JAR pins `469503 /
  1666915156` and records verification PASS. No running-ID readback is available.
  All 112 saved boot logs match the pre-test manifest; the new adaptive log has
  only binary-identification lines. Keep the hash-verified private return
  `vehicle-m2pro-return-20261222-223530`; old boot timestamps are not new evidence.
  That package includes the encoder-rate guard and same-session frame handoff;
  do not claim they fixed the vehicle issue. The newer STARTING gate was not
  on that card and is not a confirmed diagnosis or fix. Sport support and
  vehicle coding remain deferred.
- December 22: the owner approved the full upstream STARTING-mode gate after
  the exact MU1316 shared-buffer and Java forwarding investigation. Preserve
  its state machine and existing DSI boundary. The local deferred-release fix
  retains blocked UNBORROWs on that same writer: stock Online POI ends the call
  before clearing its live audio restriction. Recheck identity, binding, live
  state and independent holds; send the release before a pending UNTAKE.
  Keep stock audio report/release policy, local input/phone owners and the
  incoming-NAVI filter. Stop/rebind invalidate pending generic UI and tel URLs.
  This addresses a main-resource startup defect, not a proven M2 Pro diagnosis.
  See `docs/input/carplay-starting-state.md` and the upstream exclusion map.
- Advertised cluster night state uses matched CFL/CF Boolean singleton pairs,
  never numeric truthiness. Keep command construction on the existing worker.
- The owner deferred `a26d3873` until future Sport-mode support. Implement its
  KDK follow-off strip and the matching `libdm_modMain.so` displayable-98-to-20
  configuration redirect together, with exact-P5145 guards, immutable originals,
  rollback, restore and rescue. The renderer-only half cannot reach the cockpit's
  annotation input and is not included. When added, stamp the final 100x1 ECC row
  after resolve and on transparent clears, without scaling or filtering.
- Lazy renderer warmup must preserve early Java connection and real lit-frame
  readiness. Keep local reconnect timing, footer/lane framing and AltScreen's
  lower active priority. Shader-cache writes may skip fsync because they are
  validated disposable data; preferences and installer publication may not.
- Mandatory lit-shader failure must exit for existing supervision, not remain
  alive without FRAME_READY. Normalize elapsed nanoseconds before comparing
  fractional warmup deadlines. Artwork deduplication tracks successful pushes;
  focus regain explicitly replays cached art even without off-focus updates.
  Each explicit phone dial sends its URL once, not again on screen handover.
- A new permanent resource request must not erase or overtake a parked temporary
  release. Replace only its pending permanent intent in FLUSHING and ACTIVE,
  retaining release-before-return order on the existing writer. Artwork focus
  replay and explicit picture requests must reject a cache from an earlier
  CoverArt projection session, including INVALID-to-ACTIVE recovery without
  an ACTIVATING station update.
  Capture the artwork receipt's session before leaving the bus producer and
  carry it through the TerminalMode queue; a generation sampled only at delivery
  can label an old delayed receipt as belonging to the new session.

- Owner confirms installing the October 27 package (prepared source `285d530e`;
  installed ID not independently read back). M2 Pro works when connected after
  the native Audi map is ready. Early cold-boot CarPlay can leave VC black/frozen;
  main CarPlay/audio remain working. Replugging recovers it. Standby/wake and the
  adapter/iOS versions are not established; no new failure export is available.
- Retained vehicle logs show `sysConst(541)=2`; exact stock MU1316
  `CombiMapController` bypasses `updateFrameRate` on that branch. Luka's new
  `e085d2da` does the same. The investigation found our controller still writing
  0/30; the candidate below ports the condition. The earlier unconditional 30
  rule was not stock behavior. No encoder deadlock is proven for this failure.
- Production mirror main-loop host probe confirms the late-attach gate consumes
  two fresh frames, then the startup loop waits for another two. A quiet
  two-frame burst never reaches display creation; four reaches the fixture's
  intentionally failing backend. Preserve same-session evidence across those
  phases without accepting stale/single frames. This is a reproduced source
  defect, not proof of the M2 Pro's failed-boot packet pattern.
- Upstream native-wireless HMI gates and independent OMX-loader fixes are not
  drop-in external-adapter fixes. Keep one context owner and never silently reset
  USB/disconnect CarPlay. The initial investigation left runtime/pins/SD unchanged;
  the subsequently approved source candidate is tracked separately below.
  See `docs/input/m2-pro-startup.md` and the December upstream assessment.
- The owner approved one candidate combining startup repairs with compatible
  guidance, media/contact and day/night fixes, not native wireless, audio/input
  overhaul or geometry changes. Preserve the existing owners and settings schema.
  Complete native maneuver records use `mN_full` to clear absent fields without
  changing slot identity; their Java consumer must be shipped together.
  Missing current instructions clear to Follow on both outputs, never a later turn.
  Contact display labels cannot authorize ambiguous name-only dialing. Native
  night updates target the cluster UUID on the existing stream worker, with
  per-stream tickets and bounded retries; never globally toggle the main display.
  Cache a mode for the newest registered receiver before main-video readiness,
  but retain the existing command/readiness fences. Published route slots are
  bound to their provider; a late first provider name only enriches unknown state.
  Preserve stock media's early/same-CRC art replay; passive cards still await a
  fresh receipt after track replacement. Blink replays use the displayed explicit
  phase, not the next tick's flag or ordinary fill mode.
- The December 12 follow-up ports compatible Luka fixes from `a76f4693`, not its
  new audio/input/wireless/preview stack. Route/slot caches and final sticky
  publication now share the debounce lock across packet, timeout and disconnect
  paths. Keep transport enqueue nonblocking and avoid nesting the start lock
  inside that cache lock.
- Phone-list fragments use bounded coalescing on the existing framework tick,
  alongside subscription retry. Do not install a competing bus timer. Native
  phone text is scalar-safe and bounded to 128 bytes; keep builder capacity
  consistent. Call-state ownership remains with the existing Java/DSI path.
- PDC timeout/disconnect cleanup and APS drawer model writes use the HMI event
  thread. Recheck show generation and CarPlay state when queued work runs.
  The existing resident monitor retries failed HMI submissions after disconnect;
  never fall back to worker widget writes or add a second retry thread.
  Run those UI retries outside `RGI_LOCK`; waiting for a PDC callback must not
  block the lifecycle actor from reaching its own generation-checked cleanup.
  Start that same monitor with the always-on transport, not only phone activation,
  so stock drawer retries also work before the first session and with Master Off.
  Serialize monitor creation with the publication lock. Coalesced cleanup keeps
  timeout and disconnect reasons independently; reconnect cannot erase an
  unconfirmed-show timeout in the same generation.
  Drawer dispatch uses its Audio framework, not an active CarPlay session.
  Exact MU1316 stock identifies `dialNumber` arguments as number then name;
  retain the listener-to-worker regression and stock emergency pass-through.
- Cover-art request ownership uses active CarPlay plus TerminalMode audio focus,
  including wildcard and one-argument requests for shared list reference zero.
  Keep explicit empty/reset handling separate from stock-media cached-art replay.
  Exit-info previews use the same scalar-safe UTF-8 copier as other route text.
- Native-to-Java fixtures exercise the real snapshot listing and slot writer,
  including empty heads and same-version withdrawals. Native theme fixtures
  extract the worker's actual selection/dispatch blocks and use its real result
  handler; the post-init retirement fixture uses host GLES with no first swap.
  These are host contracts, not QNX/iOS or M2 Pro vehicle confirmation.

### Centered-panel and four-mascot trial: 2026-09-29

- After the `aac9ddb` card preparation, the owner reports it "mostly works great".
  All panel options are visible, but Audi elements cover the top/title and bottom.
  Starting already in wide AltScreen View does not open the panel even after a
  roller detent visibly zooms the map; switching View away/back makes entry easy.
  No diagnostics were exported and installed build ID was not read back.
- The next candidate shortens the panel from 420x348 to 420x288, without shrinking
  option fonts. At 1440x455 this adds 30 video pixels of clearance at both ends.
  This is a host geometry change, not a measured Audi occlusion boundary.
- MU1316 stock `updateAll()` calls private `updateMapPresentation()` and bypasses
  `setMapPresentation()`. Observe accepted Status in the existing
  `GatedCombiService` wrapper before forwarding unchanged, so startup replay seeds
  `VcPanel` even before wheel start. Do not default large-map eligibility to true
  or weaken the detent/PID/session/presentation gates. The missing replay is a
  reproduced source gap; no vehicle log confirms it caused this owner's failure.

### First live VC-panel report: 2026-09-28 evening

- After preparing the `3c3de7e` card, the owner reports the panel mostly works.
  The mascot is slightly too high; the top-right panel is clipped/covered by
  other cockpit content; scrolling feels reversed; the panel closes outright
  after a few seconds during rotation and selection, without other bad behavior.
  No diagnostic export or independent installed build-ID readback is available.
- Current source lowers mascot bottom clearance by 30%, without resizing:
  `0.70 * (ceil(videoHeight * 0.20) + 4)`, 66.5 pixels at 455 pixels high.
  The panel is centered in the video viewport; BAP positive steps move down and
  negative steps move up. See the later partial owner confirmation above.
- Host regressions reproduced two presentation races: callbacks/worker closed on
  an expired cached acknowledgement before reading fresh native status, and
  revision changes during EGL swap discarded acknowledgement of displayed frames.
  Read fresh status before expiry decisions; callbacks reject stale input without
  preempting that read. A successful same-epoch swap may acknowledge an older
  revision; selection still requires the exact current revision. Do not extend
  leases or accept new settings from stale/unseen frames to hide timing defects.
  These are confirmed code defects, not a proven diagnosis of all vehicle closures.
  Keep explicit closure reasons in logs for the next diagnostic capture.

### Returned repaired-menu trial: 2026-09-28

- The full export matches installed/card JAR pins `1799993018 324187` from
  `5a3a292`. The owner confirms menu stability, both animated mascots and full
  diagnostic export. This supersedes the unconfirmed status of those repairs,
  not the failed historical `c8ec3e7` trial. Private capture:
  `carplay-build-inputs\vehicle-menu-test-20260928-1913` (139 hash-verified files).
- Remaining owner observations: System status text overlaps the controls;
  permanent Saved text is confusing; mascots are tiny and almost entirely covered
  by Audi's full-width street/Trip bar; occasional Google Maps drift follows a
  View change and route stop/start recenters without reconnect.
- Wheel trace proves roller press/release/long states, rotation, right drawer and
  Back delivery. The owner observed short/long both toggling Road/Trip, rotation
  zooming, and right/Back controlling Audi's drawer, without affecting main CarPlay.
  Every recorded Fct54 drawer flag was false despite the visible drawer: these
  flags cannot establish exclusive ownership or dismissal. That card had no live
  VC panel; the later guarded integration has the limited owner report above.
- New source changes below are not part of the tested card. Status text now has
  an explicit native-node clip; successful saves name the setting and expire after
  five seconds without erasing Last result, failures or the reconnect requirement.
  That candidate used double-size mascots with the lower fifth of the video plus
  four pixels as trial clearance; the later report above requests lowering it.
  Neither value is a measured Audi-bar boundary.

### Failed mascot/native-menu trial: 2026-09-27 evening

- The owner reported no mascot, `CONTROL_ERROR`, and the whole main MMI including
  physical buttons freezing; an attempted diagnostic export also froze. Do not
  describe the mascot release as vehicle-working or recommend another trial
  without repairing the failures below. Mascot Off does not fix the menu repaint bug.
- The returned card still matched all 60 `c8ec3e7` package hashes. No export folder
  or summary was present, but automatic boot logs captured the failures. A private
  hash-verified copy of 126 log files is in
  `carplay-build-inputs\vehicle-mascot-failure-20260927-2235`.
  Boot names/timestamps reset to 1970 and some names were reused across boots;
  compare content to the pre-vehicle manifest rather than sorting by timestamp.
- Java logged `Cannot publish map mascot control`: `File.renameTo()` failed for
  the `/tmp` control snapshot. The mirror worker ran on the HU but logged
  `CONTROL_STALE` and repeated `STATUS_WRITE_ERROR`, not a rendered mascot.
  `/tmp` is QNX shared-memory-backed, not Linux `/tmp`; host rename success is not
  proof that the HU supports the snapshot publication mechanism. The native
  status error lacks errno/stage detail, so do not invent its exact syscall cause.
- In boot `boot_19700101_000006_380970`, the J9 process logged eight
  `EGL_BAD_CONTEXT` events on TID 97, independently named `carplay-settings` by
  heartbeat logs, and a `ScreenWidget#paint` illegal-state error. This is strong
  evidence for the whole-MMI freeze, not merely a mirror-side drawing failure.
- Exact-stock bytecode confirms `triggerRepaint()` -> `doCheckedRepaint()` ->
  `RootWindowQNX.repaint()` -> `paintGUI()` is synchronous. Never call widget
  repaint/rebuild from settings/action workers. Dispatch coalesced updates onto
  Audi's HMI event thread, gate them by the connected menu generation, and keep
  widget-tree mutation out of an active paint traversal.
- The action helper logged exit 1, but its detailed output was logged at INFO and
  then deleted; normal verbosity did not retain it. Preserve bounded failure
  diagnostics at error severity and include them in export coverage.
- Existing host tests missed both the HU filesystem behavior and native graphics
  thread affinity. Add explicit regression coverage before rebuilding. The exact
  installed JAR build ID was not captured; installed mascot artifacts and execution
  are established, while the card package identity is independently verified.

### Platform-contract corrections after that trial

- The `5a3a292` trial above confirms the menu/mascot/export repairs for the reported
  use. The failed `c8ec3e7` card package must not be confused with corrected source.
- Native menu notifications use stock `RunnableEvent` and the HMI
  `EventDispatcher`; coalesce per connected-menu generation. Never rebuild in
  `managePaint`, or repaint during a row's failure callback. Queue cleanup too.
  Strict native-constructor tests alone do not establish thread affinity.
- The vehicle has an existing `/ramdisk` QNX4 RAM filesystem. Atomic volatile
  snapshots belong there: mascot control/status, supervisor owner, receiver
  session, renderer PID, mirror health and operation-lock boot token. Keep all
  producers, readers, status/export and cleanup paths aligned. Do not fall back
  to `/tmp` rename, delete-before-rename, persistent flash, or runtime remounts.
- Ordinary `/tmp` logs use bounded copy/truncate rotation, not rename; archive
  failures must leave an explicit diagnostic rather than allow unbounded growth.
  Persistent preferences and cover-art publication are on regular filesystems
  and retain their atomic rename contracts.
- Mascot status-write diagnostics include stage/errno/path and throttle identical
  failures to 30 seconds. A blocked control worker must lose its render-side
  lease after one second; a live video stream cannot keep a stale selection alive.
- Retain failed action output at ERROR and in a bounded private failure log,
  including timeouts/nonzero exits. Full export includes it and rotated logs;
  summary export must not leak that detail.
- Regression fixtures explicitly reject `/tmp` rename/move, exercise actual
  stock `RunnableEvent`s, stale queued generations and a stalled control reader.
  Linux `/tmp` success is not evidence of the QNX shared-memory contract.

As reported by the owner on **2026-09-27**:

- Navigation text and next-turn distance **work in the car**.
- Google Maps centering is **intermittent**: the first one or few navigations can
  be centered, but subsequent navigation can become off-center again. The exact
  trigger/pattern is unknown. Earlier feedback said Apple Maps did not have this
  offset problem.
- The last SD package prepared before this test was `cb64eee`. The installed build
  ID was not independently read back in the report. Do not attribute this feedback
  to the later native-menu/recovery builds.
- `21d5b20` was built and pushed, but was **not copied to the SD or tested in the
  car** during the initial implementation session. Native MMI drawing, knob/Back
  behavior, QNX settings persistence and wireless-adapter behavior remain unverified.

### Layout request lifetime correction: vehicle confirmation still required

On 2026-09-29 the owner identified a repeatable Google Maps offset trigger:
physical MENU to Audi's main-MMI interface, then return to CarPlay. This is
distinct from the VC View button and RGI `visible_in_app`. The candidate observes
accepted debounced AP 1002/1001 in `ExternalEventsListener`, excluding the existing
partial-OPS suppression branch, and coalesces one cached-session layout request
after a 350 ms return settling delay. Capture receiver/module identity before
debounce; reject stale events. Initial/duplicate activation is not a return.
This is not phone-side SCREEN ownership confirmation, and its centering effect
still needs a parked vehicle retest. Do not change stock resource arbitration.

The earlier implementation sent `CMD_ALT_UICTX`/AirPlay `showUI` only on a
video-ready edge. `AltScreenCluster` now observes live RGI independently of the
primary `RouteGuidance` listener, so map-only mode also gets route reapplication.
The existing screen worker drains coalesced video/route/View requests, gated by
receiver connection and module generation; callbacks do not read files or write
sockets. Keep this separate from `ScreenModule.setNavActive`: that is the BAP
presentation latch, not route identity, and can stay active across route changes.

Reapply the session's selected URL on entry into settled route states 1/6,
changed `route_generation` while settled (native debounce can hide route end),
or a changed reported source while settled. Do not treat distance, maneuver,
`visible_in_app` or duplicate replay as new routes. No successful request is
resent by a timer. Cache the URL per receiver connection so new preferences
still require reconnect, including across video/module restarts.

The repaired-menu export contains View-size edges without layout requests, matching
the owner's remaining drift trigger. Source now records actual Fct54 size changes
after the stock callback, ignores the initial/duplicate state, and waits 350 ms
after the latest edge before draining one coalesced request. This is an event
settling delay, not periodic reassertion. Its centering effect remains unverified.

`AltScreenLayoutLifecycleTest` uses real bus frames and delayed settings reads;
`AltScreenContextTest` exercises the actual context worker. Host verification
does not establish Google Maps behavior. The request-lifetime gap is real;
whether it caused the observed offset remains a **vehicle-unproven hypothesis**.
See `docs\input\steering-wheel.md` for the parked acceptance sequence and logging.

Compare a centered first route and off-center later route in the same connection:
app/iOS versions, route changes, video readiness, `showUI` events and raw cluster
video versus final crop. Capture while parked and retain private data locally.
Do not assume every app/route change tears down Type 111. Do not spam `showUI` on
a timer without evidence, or globally shift/crop the map and spoil Apple Maps.

The top preset requests
`maps:/car/instrumentcluster/map?maneuverLayout=topaligned`; it is not a direct
vehicle-marker positioning API. Preserve explicit right/no-ETA/original preferences.
The original AltScreen preset explicitly stores the base `/map` URL.

## Architecture and invariants

- Allemon's placement/view-area changes are integrated while retaining the
  normal-MMI touchpad option and exact MU1316 native-menu build guard. Do not
  reintroduce upstream's unconditional touchpad removal or MU1003 source rewriting.
  Displayable 3 placement must withdraw when video is inactive. Read the bounded
  shift configuration on the worker: equal size and coarse QNX timestamps do not
  prove equal contents. The RGI hook precedes the AltScreen hook in receiver
  preloads so view-area interception can wrap the returned display dictionaries.
- Java HMI is long-lived; `CarplayBus` is the server on loopback **19810** and the
  native hook is its client. `RendererServer` is the Java server on **19800**;
  `maneuver_render` is a restartable native client.
- Renderer commands are fixed **48-byte packets**. Update both Java/C definitions
  and `scripts\check_local_protocols.py` together.
- `ClusterStateController` is the sole cluster-context writer; `ScreenModule`
  is its worker-free Q5 feature facade:
  **81** = custom maneuver/backings over CarPlay video,
  **80** = custom maneuver/backings over the Audi map,
  **74** = released/stock context. Do not add a competing `dmdt` context writer.
- Custom displayable **98** is shared with stock backings **101/102**. Restore the
  stock backing state when releasing control.
- Renderer source is **328x181**, including the final ECC row. Default popup crop
  is **59,27,210x153**; Sport in-tube can use **328x180**. Read live layout/stage
  through `ClusterLayerController`, not guessed offsets.
- VC FctID **54** is authoritative for stage and **44** for visibility. The Audi
  View button does not reliably emit every model event on Classic.
- The Sport map offset **-476,0** applies to map planes, **not** the KDK panel.
  See `docs\cluster\kdk-geometry.md`; do not compensate for stale state with offsets.
- `smartphone_integrator` owns the receiver PID/USB lifecycle. The wrapper must
  **exec** `dio_manager`, not leave it behind a shell parent. Renderer monitoring
  must not reset USB/OTG, kill the main receiver, or shorten SI's stock retry policy.
- Gate asynchronous work by connection/lifecycle generation. Do not perform
  blocking socket/file/process work on stock HMI/BAP callbacks.
- Accepted maneuver/CLEAR commands are ordering barriers. Coalesce progress/labels
  only within their maneuver; replay independent settings after reconnect. Only
  cache successful enqueue operations.

### Distance/road overlay

- Numeric distance is not part of the old 3D arrow renderer. Native BAP distance
  labels can be hidden by cockpit policy. The custom footer avoids that dependency.
- Use the current maneuver's distance and stock `BAPDistanceFormatter`, including
  imperial and quarter-mile encoding; do not substitute destination distance.
- Text priority is exit/signpost, next road, then maneuver name. Never substitute
  the current road for absent next-road text in this footer.
- `CMD_ROUTE_LABELS` is `0x0f`: one atomic distance/road snapshot. `CMD_DISPLAY_OPTIONS`
  is `0x10`: live distance/road/lane/progress visibility, large text and scrolling.
- UTF-8/NFC and grapheme-safe clipping happen before transport. Road text is bounded
  to **32 UTF-8 bytes**. Scrolling displays that bounded label, not an unlimited name.
- Embedded font: **999 DejaVu-derived glyphs** (Latin/Greek/Cyrillic/punctuation).
  Unsupported names are omitted with a diagnostic, not fabricated or transliterated.
  The richer native BAP text path remains intact.
- Retain `maneuver_render\LICENSE.DEJAVU` with renderer distributions. No runtime
  font library or extra font asset is needed on the HU.
- Reserve footer/lane space and invalidate framing caches when visibility/layout
  changes. For previews, invalidate maneuver masks after changing maneuver geometry;
  otherwise different test cases misleadingly show the previous arrow.

### Native MMI menu

- Entry: **NAV -> right drawer -> Navigation settings -> Carplay Altscreen**.
- The experimental VC panel now links through the mirror-only overlay library
  (`libcarplay_mascot.so`) and uses the shared SettingsRuntime save path. Per the
  owner's explicit choice, long-press is enabled by default, not session-opt-in.
  It requires large-map View, live CarPlay video and a BAP zoom detent after each
  session/drawer/tab takeover to establish eligibility. It is not an OEM drawer
  entry, supports no Audi-map-only surface, and has only partial owner confirmation.
- `VcPanel` arbitrates press/hold/release, uses BAP scale as the sole movement
  source and restores parent focus. Ordinary Road/Trip now toggles on release.
  The opening hold/release must never select a row. Native drawer/tab/View,
  parking intent, lifecycle changes and renderer failure withdraw input ownership.
  Closing/hidden/unacknowledged panels must never accept a new setting change.
  Filter the owned wheel Back gesture's normalized main-CarPlay copy through
  release, even if Back closed the panel. Never suppress the centre-console Back.
- Panel control/status use strict `VCPANEL1` snapshots under `/ramdisk`, tied to
  mirror PID, opening epoch, revision and receiver connection. Control lasts
  600 ms; the native control-worker lease is at most 400 ms. A 300 ms presentation
  lease advances only after a successful real EGL swap. Select requires the
  exact displayed revision; a worker/status heartbeat is not presentation.
  Pending newer revisions must not invalidate a same-epoch frame actually swapped.
  Read fresh renderer status before expiring Java's cached acknowledgement.
- Native CPU painting happens outside the render mutex; metadata exchange does
  no I/O. Repaint on a readiness re-entry even when epoch/revision are unchanged:
  otherwise a transparent initial buffer can be incorrectly acknowledged.
  Validate a fresh texture allocation before acknowledging changed UI pixels.
  Test the real 1440x455 EGL composite, not only model geometry or status strings.
- Only the mascot choice page expands to 640x288 for a right-side focused animated
  preview; ordinary pages stay 420x288. Previewing never saves. Sample frames on
  the existing 100 ms worker, share immutable decoded assets, and track image
  serial separately from input revision. Fresh texture validation must precede
  acknowledgement, including same-revision animation and readiness re-entry.
  Keep PREVIEW IDs/limits aligned in Java/C and `check_local_protocols.py`.
  Horizontal Audi-layer clearance still requires a parked check.
- MU1316 raw MFW keys: roller 40, cancel 41, side-menu left/right 99/100.
  Raw state 2 is **double press**, 3 is long press (4/5 further long states).
  DSI observation and BAP drawer-open flags do not grant exclusive wheel input.
  Existing MFW DDS_SELECT suppression protects CarPlay only, not native VC UI.
  The local router gates project actions; native coexistence still requires
  parked verification. See `docs/hmi/vc-quick-settings.md`.
- Road/Trip and CarPlay zoom are project-controlled actions, not evidence that
  arbitrary VC-local input must first be globally grabbed. Raw state 1 calls
  `ScreenModule.onSteeringWheelOkPressed` -> `RouteGuidance.requestInfoModeToggle`;
  it previously fired before a long hold was recognized. The router now defers
  the short action until release and suppresses the opening gesture's release.
- Zoom enters our `ScreenCombiBAPListener.setMapScale`: it calls the CarPlay zoom
  handler and then stock zoom. Exact MU1316 stock code mutates map context 400476/
  auto-zoom before protected `updateMapScale()` reports the scale. A local menu
  router can bypass both zoom actions but retain the current-scale status reply.
  An exact-stock host regression exercises this seam without a MapManager,
  proving no stock zoom delegation while still sending the scale status.
  This is not yet a vehicle-tested menu interception.
  Use one movement source: raw encoder and BAP scale duplicate detents with
  opposite signs in the returned trace. Native drawer/focus and dismissal are
  separate remaining gates, not proof that these two project actions cannot be gated.
- Screen **400102**, factory method
  `NaviScreenBag8.mAPOPTNAVIGENERALSETTINGSMAIN`.
- `tools\PatchNavigationSettings.java` validates the exact private stock class hash,
  then makes four constructor/type substitutions. It does not rebuild a decompiled
  OEM factory. Wrong firmware/input must fail, not bypass the guard.
- Private references/decompiled classes live in
  `E:\Projects\carplay-build-inputs\mmi-reference`, outside this Git repository.
  The woven OEM class goes only into ignored build output.
- Reuse native widgets/fonts/focus and preserve OEM rows/model bindings. Hide those
  rows only while our submenu is open. Keep action labels and reconnect state truthful.
- Main-MMI `MenuModel.Page` separates titles/information from actionable rows.
  Normal pages use physical Back only, with no explicit Back row. Confirmation
  pages retain Cancel as the default. Every selectable option has native infoline
  help; keep save failures and reconnect notices in the separate feedback layer.
  `CarplayMenuChrome` uses the existing title bar and a non-menu native label;
  restore the original title models/bounds on exit and hide/reuse the label on disconnect.
  Stock `AbstractWidget.propagateDisconnecting()` caches the child count; removing a
  sibling during teardown can throw or skip OEM widgets. Attach sibling widgets only
  in queued HMI refresh, never during stock tree connection.
- Stock `MultiLineLabelRendererHigh` defaults to no wrapping; select
  `StringUtility.WRAP_MODE_STANDARD`. It applies `maxLines` before `firstVisibleLine`.
  For complete status paging, keep `maxLines=0` and window the wrapped lines afterward;
  use native font/row measurements and an explicit native-node clip. Stock drawing
  tests each line's origin, not its full glyph bounds. Clip the label subtree to
  its own rectangle while inheriting ancestor clipping; a widget-height assertion
  alone did not catch the vehicle's System-status overflow.
- Native radio rows compare their model value with their widget ID, not Boolean 1.
  Preserve focus by action/setting identity, not by the switch's changing value.
  Presentation tests use simulated font metrics; they are not Audi graphics validation.
- Preferences: `/mnt/persist/var/app/carplay_altscreen/preferences`, strict complete
  versioned schema shared by `Preferences.java` and `carplay_settings.sh`.
  Save atomically with sync; invalid data takes the safe disabled path.
- New saves use format 6 (26 settings); accept complete formats 1 (16 settings),
  2 (20 settings), 3 (21 settings), 4 (23 settings) and 5 (24 settings), with their
  original value bounds. Format 5 retains the badge choice as Off/our badge.
  Older files default the badge Off for formats 1-4, cards Off for formats 1-3
  and mascot Off when absent. Formats 1-5 retain always-real arrows and derive
  phone ETA from the old layout: Hide for layout 2, App default otherwise.
  Never accept mixed/incomplete schemas. Reads do not migrate
  files on disk. Presets compute effective values without overwriting Custom;
  an individual appearance edit materializes the active preset into new Custom.
- The lower VC information bar is FctID 19, not the small renderer footer. Its
  current-road choice must not alter the footer's next-road-only policy. Timeouts
  apply to the nondefault page after successful publication; Keep survives View,
  but route/session boundaries reset to the configured default.
- Destination-zone data uses native/Java bit 22 and signed minutes; unknown is
  32767, never -1. Reset on route generation, destination replacement without a
  new zone, hard clear and disconnect. Only arrival wall clocks are shifted;
  duration stays UTC-based. The two-byte BE interpretation is host-tested, not
  phone-capture-confirmed; see `docs\rgd\rgd-tlv.md`.
- Manual layout reapply uses only the current connection's cached URL and the
  generation-checked bus queue. No preference lookup, shell helper, video restart
  or reconnect; queued is not phone-confirmed and does not prove recentering.
- Production preference singleton construction is non-I/O; the worker loads it.
  UI/model callbacks read snapshots and queue changes, never wait for persistence.
- Separate preference and action workers: an export/restart must not stall preference
  updates. Bound queue/process waits and surface failure. Busy includes queued work;
  dequeue and mark-busy happen under the same lock, without a false-idle gap.
- Master Off releases Java cockpit modules live and clears project preloads/skips
  the monitor on the **next CarPlay session**. It is not an uninstall.
- Audi-map mode's next session retains RGI but omits the AltScreen preload.
  Switching back from such a session needs reconnect.
- `/ramdisk/carplay_menu_session` and `/ramdisk/carplay_supervisor.owner` distinguish the
  requested preference from the actual receiver session. Do not report a stale
  process/session record as active.
- Reset preserves master enable state, Audi settings, pairing and installation.
- Summary export is separate from confirmed private full-log export. Actions are a
  fixed allowlist, not arbitrary shell commands. Missing runtime helpers are errors.
- Full design/limitations: `docs\hmi\carplay-settings.md`.

### Passive map cards

- Now Playing and Trip are independent default-Off live settings, on displayable
  3's existing mirror canvas only. Keep their left-side video positions fixed
  across View changes: the owner's requested behavior is downstream Audi dial
  occlusion, not responsive movement inward. The owner accepted provisional
  placement pending parked calibration; no exact dial mask is established.
- The owner's 2026-09-30 in-car photo shows music/Trip cards and a mismatched
  artificial dial cutout; it does not independently identify the installed build
  or establish scrolling/lifecycle behavior. The approved replacement is a
  230x256 frame at `(119,70)`: expand left while retaining the old right edge
  at x349, with a straight, opaque-black lower base instead of any dial cutout.
  Only the old mirrored KDK content reference `(139,110), 210x153` is source-backed;
  it is not a measurement of the complete Audi frame. New placement/skin remain
  photo-derived and need parked confirmation. Never move the right RGI planes.
- Cache the procedural RGI-inspired frame on painter initialization: top/left
  highlights, dark inner/right/bottom bevel, shaded cap, separators and a bounded
  soft shadow. Mirror the outline, not the lighting direction. The six-pixel
  transparent pad is texture space, not a position shift: draw its 242x268 image
  at `(113,64)` so the frame remains at `(119,70)`. No per-scroll-frame blur or
  overlay-owned EGL swaps. Both Off removes the frame and shadow; single-section layouts
  retain the same frame. Center header ink in the flat cap, not its baseline.
- The later owner photo exposes an overly steep outer corner. Use a 90-pixel
  run with the unchanged 44-pixel cap height (26.1 degrees), not the old 70-pixel
  run. Share the contour across clipping, coverage, bevel and shadow; recenter
  the title in the remaining flat cap. This approximates the native right card
  from the photo, not a calibrated physical-border angle. Keep body/placement fixed.
- Card CJK SC is a card-only SIL OFL fallback generated from hash-pinned Noto Sans
  CJK SC. Its 29,487 BMP glyphs use 4,430,153 read-only bytes and no decoded heap
  atlas. Keep the generator, source hash and font license with distributions.
  Missing glyphs become a visible square with a diagnostic, never a blank mixed
  title. The maneuver footer retains its separate font/unsupported-text policy.
- Keep Trip's heading separate from its smaller Estimated progress caption,
  directly above the bar and aligned with the ETA/time left edge. Unknown
  progress hides both caption and bar. Fit long-value fallback rows above the
  caption; never use the black lower base as extra text space behind Audi's dial.
- Overflow title/artist scroll independently at 20 pixels/second with 1.8-second
  endpoint pauses, clipped per line. Advance on the existing worker's monotonic
  clock; repaint only changed content/offsets, without overlay-owned swaps. `CARDS3`
  carries an observed-track revision so album-only or transport-clipped label
  changes can reset both lines, unlike artwork/playback/Trip updates. It is not a
  phone track ID. Re-enabling media and lease/readiness recovery reset scrolling.
- Trip progress is a labelled estimate from the first positive remaining distance
  observed for this connection/route, not total original journey completion.
  Clamp 0..100%; hide without a valid baseline/current distance. Added distance may
  move it backward. Reset on receiver/route-generation/destination/source boundaries
  and route end, not on toggles, View or main-MMI changes. Reuse BAPBridge's unit,
  arrival-zone and duration formatting without initializing BAP or a renderer.
- Capture phone media through the existing always-registered caching listener,
  not the audio-focus-dependent native-media listener. RGI has an independent
  observer so map-only mode still gets trip data. No callback I/O. Clear prior art
  on track replacement and await a fresh event; cover-art events have no track ID.
  The original `crc` is over the source JPEG/PNG, not the converted output.
  Cards validate the additive `png_crc` over the published PNG bytes; never
  substitute the original CRC or let Java/GL callbacks decode artwork.
- Storage deduplication must not suppress a fresh artwork receipt event; repeat
  the cached PNG CRC under the generation/publication lock without decoding again.
  Pending early media belongs to its receiver generation (or the first eligible
  receiver if none exists yet); source departure discards it.
- Native destination/source boundaries clear absent travel fields before full
  snapshot merge. Emit explicit unknown values so consumers cannot restore old
  ETA/distance/duration. `time_remaining_sample_ms` is the original realtime
  receipt, retained on replay; translate its age to BAP UTC, never refresh it
  from duplicate snapshots. Invalid explicit timestamps clear duration.
- Deferred route-zero acceptance and its nonblocking bus enqueue share the
  debounce lock. A thread-safe queue alone does not prevent an older timeout
  from overtaking a newly accepted active route.
- Source-idle overlay redraws belong to the mirror's one presentation loop,
  through an I/O-free weak overlay query. Changed cards/expiry/VC acknowledgement
  use at most 10 Hz; an active mascot permits a 33 ms interval. Clear only after
  successful swap. Count cached redraws separately from source presentation so
  local animation cannot hide stalled phone video from recovery.
- Only the settings worker publishes bounded `CARDS3` snapshots on `/ramdisk`,
  tied to mirror PID, receiver generation and expiry. Native workers read/paint;
  render callbacks must remain I/O-free. Passive cards never own inputs.
  CONTROL_PUBLISHED is not proof of visible pixels. Their control file contains
  metadata; diagnostic summaries expose only presence, never text.
- Native arrival validation must accept actual BAPBridge 12/24-hour output and
  its ` dest` suffix, not just five-byte `HH:mm`. The earlier parser rejected
  otherwise valid complete card snapshots. Keep Java-formatter-to-native
  fixtures; host rendering/fixture success is not vehicle confirmation.

### Speed-badge data-source investigation

- Exact MU1316 has numeric speed in `DSICarVehicleStates` attribute 14:
  `DynamicVehicleInfoHighFrequent.vehicleSpeed` and `realVehicleSpeed` are
  `CarBCSpeed` values with independent value-state and units. Valid value-state
  is 1; speed units are 0=km/h, 1=mph, unlike `metrics.Speed`'s 1/2 enums.
  Do not assume either field matches the cockpit number until compared on-car.
  Stock `AbstractMenuStateComponent` changes `setCarMenuState` with Car-menu
  visibility; whether the numeric feed continues in CarPlay must be measured,
  not worked around by overriding that stock state.
- `DSITrafficRegulation` attribute 3 provides current signs and
  `highestPrioritySpeedLimit` with value/type/unit. Advisory speeds, country
  defaults and upcoming-route signs are not necessarily the current legal limit.
  `DSICarDriverAssistance` TSD signs also carry effective/source/unit flags and
  conditional-sign data; their presence in the JAR does not establish fitted
  recognition hardware, feature enablement or live sign delivery.
- Keep subscription dependencies separate from DSI service registration. The
  North American 2020 Q5 manual distinguishes camera/navigation-based sign
  recognition (pp.114-115) from traffic-light information, which can be unavailable
  after subscription expiry (p.116), and online traffic requiring Audi connect
  Infotainment (pp.208,234). The sign-recognition section does not list a connect
  subscription prerequisite; that is not proof of this unit's fitted/enabled
  feature or usable offline limits. `NAVDBRAWDATA`/`VZO_OFFLINE`/`VZO_ONLINE`
  source enums and TSD camera/database/fusion flags are not entitlement checks.
  Observe effective source/validity under the actual configuration; never
  promise subscription-free limits or toggle/enable paid services to obtain them.
- Prefer an independent passive DSI listener. Stock `requestCurrentSpeedLimit`
  can enable traffic-regulation info when disabled; it is not a read-only poll.
  `registerCurrentTrafficSignObserver` replaces one OEM observer, not a multicast
  list. Cached limit getters do not establish freshness or clear on invalid
  callbacks. Do not change Audi settings/coding or start native route guidance
  merely to populate this badge.
- The September 28 export confirms registration of all three DSI services, not
  valid numeric/sign payloads. Known decoded CarPlay RGI has neither value;
  native limits would be Audi-derived, not Google's. Private exact-stock evidence
  is in `carplay-build-inputs\speed-source-study-20260930`. The opt-in passive
  `SpeedSourceDiagnostics` now follows verified receiver-session Verbose logging.
  Normal with badge Off/unknown session/Master Off/disconnect withdraw its independent instance-0
  listeners. Source generations reject late callbacks; invalid updates clear
  the prior sample. Callbacks never access files or serialize arbitrary DTO text.
  Worker samples and bounded sign-transition events use the existing private
  Java log/full-export path; counts/ages are observations, not freshness proof.
  That diagnostic-only build had no badge; the later capture below establishes
  delivery, not a complete source-selection or warning policy.
  See `docs\input\speed-source-test.md` for the parked/normal-drive/export plan.
- The October 1 return matches installed/card JAR pins `3475735160 360325`
  (`60eb66c`). Owner reports CarPlay foreground with Car menus closed and no issues.
  Private capture `carplay-build-inputs\vehicle-speed-test-20261001-2206` contains
  166 hash-verified files; compare with the pre-test manifest to exclude older
  exports and reused 1970 boot names. The retained probe tail confirms numeric
  metric speed and map-/camera-marked sign delivery, not just DSI registration.
  Moving speed callbacks are about 20 Hz; stationary gaps exceed ten seconds.
  `vehicleSpeed` is integer-valued and `realVehicleSpeed` fractional; neither has
  been independently compared with the physical cockpit number.
- TrafficRegulation's positive conventional limits report `NAVDBRAWDATA`; later
  an accepted callback carries `limit=-1`, no sign and an imperial unit enum.
  Treat that as unknown/clear, not a real unit change or a reason to keep the
  previous limit. Additional-sign enum 256 means NA/initial/error, not explicit
  empty 257. Long unchanged limit intervals are observed; do not reuse numeric
  speed freshness rules for signs or infer indefinite validity from a heartbeat.
- TSD slot 1 reports camera/database signs but `signEffective=false` throughout,
  and the owner saw no native speed-limit signs. TSD later reacquires a camera
  value while TrafficRegulation remains unknown. Do not bypass this unresolved
  applicability flag or use an automatic camera fallback for a red warning.
  Slots 4/5 and system messages returned invalid status; repeated snapshot lines
  are not repeated failed callbacks. Initial/Normal-mode teardown is absent from
  the exported tail. Source availability is not proof of posted-sign accuracy,
  complete offline entitlement, or displayed badge behavior.
- Public `TSDSignInfo` decompilations have a six-argument constructor that defaults
  `signEffective` false, but their serializers also explicitly receive/transmit
  the flag. Neither constructor defaults nor absence of indexed UI consumers
  proves the flag is unused on MU1316. Public research found no authoritative
  semantic/version contract; do not treat its name alone as an applicability
  specification. Source links and qualifications are in the speed test document.
- Exact MU1316 follow-up scans all 30,543 stock classes: direct flag references
  occur only in the DTO and serializer. Reply method 185 -> nested serializers ->
  dispatcher attribute 38 passes the explicitly decoded flag unchanged; the
  six-argument defaulting constructor is not the receive path. A strict host
  probe delivers both values with status 1/129 (confirmation bit stripped).
  Stock Audi sign callbacks are logging stubs, not a false-flag veto. This proves
  Java transport behavior, not native producer semantics or cluster-ECU policy.
  Do not require true solely from the parameter's name, or declare false safe
  to ignore. Exact bytecode/probe evidence remains private under the speed study.
- The owner approved an experimental camera-first badge and red speed text against
  either camera or map selection. Do not gate on `signEffective`, whose native
  semantics remain unresolved. `SpeedSourceDiagnostics` shares its passive
  listeners with the default-Off badge in Normal logging, without numeric logs.
  Camera-only NAR speed signs need accepted validity, positive values and no
  unresolved conditions. Conflicting camera slots are ambiguous; fallback uses
  TrafficRegulation's prioritized conventional limit, never advisory speed.
  No-sign/invalid/source/session transitions clear state; explicit TSD Off/blind
  clears camera candidates. Do not impose the speed sample timeout on quiet signs.
- Use `vehicleSpeed` and its own unit/value-state, not `realVehicleSpeed` or
  metrics.Speed's different enums. Moving samples expire after 2 seconds; exact
  zero has a bounded 15-second lease for the observed parked cadence. Convert
  limits to the displayed speed unit, round both, and compare the visible integers:
  equality/unknown never red. `CARDS3` carries speed expiry so stale publication
  cannot refresh it. Rendering remains worker-painted, mirror-only and swap-free.
- The badge is 138x72 at (920,115) in large-map View and (805,115) in large-dial
  View, independently of fixed left cards. Observe accepted Fct54 Status in the
  existing GatedCombiService seam, including initial replay; unknown uses inset.
  This is approved photo-mock geometry, not measured vehicle clearance. Host
  regressions cover actual EGL pixels/leases and exact-stock DSI delivery; the
  badge and any later OBD recognition activation need separately labelled car trials.

### Optional map mascots

- Optional map mascots belong inside displayable 3's existing video canvas, not
  in FctID 19's text-only bar or displayable 98's small maneuver panel. Do not
  invent displayable IDs. `libcarplay_mascot.so` interposes EGL only in the mirror
  sidecar; preserve its explicit isolation from receiver preloads.
- Mascot control is a worker-written `MASCOT2 <selection> <pid> <expiry-ms>` RAM
  lease, bound to the current mirror and video-ready marker. Asset/control/status
  file I/O stays on workers, not HMI or GL callbacks; no overlay-owned swaps or stall masking.
  Keep Off a no-GL path, restore caller state/alpha, and clear cached GL names on
  context destruction (EGL handles can be reused).
- Build local 0..16-entry packs with `tools/prepare_mascot_pack.py`; keep third-party
  artwork/derived PNGs out of Git. Explicit `MASCOT_PACK` must match Java build and
  SD staging. JAR choices/catalog, generated shell bounds and MASCOT02 atlas are
  one checked package. Default builds contain no artwork but retain a valid empty
  atlas and the VC library preload. `create_example_mascot.py` generates original
  CC0 geometric artwork; public host suites require no private assets. Native
  build output and generated atlas are both required at SD staging, included in
  both checksum manifests and the installer's explicit mirror copy list.
  Retained local inputs are `carplay-build-inputs\mascot-assets\raccoon.gif`,
  `nian.gif`, `capybara.gif` and the locally converted `lizard.gif`;
  source URLs/hashes are recorded privately,
  without retaining signed URL query tokens. No artwork redistribution rights
  for the modified atlas are asserted. The 2026-09-29 review verified the exact
  Capybara source as EiBBiT's DeviantArt deviation 933711073, licensed CC BY-NC-ND
  3.0: unchanged noncommercial sharing with attribution is distinct from the
  background-edited sprite. Raccoon/Nian permissions remain unverified; the
  Lizard reel uploader is confirmed but no distribution grant was found.
  Keep primary evidence and qualifications in `docs\hmi\carplay-settings.md`;
  do not treat search-suggested creators or another reel's terms as exact proof.
- The private `mascot-assets/pack.json` preserves IDs Off=0, Raccoon=1, Nian=2,
  Capybara=3, Lizard=4; the Windows Java/SD adapter regenerates and explicitly selects
  it. Public packs use array-position IDs: append without reordering to preserve
  selections; choose Off before pack removal/replacement/downgrade. Keep Java choices,
  shell validation, native control bounds/atlas count and diagnostic state
  allowlists aligned. Format-3 preferences retain all existing values; an old
  build may reject newer values, so choose Off before an intentional downgrade.
  SD staging rejects mismatched/legacy-only packs. Capybara uses its four original frame delays, exterior-white removal,
  the common size/clearance, and initially leftward travel to match its artwork.
- Mascots now turn at both video-viewport edges, with their full canvas inside
  the viewport when it fits. Preserve 48-video-pixel/second travel, original
  frame order/timing and horizontal reflection on the return leg. Raccoon starts
  rightward; the other three start leftward. The shared VC image draw must remain
  centered and unflipped. With no horizontal travel room, center/clip without
  modulo-by-zero. Host pixel/edge tests do not establish physical cockpit bounds.
- The owner's private `lizard.mp4` is a 30 fps blue-background clip. Convert frames
  66..85 with `tools/build_mascot_video.py`, key `0044b8`: 20 frames, 670 ms after
  GIF timing quantization, fixed union crop, original white eyes preserved. Keep
  both video/GIF and conversion provenance private. This is chroma keying, not
  arbitrary-video segmentation; native playback still uses only the RGBA atlas.
- Normalize external asset padding using one alpha-bounds union per animation,
  never per-frame cropping or forced foot alignment: preserve hopping. Host
  measurements at 80-video-pixel canvas height (alpha >= 128) give extra bottom
  gaps of Raccoon 0..28, Nian 0..2, Capybara 0..12, Lizard 0..2 pixels. These are
  pose differences after padding removal, not measured Audi-bar geometry. Keep
  the requested 30% base-clearance reduction; do not double-compensate raw GIF
  margins already removed by the atlas builder.
- Generate mascot pack textures directly from the source at 80 pixels high,
  not at 40 and then enlarge them. Preserve the old rounded display width and
  80-pixel footprint. Map and VC preview share the texture-to-display scale;
  80-pixel MASCOT02 textures draw 1:1, legacy <=64-pixel textures retain 2x.
  Keep native dimensions bounded (new width <=256) and total atlas <=16 MiB.
  Legacy MASCOT01 generation remains 40 pixels for compatibility fixtures.
  Rebuild the native library, pack and catalog-pinned JAR together; old libraries
  reject the larger textures. Real GLES one-pixel detail and unchanged geometry
  are host checks, not vehicle-quality confirmation.
- `scripts/test_mascots.sh` covers real host GLES/state/failure/interposition
  behavior and synthetic video conversion. The host suite needs FFmpeg and Pillow;
  local image `mib2-mascot-video-test` extends the GLES test image with FFmpeg.
  View its previews. This is not verification of QNX EGL interposition,
  vehicle placement, or the complete on-vehicle decoder/graphics path.

### Diagnostics and recovery

- **EXPORT DIAGNOSTICS ONLY (no restore)** must write only a new SD export directory,
  not stop/restart/uninstall/remount/change the installed system.
- Export folder: `MMI-Cockpit-Carplay\logs\exports\export_<timestamp>_<pid>`.
  Selected summary fields are separate from raw `private\` log tails, capped at
  **256 KiB per file**. Raw logs are **not anonymized**. Never upload automatically.
- **STORE LOGS + RESTORE** really restores; do not use it to gather logs while
  preserving the installation.
- Mirror startup waits asynchronously for Java context readiness; it must not delay
  the main receiver. Initial delayed launch uses guarded same-session recovery so
  an earlier stream request is not missed.
- Freeze detection requires advancing input counters and calibrated presentation
  telemetry. No input, missing telemetry, or a stationary map is not proof of a hang.
- Identity-check a specific PID before signaling; bound `pidin`. Respect explicit
  stop, newer generations and retry limits. Exhaustion must withdraw stale readiness.
- Keep recovery preferences out of the initial-launch gate: disabling automatic
  recovery must not prevent normal startup.
- Restore launcher configuration and verify it **before deleting files it references**.
  Keep recovery scripts/pending state on cleanup failure. Sync/remount failures must
  not produce a successful installation result.

## Builds: use the working path, not already-failed approaches

### Private inputs

- The real stock `lsd.jxe` is required; the old AltScreen patch JAR is not a substitute.
- Existing durable input: `carplay-build-inputs\MU1316-stock\lsd.jxe` and
  `MU1316-P5145-stock.jar`. The conversion contained **30,543 classes**.
- Converter: `carplay-build-inputs\jxe2jar`. Build classpath uses its `out\` JAR,
  OSGi framework **1.10.0**, tracker **1.5.4**, and ASM **9.7** jars under
  `tools\uninline\lib`.
- Use the base conversion for executable ABI checks. The un-inlined `*-final.jar`
  pipeline is intended for decompilation and can alter synthetic/private accesses.
- Converter needs Python **3.10+** (`match` syntax); the local converter image uses
  **3.11** plus its declared `bitstring` dependency. QNX image Python 3.9 is insufficient.
- Do not change sparse-checkout configuration while conversion writes inside the
  checkout: it removed the ignored `out\` directory during an earlier conversion.
  Keep the durable converted JAR outside the converter checkout, then copy it to `out\`.
- If inputs are missing, ask for the owner's export. Existing Toolbox export:
  **MQBCoding -> Dump -> Dump lsd.jxe file to SD-card**, producing
  `H:\Dump\<firmware>\<unit-id>\LSD\lsd.jxe`. Do not select the import/link action.

### Verified Windows helpers

Run from PowerShell, using Git for Windows Bash:

```powershell
& 'C:\Program Files\Git\bin\bash.exe' 'E:\Projects\carplay-build-inputs\build-native-windows.sh'
& 'C:\Program Files\Git\bin\bash.exe' 'E:\Projects\carplay-build-inputs\build-java-sd-windows.sh'
```

The first builds native artifacts; the second builds Java and stages `build\sd`.
Neither writes the SD. Helpers resolve sibling workspace paths, so keep that layout.
They are machine-local helpers; on another machine use the repository scripts with
the documented toolchain/private inputs and recreate the Windows adapter if needed.

- Java source/target is **1.4**, class version **48.0**, built in JDK 8. Modern Java
  syntax belongs only in host tools/tests, not `Toolbox/carplay_alt_screen/hmi/src`.
- QNX image is `qnx65-armv7-toolchain:8.5` (also tagged `:latest` locally), ARMv7
  QNX 6.5, EABI5/softfp. The C/C++-only image is enough; Go/Rust are unnecessary.
- The native helper compiles in a temporary **Linux Docker volume** and copies
  artifacts back. Old 32-bit QNX binutils fail on Windows bind-mount inode numbers:
  `Value too large for defined data type`. Do not disable ELF/export checks to bypass it.
- QNX toolchain source must retain Linux symlinks. For image builds on Windows,
  use a Git archive with `core.autocrlf=false`, not a checkout whose symlinks may be
  materialized as text. The build target is `base-env`, `BASE=base-8.5`.
- Persist `core.autocrlf=false` locally. New Windows-created shell files can still
  contain CRLF; normalize them before Docker execution/checksumming. A Bash error
  about an invalid `pipefail` option has been caused by CRLF, not unsupported Bash.
- `windows-docker.sh` disables MSYS argument rewriting and explicitly converts only
  bind-mount host paths. Blind automatic conversion corrupts container paths inside
  `bash -c`. With conversion disabled, use `cygpath` for native Git/Docker host paths.
- Retain checks for the hook export allowlist, no emutls/eager RGD initialization,
  ARM ELF and no C++ runtime dependency. Generated Screen/EGL/GLES import stubs are
  link-time aids only; never deploy them over the real vehicle libraries.
- QNX's GLES header sequence can leave compiler `stddef.h` unable to expose
  `size_t` again. The panel public header uses libc `stdlib.h` for that type;
  retain the cross-build check, rather than assuming host header ordering matches.
- `build_sd.sh` regenerates JAR size/POSIX cksum pins in INSTALL/START/STATUS and the
  package SHA256 manifest. Never swap a JAR alone into an already-staged package.
- Regenerate `metainfo2.txt`'s `FinalScriptChecksum` from the staged final script.
  SWDL checks this SHA-1 independently of the skip-CRC fields. Keep the source
  metadata checked too; Allemon PR 7 corrects the stale original value.
- Changing mirror scripts requires updating their release `SHA256SUMS` before SD
  staging. Source V3.8 builds replace the historical 30-fps binary patcher.

If the QNX image must be rebuilt, the tested Windows recipe is:

```powershell
$env:MSYS_NO_PATHCONV='1'
$env:MSYS2_ARG_CONV_EXCL='*'
Set-Location 'E:\Projects\qnx65-armv7-toolchain'
& 'C:\Program Files\Git\bin\bash.exe' -c 'set -o pipefail; git -c core.autocrlf=false archive HEAD | docker build --platform=linux/amd64 --target base-env --build-arg BASE=base-8.5 -t qnx65-armv7-toolchain:8.5 -t qnx65-armv7-toolchain:latest -'
```

## Test workflow and evidence limits

Run the smallest affected checks, then the relevant integration suites. Keep logs
in private `carplay-build-inputs\build-logs`; don't infer success from an output file.

Verified native-menu suite invocation on this machine:

```powershell
& 'C:\Program Files\Git\bin\bash.exe' -c 'set -e; source /e/Projects/carplay-build-inputs/windows-docker.sh; export TOOLS_DIR=/e/Projects/carplay-build-inputs/jxe2jar STOCK_JAR=MU1316-P5145-stock.jar; bash /e/Projects/mib2-carplay-rgi-altscreen/scripts/test_mmi_settings.sh'
& 'C:\Program Files\Git\bin\bash.exe' 'E:\Projects\carplay-build-inputs\verify-sd-windows.sh'
```

The `/e/...` paths above are Git Bash paths; host PowerShell paths use `E:\...`.

- `test_mmi_settings.sh`: preferences, exact native-factory hook equivalence,
  strict JVM verification/native constructors, workers/timeouts, receiver bypass,
  action allowlist, supervisor, lifecycle, then the full Java route/input/PDC suites.
- `test_altscreen_e2e.sh` / `tests\altscreen_e2e.sh`: exact-stock fixture install,
  upgrade preservation, strict START exit codes, restore fault injection, immutable
  export-only behavior, summary export, and preference-aware mirror recovery.
- `run_tests.sh`: host C/shell tests, including malformed inputs, transport and
  flat/tree installation. In the Linux test image put `/usr/bin` before QNX tools.
  A working host wrapper is `cc(){ command cc -D_GNU_SOURCE "$@" -ldl; }; export -f cc`
  before `bash scripts/run_tests.sh`. `zlib1g-dev` is included in the test image.
  Otherwise strict C99 hides clock APIs, old glibc needs explicit `libdl`, or the
  QNX assembler is accidentally invoked with `--64`.
- `test_route_labels.sh`: native sanitizers and real offscreen GLES rendering.
  PNGs are in `build\route-label-previews`; actually view them. They are not photos
  of the cockpit or native MMI page.
- `TOOLS_DIR`, `JAVA_HOME` and explicit `SKIP_BUILD=1` support testing a known built
  artifact in Docker. Do not silently test stale binaries.
- Use the stock linkage audit; don't let the host JDK silently stand in for APIs
  absent from the HU. Some isolated reconstructed-J9 probes require `-Xverify:none`;
  that does not justify disabling strict verification of our native-menu hook.
- The old e2e test falsely passed when a child printed `START=PASS` but the overall
  command failed. The current suite checks return codes and final integrated result,
  and explicitly stubs the unavailable ARM mirror only inside disposable fixtures.
- Native HMI constructors and model tests do not emulate full Audi graphics/input.
  No coverage percentage or exhaustive hardware-failure claim has been established.
  Never deliberately interrupt vehicle power to test fault recovery.

## SD preparation and safe deployment

- Write the SD only after an explicit request and after verifying the mounted card,
  package checksums and matching unit/export. Do not assume a remembered drive is it.
- Before each update, snapshot all data files, including hidden files, except
  Windows `System Volume Information`; hash-verify the copy. This is a file-level
  backup, not a sector image. Preserve earlier backup sets.
- Merge the **contents** of `build\sd` into the SD root. Replace matching package
  files, add new ones, and **delete nothing else**. Do not format or use mirror/delete
  synchronization. Preserve `MMI-Cockpit-Carplay\backup`, logs/state and `Dump`.
- Old Ukrainian README files may remain on an existing SD because the no-deletion
  rule takes precedence over source cleanup.
- Verify every copied file against the source, every untouched file against the
  pre-update manifest, and the deployed `SHA256SUMS-SD.txt`.
- Corrected source-built Toolbox upgrade: parked, stable power, iPhone disconnected ->
  **Update Toolbox -> INSTALL -> wait for PASS -> one full MMI reboot**.
  INSTALL now includes boot-only START arming inside the transaction. Reconnect
  afterward. Stop on FAIL; never bypass firmware checks. This sequence is
  host-tested, not vehicle-confirmed; older packages retain their own instructions.
- Do not use the red software-update menu for this existing-Toolbox overlay upgrade.
  "RESTORE ORIGINAL" restores stock configuration; it is not a downgrade to the
  previous AltScreen release.
- Do not assume copying a package to SD means it was installed in the car. Track
  built, card-prepared, and owner-confirmed vehicle states separately.

## Git, privacy, and research

- Git Credential Manager device login worked when run in a normal PowerShell
  terminal: `git credential-manager github login --device --username lindayi`.
  The agent-runner attempt hid the prompt and expired. Do not ask for pasted tokens
  or print the credential returned by `git credential fill`.
- Push committed source to the owner's branch without force. Generated ZIPs,
  stock JXE/JARs, private decompilation, SD backups and raw logs are not source commits.
- Keep third-party licenses. The source-built AltScreen pair has noncommercial
  terms; platform libraries and Toolbox dependencies remain outside that source
  build. Do not claim a fully open-source vehicle software stack.
- Online search summaries have fabricated issue descriptions and repeated obsolete
  claims that MHI2Q CarPlay cluster integration is impossible. Read actual repository
  code, issue bodies/comments and seller pages before relying on a claim.
- Commercial advertising is not independent verification, proof of code resale, or
  evidence that a feature works on this exact Q5.
- For Google Maps centering, a relevant corroborating owner report is upstream
  AltScreen issue 11, comment `5849186130`; the later intermittent behavior above is
  this owner's direct feedback. Keep that distinction in future reports.
