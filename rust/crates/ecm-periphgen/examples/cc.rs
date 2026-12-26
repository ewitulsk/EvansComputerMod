//! Writes the `cc` library from its definitions (`rust/crates/ecm-cc/definitions`):
//! the Rust crate `ecm-cc`, and the package Python and Lua come with.
//! `cargo test -p ecm-periphgen` fails while these files are out of date.

fn main() {
    for (path, text) in ecm_periphgen::cc::files() {
        if let Some(dir) = path.parent() {
            std::fs::create_dir_all(dir).unwrap();
        }
        std::fs::write(&path, text).unwrap();
        println!("wrote {}", path.display());
    }
}
