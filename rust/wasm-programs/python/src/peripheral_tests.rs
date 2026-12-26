//! The `peripheral` module, imports and the bundled `cc` library, run through
//! the real bootstrap in a real interpreter, against stand-ins for the host:
//! `_peripheral` (a ComputerCraft monitor and wired modem, and our Speaker)
//! and the computer's files (a dict).

use rustpython_vm::{compiler::Mode, Interpreter, Settings};

const FAKE_HOST: &str = r#"
import sys
FILES = {}
CALLS = []
EVENTS = []
DEVICES = {
    "left": (["speaker"], ["get_info", "stop"]),
    "right": (["modem", "peripheral_hub"], ["open", "transmit", "isWireless", "getNamesRemote"]),
    "monitor_0": (["monitor"], ["setTextScale", "getSize", "write", "blit", "setPaletteColour"]),
}
def _call(name, method, args):
    if name not in DEVICES:
        return (False, "no peripheral named '%s'" % name)
    CALLS.append((name, method, args))
    plain = method.replace("_", "").lower()
    if plain not in [m.lower().replace("_", "") for m in DEVICES[name][1]]:
        return (False, "%s has no method '%s'" % (DEVICES[name][0][0], method))
    return (True, (7, 5) if plain == "getsize" else None)
_m = type(sys)("_peripheral")
_m.list = lambda: [(n, d[0][0]) for n, d in DEVICES.items()]
_m.types = lambda: [(n, list(d[0])) for n, d in DEVICES.items()]
_m.methods = lambda n: (True, (DEVICES[n][0][0], list(DEVICES[n][1]))) if n in DEVICES else (False, "no peripheral named '%s'" % n)
_m.call = _call
_m.wait_event = lambda f, ms: EVENTS.pop(0) if EVENTS else None
_m._source = PERIPHERAL_PY
for _n in ("sensors", "controller", "audio", "cards", "phone"):
    setattr(_m, "_%s_source" % _n, "")
sys.modules["_peripheral"] = _m
_s = type(sys)("shell")
_s.file_exists = lambda p: p in FILES
_s.read_file = lambda p: FILES.get(p)
_s.write = lambda s: None
_s.input = lambda p="": ""
sys.modules["shell"] = _s
"#;

fn run_py(code: &str) {
    let interp = Interpreter::with_init(Settings::default(), |vm| {
        vm.add_native_module("_libraries".to_owned(), Box::new(crate::libraries::make_native_module));
        vm.add_native_module("_radio".to_owned(), Box::new(crate::radio_module::make_native_module));
        vm.add_native_module("_ui".to_owned(), Box::new(crate::ui_module::make_native_module));
        vm.add_native_module("_web".to_owned(), Box::new(crate::web_module::make_native_module));
        vm.add_native_module("_auth".to_owned(), Box::new(crate::auth_module::make_native_module));
    });
    interp.enter(|vm| {
        let scope = vm.new_scope_with_builtins();
        scope.globals.set_item("PERIPHERAL_PY", vm.ctx.new_str(include_str!("peripheral.py")).into(), vm).unwrap();
        for (what, source) in [("host", FAKE_HOST), ("bootstrap", include_str!("python_bootstrap.py")), ("test", code)] {
            let code = vm.compile(source, Mode::Exec, format!("<{what}>")).unwrap_or_else(|e| panic!("{what}: {e}"));
            if let Err(e) = vm.run_code_obj(code, scope.clone()) {
                let mut s = String::new();
                vm.write_exception(&mut s, &e).unwrap();
                panic!("python raised:\n{s}");
            }
        }
    });
}

#[test]
fn peripheral_types_names_and_several_results() {
    run_py(
        r#"
import peripheral
assert peripheral.get_types("right") == ["modem", "peripheral_hub"] and peripheral.get_types("top") is None
assert peripheral.has_type("right", "peripheral_hub") and not peripheral.has_type("left", "peripheral_hub")
assert peripheral.find("peripheral_hub").name == "right" and peripheral.find("printer") is None
m = peripheral.find("monitor")
assert m.getSize() == (7, 5) and m.get_size() == (7, 5)
w, h = peripheral.call("monitor_0", "getSize")
assert (w, h) == (7, 5)
m.set_text_scale(0.5)
assert CALLS[-1] == ("monitor_0", "set_text_scale", [0.5]), CALLS[-1]
try:
    m.nope
    assert False
except AttributeError as e:
    assert "no method 'nope'" in str(e)
try:
    m.call("nope")
    assert False
except peripheral.PeripheralError as e:
    assert "nope" in str(e)
assert peripheral.find("monitor", lambda p: p.name == "monitor_1") is None
assert [p.name for p in peripheral.find_all("modem", lambda p: p.type == "modem")] == ["right"]
"#,
    );
}

#[test]
fn cc_library_finds_by_type_and_methods() {
    run_py(
        r#"
from cc.monitor import Monitor
from cc.speaker import Speaker
import peripheral
m = Monitor.find()
assert m.name == "monitor_0" and m.get_size() == (7, 5)
m.set_text_scale(0.5)
assert CALLS[-1] == ("monitor_0", "setTextScale", [0.5])
assert m.getSize() == (7, 5) and m.call("getSize") == (7, 5)   # the generic API still works on it
assert Speaker.find() is None                    # our Speaker is another kind
assert Monitor.wrap("left") is None and Monitor.wrap("top") is None
assert Monitor.wrap("monitor_0") == m
EVENTS[:] = [("monitor_touch", "monitor_9", 1, 1), ("monitor_touch", "monitor_0", 3, 2)]
assert m.wait_touch(5) == (3, 2) and m.wait_touch(0) is None
EVENTS[:] = [("monitor_resize", "monitor_0")]
assert m.wait_resize() is True and m.wait_resize(0) is False
try:
    m.scroll(1)
    assert False
except peripheral.PeripheralError as e:
    assert "scroll" in str(e)   # a method the installed version lacks is named
# Nones at the end are left out, but not those that must be given.
s = Speaker("left", "speaker", ["playNote"])
DEVICES["left"][1].append("playNote")
s.play_note("harp")
assert CALLS[-1] == ("left", "playNote", ["harp"])
s.play_note("harp", None, 3)
assert CALLS[-1] == ("left", "playNote", ["harp", None, 3])
# Without CC:Tweaked nothing is found.
DEVICES.clear()
assert Monitor.find() is None and Monitor.find_all() == []
"#,
    );
}

#[test]
fn imports_of_files_packages_and_libraries() {
    run_py(
        r#"
FILES.update({
    "tones.py": "A = 1",
    "lib/tones.py": "A = 2",
    "lib/deep/x.py": "from . import y\nfrom ..tones import A\nB = y.C + A",
    "lib/deep/y.py": "C = 10",
    "pkg/__init__.py": "from .part import P\nimport pkg.other",
    "pkg/part.py": "P = 5",
    "pkg/other.py": "Q = 6",
    "pkg/third.py": "R = 7",
    "bad.py": "raise ValueError('x')",
})
import tones
assert tones.A == 1
import lib.tones
assert lib.tones.A == 2
import lib.tones as t
assert t.A == 2
from lib import tones as t2
assert t2 is t
import lib.deep.x
assert lib.deep.x.B == 12 and lib.tones.A == 2
import pkg
assert pkg.P == 5 and pkg.other.Q == 6
from pkg import third
assert third.R == 7 and pkg.third is third
for _ in range(2):
    try:
        import bad
        assert False
    except ValueError:
        pass
try:
    from lib import nothing
    assert False
except ImportError:
    pass
try:
    import missing_module
    assert False
except ImportError:
    pass
import time
assert time.time() > 0
import cc.monitor
assert cc.monitor.Monitor.TYPES == ("monitor",)
from cc import drive
assert drive.Drive.find() is None
"#,
    );
    // The computer's own file wins over a bundled library.
    run_py("FILES['cc/monitor.py'] = 'MINE = 1'\nfrom cc.monitor import MINE\nfrom cc.drive import Drive\n");
}

#[test]
fn every_bundled_library_module_loads() {
    let names: Vec<&str> = crate::libraries::SOURCES.iter().map(|(n, _)| *n).collect();
    let imports: String = names.iter().map(|n| format!("import {n}\n")).collect();
    run_py(&imports);
}
