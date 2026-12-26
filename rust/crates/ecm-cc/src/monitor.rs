//! A ComputerCraft Monitor: text in 16 colours, and touches. Needs the CC:Tweaked mod.
//! Columns and rows count from 1. A colour is a power of two: 1 white, 2 orange, 4 magenta, 8
//! light blue, 16 yellow, 32 lime, 64 pink, 128 grey, 256 light grey, 512 cyan, 1024 purple,
//! 2048 blue, 4096 brown, 8192 green, 16384 red, 32768 black.
// Written by periphgen from a definition file; change that and run periphgen again.

use ecm_peripheral::{Device, IntoValue, Result};
use std::time::Duration;

const TYPES: &[&str] = &["monitor"];
const REQUIRES: &[&str] = &["setTextScale", "write", "blit"];

#[derive(Clone, Debug, PartialEq)]
pub struct Monitor(Device);

impl Monitor {
    /// The first one attached; an error if there is none.
    pub fn find() -> Result<Self> {
        Device::find(TYPES, REQUIRES).map(Self)
    }

    /// Every one attached.
    pub fn find_all() -> Result<Vec<Self>> {
        Ok(Device::find_all(TYPES, REQUIRES)?.into_iter().map(Self).collect())
    }

    /// The one attached as `name`; an error if that is something else.
    pub fn wrap(name: &str) -> Result<Self> {
        Device::wrap(name, TYPES, REQUIRES).map(Self)
    }

    /// The peripheral itself: its name, types, and any other method.
    pub fn device(&self) -> &Device {
        &self.0
    }

    /// Set the size of the text, 0.5 to 5 in steps of 0.5. Smaller text means more columns and
    /// rows.
    pub fn set_text_scale(&self, scale: f64) -> Result<()> {
        self.0.call("setTextScale", 1, vec![scale.into_value()])?.none()
    }

    pub fn get_text_scale(&self) -> Result<f64> {
        self.0.call("getTextScale", 0, vec![])?.get(0)
    }

    /// Columns and rows.
    pub fn get_size(&self) -> Result<(i64, i64)> {
        let r = self.0.call("getSize", 0, vec![])?;
        Ok((r.get(0)?, r.get(1)?))
    }

    /// Write at the cursor and move it along. Text past the edge is cut off.
    pub fn write(&self, text: &str) -> Result<()> {
        self.0.call("write", 1, vec![text.into_value()])?.none()
    }

    /// Write with a colour per character: one hex digit each (0 white to f black), as many as
    /// in text.
    pub fn blit(&self, text: &str, text_colours: &str, background_colours: &str) -> Result<()> {
        self.0.call("blit", 3, vec![text.into_value(), text_colours.into_value(), background_colours.into_value()])?.none()
    }

    /// Fill the monitor with the background colour.
    pub fn clear(&self) -> Result<()> {
        self.0.call("clear", 0, vec![])?.none()
    }

    pub fn clear_line(&self) -> Result<()> {
        self.0.call("clearLine", 0, vec![])?.none()
    }

    /// Move everything up (down if negative).
    pub fn scroll(&self, lines: i64) -> Result<()> {
        self.0.call("scroll", 1, vec![lines.into_value()])?.none()
    }

    /// Column and row.
    pub fn get_cursor_pos(&self) -> Result<(i64, i64)> {
        let r = self.0.call("getCursorPos", 0, vec![])?;
        Ok((r.get(0)?, r.get(1)?))
    }

    pub fn set_cursor_pos(&self, x: i64, y: i64) -> Result<()> {
        self.0.call("setCursorPos", 2, vec![x.into_value(), y.into_value()])?.none()
    }

    pub fn get_cursor_blink(&self) -> Result<bool> {
        self.0.call("getCursorBlink", 0, vec![])?.get(0)
    }

    pub fn set_cursor_blink(&self, blink: bool) -> Result<()> {
        self.0.call("setCursorBlink", 1, vec![blink.into_value()])?.none()
    }

    pub fn get_text_colour(&self) -> Result<i64> {
        self.0.call("getTextColour", 0, vec![])?.get(0)
    }

    pub fn set_text_colour(&self, colour: i64) -> Result<()> {
        self.0.call("setTextColour", 1, vec![colour.into_value()])?.none()
    }

    pub fn get_background_colour(&self) -> Result<i64> {
        self.0.call("getBackgroundColour", 0, vec![])?.get(0)
    }

    pub fn set_background_colour(&self, colour: i64) -> Result<()> {
        self.0.call("setBackgroundColour", 1, vec![colour.into_value()])?.none()
    }

    /// Whether it is an Advanced Monitor: only those have colours and touches.
    pub fn is_colour(&self) -> Result<bool> {
        self.0.call("isColour", 0, vec![])?.get(0)
    }

    /// Red, green and blue of a colour, each 0 to 1.
    pub fn get_palette_colour(&self, colour: i64) -> Result<(f64, f64, f64)> {
        let r = self.0.call("getPaletteColour", 1, vec![colour.into_value()])?;
        Ok((r.get(0)?, r.get(1)?, r.get(2)?))
    }

    /// Change what a colour looks like: red, green and blue, each 0 to 1.
    pub fn set_palette_colour(&self, colour: i64, red: f64, green: f64, blue: f64) -> Result<()> {
        self.0.call("setPaletteColour", 4, vec![colour.into_value(), red.into_value(), green.into_value(), blue.into_value()])?.none()
    }

    /// Wait until a player right-clicks this (Advanced) Monitor. Its x, y, or `None` after
    /// `timeout` (`None` waits forever). Other events are dropped while waiting.
    pub fn wait_touch(&self, timeout: Option<Duration>) -> Result<Option<(i64, i64)>> {
        let Some(r) = self.0.wait_event("monitor_touch", timeout)? else { return Ok(None) };
        Ok(Some((r.get(0)?, r.get(1)?)))
    }

    /// Wait until this monitor changes size. Whether it came within `timeout` (`None` waits
    /// forever). Other events are dropped while waiting.
    pub fn wait_resize(&self, timeout: Option<Duration>) -> Result<bool> {
        Ok(self.0.wait_event("monitor_resize", timeout)?.is_some())
    }
}
