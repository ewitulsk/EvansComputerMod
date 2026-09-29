# Portable computers in Create schematics and vanilla structures

## Outcome and scope

**Implementation update, 2026-09-29:** phases 2–4 are implemented on the local `feature/portable-computer-images` branch, with the companion Structure Lab work on `feature/computer-vehicle-demo`. Phase 5 is excluded. The milestone 1 section below records the original prototype, not the current storage or module behavior. See [portable-computers.md](portable-computers.md) for the current format, replay/checkpoint contract and server settings. Verification receipts are in Structure Lab's `artifacts/computer-rover/`; acceptance coverage is recorded below.

A vehicle or building carries its computers' writable files, display, redstone settings and intended boot behavior in block-entity NBT. Placing a structure should require no manual file copying or opening a terminal. Target the installed Create 6.0.10 / Aeronautics 1.3.2 / Sable 2.0.5 stack on Minecraft 1.21.1 first; keep the shared 26.1 terminal serialization compiling.

Restarting a controller from its saved data is feasible today. Resuming an arbitrary Python/WASM program at its exact instruction, including its thread stack and open sockets, is a separate research project. Do not advertise full execution snapshots until that exists.

The attached proposal correctly identifies the external `computer-data/<uuid>` directory and copied UUIDs as blockers. The current local branch additionally has programmable Create links and live Sable handoff hooks. Preserve that handoff: assembly should transfer the existing instance, without replaying startup or restoring an older disk over a live program.

## Milestone 1 — original prototype (superseded by phases 2–4)

- Terminal NBT adds `imageVersion=1`, `diskImage` (ZIP byte array), `imageBinding` and `startupCommand`; existing `wasRunning`, framebuffer, WASM selection, redstone and module serialization remain.
- Save the writable root; bundled `/bin` stays supplied by the installed mod. Restore before constructing the WASM instance, even for an off computer. The disk image replaces the cache, including deleted files. Legacy terminals without images retain the existing external disk behavior.
- An authored startup command goes through the kernel's normal input queue after `main` and worker startup. An idle computer has an empty command. An off computer has `wasRunning=false`. A running controller restarts its authored command from the beginning.
- Use a hashed world-directory/dimension/position binding to fork image-bearing copies, including copies whose original chunk is unloaded. Do not author a binding or UUID in Structure Lab. Live Sable adoption refreshes the binding and bypasses cache restoration.
- Create safe-NBT writers keep terminal images/boot settings and external link-interface configuration. The terminal writer deliberately omits installed module item stacks until survival material accounting exists. Vanilla structures retain the normal module serialization.
- Structure Lab gains typed helpers and an example rover, whose embedded Python controller transmits a clutch signal through the external Create link interface. A creative motor supplies constant input; the computer decides when the wheels turn.

This is a prototype, with synchronous filesystem capture and restoration. The root is still the legacy working-directory cache. The binding uses a filesystem location rather than a persisted world identity: moving a world directory forks restored identities, and cloning a whole world into the same location is not distinguished. Off computers moved without a live handoff may fork as well. Imported schematics retain the existing mod's networking privileges. These limitations are release gates below.

## Milestone 2 — durable image service and identity

1. Introduce a world-scoped disk service under the world's save directory, with an explicit migration of legacy disks. Replace the location hash with world SavedData: persisted world identity and UUID ownership, claim/move/release operations. Preserve claims for unloaded computers; make Sable's before/after move a transaction.
2. Track file mutations through kernel filesystem imports and WASI writable descriptors. Cache compressed images by generation/hash; capture on the worker at a safe boundary. Avoid rescanning disks on every chunk save. A snapshot of several concurrently written files currently has no transaction guarantee.
3. Preserve filesystem metadata where supported (v1 already retains empty directories); define behavior for rename, executable permissions, symlinks and case-sensitive names across host platforms. Add manifests for bundled binaries with hashes so missing or incompatible programs report a clear boot failure.
4. Make malformed, oversized and unknown-version images fail visibly without starting or modifying a disk. Add limits to server configuration and aggregate per-world limits. Current prototype caps 4096 files, 8 MiB expanded and 2 MiB ZIP per computer; these are resource bounds, not a guarantee that a Create server accepts a schematic of that size.
5. Add migration tests, chunk-unload tests, unloaded-original duplicate tests, cross-dimension/cross-world copies and a repeated paste/delete stress test.

## Milestone 3 — automatic run manifest

1. Capture at the kernel shell/job layer, where pipelines, foreground/background intent, cwd, argv and environment are understood. Java `ProcessManager.spawn` alone cannot faithfully reconstruct shell jobs, pipes, built-ins or redirections.
2. Serialize explicit `off`, `idle`, `running` intent. Restore a manifest through kernel job control, once per cold boot, after peripherals attach. Keep startup authoring for Structure Lab but give an automatically captured manifest a clear precedence rule.
3. Define how finite commands behave: completed programs must not relaunch forever simply because an old startup command remains. Distinguish a boot service from a one-time command and a currently running job.
4. Offer application checkpoints for controllers: persist route index, timer phase and controller state; invoke a cooperative save hook and resume entry point. Define whether elapsed timers pause while unplaced or advance with world time. Expose a placement/readiness event so controllers need not guess a delay.
5. Test foreground jobs, multiple services, pipelines, interrupted scripts, checkpoint failure and partially placed schematicannon builds. Completion criterion: a captured running controller restarts automatically from its application checkpoint, without the creator adding manual startup NBT.

## Milestone 4 — Create survival and physics fidelity

1. Register Create item requirements for installed module stacks and authorize only the accounted inventory subset in the safe writer. Verify that a schematicannon consumes each required module rather than creating free items.
2. Verify native creative schematic placement, survival schematicannon placement, vanilla structure-block/`place template` paths, chunk reload and Aeronautics blueprint print. `BlockHelper.prepareBlockEntityData` fidelity is necessary but is not by itself an end-to-end cannon test.
3. Use actual contraption/ship lifecycle events for move identity. Verify a running controller has one instance before/after assembly, disassembly and server restart. Test off computers too.
4. Define local side names for peripherals and redstone under rotation/mirroring; test all rotations and both mirrors with attached interfaces. Regenerate references to external absolute positions.
5. Add import resource/network policy as a server setting. Preserve the chosen power behavior by default while defining how network permissions and limits apply to imported code. Do not silently promise unrestricted internet on every server.

## Milestone 5 — exact execution research (optional)

Snapshot the event-driven kernel at an export boundary: memory, mutable globals, ABI/version fingerprint and rebased deadlines. Child processes need a continuation-capable execution strategy plus serialized host resources. Sockets to external peers cannot generally be restored as if time never passed. Benchmark any Asyncify/continuation approach before choosing it; prefer cooperative checkpoints for vehicles.

## Acceptance demo

`MinecraftStructureInjector/examples/computer_rover.py` builds a small four-wheel Sable vehicle. Its NBT embeds `drive.py`; placement cold-boots the computer and runs it. The controller toggles a Create transmitter; its receiver changes a clutch, producing alternating measured stop and drive intervals. Save the body, remove it, and restore with a fresh computer UUID and disk. Verify file bytes, radio configuration, program startup, preserved NBT through Create's filter and measured body movement. Keep receipts and real screenshots under `artifacts/computer-rover/`.

All development stays on local branches. No push, GitHub PR, launcher-profile install or public distribution is required for this milestone.

## Phases 2–4 acceptance results

| Phase | Implemented behavior | Verification |
| --- | --- | --- |
| 2 | World-scoped migration, persisted identity/claims, off/live Sable transactions, tracked/cached disk capture, metadata and portable paths, bundled binary hashes, visible image failures and configurable image/process/network limits | 21 Java tests for images, disk transactions/migration/cache, redirected descriptor lifetime and ownership/budgets; 1000 copy/delete ownership cycles; real duplicate NBT placements with 83,200 binary bytes and independent edits; unloaded claims preserved through server restart; changed bundled kernel rejected visibly |
| 3 | Kernel foreground/background job manifests with raw quoted commands, cwd/environment, real pipes/redirection, once-only readiness replay, finite commands vs boot services, Python cooperative checkpoints with paused durations | 38 kernel tests, including quoted pipeline/multiple background jobs, completed-job removal, malformed/repeated restore and failed partial pipeline cleanup; live saved controller cold-placed with blank startup; phase/timer preserved; missing interface delayed replay; busy checkpoint rejected without replacing the prior image; finite commands remained completed after server restart |
| 4 | Native Create material requirements and safe module NBT; native contraption transport tokens; hot Sable instance handoff; local-side mirror/rotation mapping; server import policy | Native survival cannon blocked on missing modules then consumed two cards and two modules; native creative packet and bearing assembly/disassembly preserved off/running identity; 12 vanilla template rotation/mirror combinations preserved logical `right`, redstone output and independent identities; native physics assembler retained the same hot instance through assembly/disassembly; Aero Toolgun printed a captured running rover with blank startup; server restart preserved identity, one worker and a fresh checkpoint acknowledgement |

The live target is Minecraft 1.21.1, Create 6.0.10, Aeronautics 1.3.2 and Sable 2.0.5, tested in isolated Structure Lab worlds with the local Wasmtime sidecar. The shared 26.1 source compiles and its disk/ownership JUnit tests pass; Create/Aero native integration on 26.1 is not claimed. POSIX permission restoration is implemented but the live host here is Windows. The repeated paste/delete budget stress is an ownership-service test, not a large multiplayer load benchmark. Native creative placement invokes Create's server packet handler; client schematic-menu interaction is outside these receipts.

The output demo includes `computer_rover.nbt`, `computer_rover_captured.nbt`, `computer_rover.excraft`, `rover-demo.png` and JSON measurement receipts. `motion.json` measures direct Sable assembly; `toolgun.json` measures the printed captured controller. Phase 5 instruction/stack/host-resource continuation remains unimplemented by design.
