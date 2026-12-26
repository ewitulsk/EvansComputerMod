# ComputerCraft peripherals

An EvansComputerMod computer can use ComputerCraft's peripherals: monitors,
speakers, disk drives, printers, modems and what is on their wired networks, and
the peripherals other mods make for ComputerCraft.

**ComputerCraft peripherals need [CC:Tweaked](https://modrinth.com/mod/cc-tweaked)
installed (1.113.0 or newer for Minecraft 1.21.1). EvansComputerMod's own
peripherals work without it**, and so does everything else in the mod.

## Using one

Put the block next to a Terminal. `peripherals` lists it, `peripherals left` shows
its methods. A program calls them by ComputerCraft's names, which are in
[CC's documentation](https://tweaked.cc/), or in snake_case. Nothing has to be
installed or generated for this, and it works for every peripheral.

```python
import peripheral

m = peripheral.find("monitor")           # None if there is none
m.setTextScale(0.5)                      # or m.set_text_scale(0.5)
width, height = m.getSize()              # several results are a tuple
peripheral.call("left", "write", "Hi")   # by attachment name
event, name, x, y = peripheral.pull_event("monitor_touch")
```

```lua
local m = peripheral.find("monitor")
m.setTextScale(0.5)
local width, height = m.getSize()
local event, name, x, y = peripheral.pull_event("monitor_touch")
```

```rust
use ecm_host_abi::peripheral::{self, Value};

if let Some(name) = peripheral::find("monitor")? {
    peripheral::call(&name, "setTextScale", &[Value::Float(0.5)])?;
    let size = peripheral::call_reply(&name, "getSize", &[])?.into_values();
}
```

- **Types.** A peripheral can have several: `peripheral.get_types(name)`,
  `peripheral.has_type(name, "inventory")`. `find` looks at all of them.
- **Two kinds of speaker.** Ours and ComputerCraft's are both `speaker`. Choose by
  a method: `peripheral.find("speaker", lambda p: "playNote" in p.methods())`.
- **Errors** are a `PeripheralError` in Python and a Lua error in Lua, with the
  peripheral's own message.
- **Events** arrive as ComputerCraft sends them: `monitor_touch, name, x, y`;
  `modem_message, name, channel, reply_channel, message, distance`.
- **Tables** come back as a dict in Python. A chest's `list()` is `{slot: {...}}`.
- **Installed apps** need the permission `peripherals:TYPE`, with the type in
  lower case and other characters as `_`: `peripherals:minecraft_chest`.

## Wired networks

Put a Wired Modem next to the Terminal and connect Networking Cable. At the other
end, right-click the modem at a block to connect it, as for a ComputerCraft
computer; the chat says its name. It is then attached to our computer under that
name, wherever it is: `peripheral.wrap("monitor_0")`. This also works for blocks
that only ComputerCraft makes peripherals of, such as chests
(`minecraft:chest_0`, type `inventory`). `peripheral` and `peripheral_detach`
events say when something comes or goes.

## Typed libraries

Python and Lua come with the `cc` library: classes for Monitor, Speaker, Modem,
Drive and Printer with documented methods and `wait_...` functions for their
events. Rust has the same in the crate `ecm-cc`. It needs CC:Tweaked to find
anything; without it `find()` returns nothing and importing it still works.

```python
from cc.monitor import Monitor

m = Monitor.find()
m.set_text_scale(0.5)
x, y = m.wait_touch()
m.call("someNewMethod", 1)       # any other method still works
```

For other peripherals, make your own with `periphgen`: see
[PERIPHERAL_APIS.md](PERIPHERAL_APIS.md).

## Versions

The bridge uses only ComputerCraft's public API, compiled against its oldest
release for Minecraft 1.21.1 (1.113.0), and accepts every later one. The
`ecm_cc` tests run with 1.113.0, 1.120.0 and 1.123.0. If a future release removes
something the bridge needs, the bridge switches itself off and says so in the log;
the rest of the mod keeps working. A method your CC release doesn't have is an
error that names it.

CC:Tweaked 1.113.0 itself crashes at start with Create 6 installed; use a newer CC
release with Create. CC:Tweaked 1.123.0 needs NeoForge 21.1.265 or newer.

## What doesn't work

- ComputerCraft programs don't run on our computers; only peripherals are shared.
- A chest, tank or battery directly next to the Terminal is not a peripheral. Use a
  Wired Modem at it.
- Files on a floppy disk can't be read. A Disk Drive's other methods work.
- A method that returns an object with methods of its own is an error that says so.
- The Minecraft 26.1 build has no bridge.

## Scenarios

`/ecm scenario spawn cc_monitor`, `cc_speaker`, `cc_network`, `cc_typed` (all need
CC:Tweaked) and `cc_none`; `/ecm scenario commands <name>` shows the steps.

## How it works

`compat/computercraft` is only loaded with CC:Tweaked installed. `CcCompat`
registers a `PeripheralProviders` provider: a computer asks it for sides where no
block of ours answers. `CcPeripheral` wraps the block's `IPeripheral`; `CcMethods`
finds its `@LuaFunction` methods, which run on the thread CC would use;
`CcCall` waits for events and server-thread tasks where CC's Lua would yield, with
a listener of its own so that the program loses no event. `CcComputer` is what CC
sees of our computer: a number from 1,000,000 up, kept with the world. A wired
modem's announcements become published peripherals (`IComputerAccess.publish`),
which `CcRemotePeripheral` calls through the modem.
