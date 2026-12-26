//! `cc_test`: the typed Rust API (crate ecm-cc) on a ComputerCraft Monitor,
//! for the cc_typed scenario. An example of a Rust program using it.

use ecm_cc::Monitor;
use std::time::Duration;

fn run() -> ecm_peripheral::Result<()> {
    let monitor = Monitor::find()?;
    monitor.set_text_scale(1.0)?;
    let (width, height) = monitor.get_size()?;
    monitor.set_background_colour(2048)?;
    monitor.clear()?;
    monitor.set_cursor_pos(1, 1)?;
    monitor.write("Rust")?;
    println!("RUST {width}x{height} scale {} cursor {:?}", monitor.get_text_scale()?, monitor.get_cursor_pos()?);
    if let Err(e) = monitor.set_text_scale(99.0) {
        println!("REFUSED {e}");
    }
    println!("TOUCH the monitor");
    match monitor.wait_touch(Some(Duration::from_secs(20)))? {
        Some((x, y)) => println!("TOUCHED {x} {y}"),
        None => println!("NOT TOUCHED"),
    }
    Ok(())
}

fn main() {
    if let Err(e) = run() {
        println!("cc_test: {e}");
        std::process::exit(1);
    }
}
