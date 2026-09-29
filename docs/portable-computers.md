# Portable computer images

Computers now carry their writable disk, power intent, shell jobs, installed modules and peripheral/redstone configuration in their block-entity NBT. Create schematics, vanilla structures and Aeronautics blueprints can carry that NBT. A placed computer starts automatically if its creator saved it powered on. Off computers stay off; powered computers with no jobs return to the prompt.

## Storage and identity

Writable disks live in `<world>/computer-data/<computer UUID>`. Opening a legacy terminal copies its old working-directory disk into the world and retains the legacy copy for rollback. Persisted world ownership prevents schematic copies from sharing disks, including when the original chunk is unloaded. Moving a world directory retains its saved world identity. Copying a whole world also copies its identity; these are independent saves and storage roots, rather than schematic imports.

Guest file mutations share the image service's lock. Image compression is cached until a mutation or observed external edit. Live captures run at the kernel worker boundary; individual writes cannot be split by capture. Applications must use checkpoints to make several independent writes logically consistent. Empty directories and modification times survive; POSIX permissions survive on hosts that support them. Rename and directory removal are supported. Symlinks, special files, case-colliding names and Windows-reserved names are rejected for portability.

Destroyed terminals release ownership, image quota and cached image/watch resources. Their old world disk directories remain available for recovery; administrators may remove orphan directories while the server is stopped. The configured world image budget bounds claimed images, not these retained recovery files.

Images are validated before restoration and restored through a staged directory. Unsupported versions, damaged ZIPs, invalid paths and configured limits fail visibly in the terminal. Failed captures retain the last valid image and report an error; a failed checkpoint does not produce a new snapshot. Bundled programs used by active jobs have a hash manifest and must match the installed binaries before replay. Programs stored on the writable disk travel inside the image.

## Job replay and boot services

The kernel writes `.ecm/runtime.json`: the shell's current directory/environment and active foreground/background commands, including their quoting, pipelines and redirections. A cold boot recreates those jobs once after the saved peripherals attach. Sable assembly/disassembly transfers a live instance; ordinary Create contraptions save, stop and cold-replay it on disassembly.

An automatically captured manifest takes precedence over `startupCommand`, including an empty manifest. Completed one-time programs therefore stay completed. `startupCommand` authors the first boot of a new structure. Set `bootService=true` only if that command should run again on later cold boots when there are no saved active jobs. Programs restart at their entry point and load application checkpoints; arbitrary instruction/stack/socket continuation is outside phases 2–4.

The peripheral event bus provides a sticky `computer_ready` event after attachment. Controller discovery can also use `peripheral.find(...)`; the rover uses that approach. Placement replay waits for the saved peripheral names, so partially built schematics do not race their required interfaces. A permanently missing required interface leaves replay waiting.

## Python checkpoints

The bundled interpreter supplies `checkpoint` and JSON serialization:

```python
import checkpoint
state = checkpoint.load('route', {'next_stop': 0, 'remaining': 10.0})
deadline = checkpoint.now() + state['remaining']

def snapshot():
    return {'next_stop': state['next_stop'],
            'remaining': max(0.0, deadline - checkpoint.now())}

checkpoint.register('route', snapshot)
while True:
    # Control peripherals outside the snapshot hook.
    checkpoint.sleep(0.02)
```

Register one JSON provider per Python process. `checkpoint.sleep` polls save requests; a busy loop should call `checkpoint.poll()` itself. `checkpoint.save()` can persist a deliberate transition. Providers must do disk-only work and finish quickly: they cannot wait for a server-thread peripheral/network call during capture. An unresponsive registered provider rejects capture after 500 ms. State lives under `.ecm/checkpoints/<name>.json`; stale handshake files are reset on cold boot. To pause timers while a schematic is unplaced, save remaining durations and reconstruct deadlines from `checkpoint.now()`, as above. Applications can instead store an external/world timestamp if their design requires elapsed time to advance.

## Server settings

`evanscomputermod-server.toml`, under `portableComputers`, configures expanded/archive/entry limits, aggregate claimed image bytes, running computers, processes per computer and import policy. Defaults are 8 MiB expanded, 2 MiB ZIP, 4096 entries, 256 MiB claimed ZIPs per world, 64 running computers and 16 child processes each. Individual image limits can be lowered but not raised above the format bounds.

- `ISOLATED` (default): preserve imported autorun; deny imported cable-network traffic. Local Create radio control remains available.
- `TRUSTED`: preserve autorun and permit cable-network traffic.
- `IDLE_ONLY`: start powered imports at the prompt without replaying imported jobs or startup commands.

These policies do not sandbox arbitrary WASM CPU usage. Large image acceptance also depends on Create's schematic/network settings.

## Create and physics

Safe schematic NBT includes installed module stacks only alongside a registered Create material requirement: each expansion bay costs one expansion card, and each installed module costs one module item. The native schematicannon waits for and consumes those materials. Rotation and mirroring preserve logical local sides (`right`, `left`, etc.), module bay orientation and local redstone output. Runtime absolute cable/screen references are rediscovered or translated after Sable moves. A persisted, single-use transport token carries ownership through native Create contraptions; copying their saved NBT cannot consume the same token twice.

See `D:/MinecraftMods/MinecraftStructureInjector/examples/computer_rover.py` for the four-wheel demo and its paused stop/drive checkpoints. Its creative motor provides power while the computer's Create radio controls the clutch. Phase 5 remains out of scope.
