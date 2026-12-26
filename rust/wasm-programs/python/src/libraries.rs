//! `_libraries` native module: the Python libraries that come with the
//! interpreter (`cc`, written by `periphgen`), as sources for the bootstrap's
//! import. The computer's own files win over them.

use rustpython_vm::{builtins::PyModule, pymodule, PyRef, VirtualMachine};

/// (module, source). A name without a dot is a package.
pub const SOURCES: &[(&str, &str)] = &[
    ("cc", include_str!("cc/__init__.py")),
    ("cc.drive", include_str!("cc/drive.py")),
    ("cc.modem", include_str!("cc/modem.py")),
    ("cc.monitor", include_str!("cc/monitor.py")),
    ("cc.printer", include_str!("cc/printer.py")),
    ("cc.speaker", include_str!("cc/speaker.py")),
];

pub fn make_native_module(vm: &VirtualMachine) -> PyRef<PyModule> {
    libraries_native::make_module(vm)
}

#[pymodule]
mod libraries_native {
    use rustpython_vm::{PyObjectRef, PyResult, VirtualMachine};

    /// {module: source}
    #[pyfunction]
    fn sources(vm: &VirtualMachine) -> PyResult<PyObjectRef> {
        let dict = vm.ctx.new_dict();
        for (name, source) in super::SOURCES {
            dict.set_item(*name, vm.ctx.new_str(*source).into(), vm)?;
        }
        Ok(dict.into())
    }
}
