//! Typed APIs for the peripherals of ComputerCraft (the CC:Tweaked mod), the
//! same as the `cc` library Python and Lua come with:
//!
//! ```ignore
//! let monitor = ecm_cc::Monitor::find()?;
//! monitor.set_text_scale(0.5)?;
//! let (width, height) = monitor.get_size()?;
//! ```
//!
//! ComputerCraft peripherals need CC:Tweaked installed (1.113.0 or newer for
//! Minecraft 1.21.1); without it `find` reports that there is none.
//!
//! Everything but this file is written by `cargo run -p ecm-periphgen --example cc`
//! from `definitions/*.toml`.

pub mod drive;
pub mod modem;
pub mod monitor;
pub mod printer;
pub mod speaker;

pub use drive::Drive;
pub use modem::Modem;
pub use monitor::Monitor;
pub use printer::Printer;
pub use speaker::Speaker;
