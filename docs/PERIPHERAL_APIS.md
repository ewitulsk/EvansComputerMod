# Typed peripheral APIs

`peripheral.find(...)` and `peripheral.call(...)` work with every peripheral, and
nothing here is needed to use one. A typed API adds names, types and documentation
for one kind of peripheral. Write it by hand, or describe the peripheral in a file
and let `periphgen` write the Rust, Python and Lua versions.

## With periphgen

On a computer, with the peripheral attached:

```
periphgen draft left screen.toml            # a definition of what is on the left
edit screen.toml                            # name the arguments, correct the types
periphgen python screen.toml lib/screen.py  # or lua / rust
```

```python
from lib.screen import Monitor
Monitor.find().set_text_scale(0.5)
```

A definition:

```toml
class = "Lamp"
types = ["lamp"]                 # peripheral types it is for
requires = ["setBrightness"]     # methods it must have (types aren't unique)
doc = "A lamp."

[[method]]
name = "setBrightness"           # becomes set_brightness; as = "..." for another name
args = ["level: int", "fade: float?"]
doc = "Level 0 to 15."

[[method]]
name = "getColour"
returns = ["float", "float", "float"]

[[event]]
name = "lamp_broken"             # an event that starts with the attachment name
as = "wait_broken"
args = ["hours: int"]
```

Types: `int`, `float`, `bool`, `str`, `bytes`, `list`, `map`, `any`; `?` makes one
optional. A last argument `args: any*` takes any number of values. Several `returns`
are a tuple (Lua: several results). A method name one of the languages reserves gets
a `_` at the end.

A draft knows as much as the peripheral says. ComputerCraft's say their argument
types but not their names, and often not their results.

## By hand

Python:

```python
import peripheral

class Lamp(peripheral.Typed):
    TYPES = ("lamp",)
    REQUIRES = ("setBrightness",)

    def set_brightness(self, level: int, fade: "float | None" = None) -> None:
        self._invoke("setBrightness", 1, (level, fade))     # 1 argument must be given

    def wait_broken(self, timeout=None):
        return self._wait("lamp_broken", timeout)           # (hours,), or None
```

Lua:

```lua
local Lamp = peripheral.Typed("Lamp", {"lamp"}, {"setBrightness"})

function Lamp:set_brightness(level, fade)
  self:_invoke("setBrightness", 1, level, fade)
end

return Lamp
```

Rust, with the crate `ecm-peripheral`:

```rust
use ecm_peripheral::{Device, IntoValue, Result};

pub struct Lamp(Device);

impl Lamp {
    pub fn find() -> Result<Self> {
        Device::find(&["lamp"], &["setBrightness"]).map(Self)
    }
    pub fn set_brightness(&self, level: i64, fade: Option<f64>) -> Result<()> {
        self.0.call("setBrightness", 1, vec![level.into_value(), fade.into_value()])?.none()
    }
}
```

`Lamp.find()`, `find_all()` and `wrap(name)` come with `Typed`. In Python and Lua
they return nothing if there is no such peripheral; in Rust `find` and `wrap` are
errors.

## Where Python and Lua look for modules

Your own files first (`lib/screen.py` is `lib.screen`), then the libraries that come
with the interpreters. Those are `cc` ([CC_PERIPHERALS.md](CC_PERIPHERALS.md)) only,
for ComputerCraft's peripherals, which need the CC:Tweaked mod.

## The cc library

Its definitions are in `rust/crates/ecm-cc/definitions`. After a change:

```
cd rust
cargo run -p ecm-periphgen --example cc
cargo test -p ecm-periphgen -p python -p lua
```

The first writes the Rust, Python and Lua files; the tests fail while they are out
of date.
