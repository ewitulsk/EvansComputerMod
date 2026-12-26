//! The bundled `cc` library's files, for the example that writes them and the
//! test that they are up to date.

use crate::{lua, python, rust, Definition};
use std::path::{Path, PathBuf};

/// Every generated file with its contents. Panics on a broken definition.
pub fn files() -> Vec<(PathBuf, String)> {
    let root = Path::new(env!("CARGO_MANIFEST_DIR")).join("../..");
    let mut out = Vec::new();
    for name in ["drive", "modem", "monitor", "printer", "speaker"] {
        let text = std::fs::read_to_string(root.join(format!("crates/ecm-cc/definitions/{name}.toml"))).unwrap();
        let d = Definition::parse(&text).unwrap_or_else(|e| panic!("{name}.toml: {e}"));
        out.push((root.join(format!("crates/ecm-cc/src/{name}.rs")), rust(&d)));
        out.push((root.join(format!("wasm-programs/python/src/cc/{name}.py")), python(&d)));
        out.push((root.join(format!("wasm-programs/lua/src/lua/cc/{name}.lua")), lua(&d)));
    }
    out
}
