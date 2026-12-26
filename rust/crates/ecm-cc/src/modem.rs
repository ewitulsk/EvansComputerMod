//! A ComputerCraft modem, wireless or wired. Needs the CC:Tweaked mod.
//! What is on a wired modem's network is attached to the computer by itself, under its name
//! there: peripheral.wrap("monitor_0").
// Written by periphgen from a definition file; change that and run periphgen again.

use ecm_peripheral::{Device, IntoValue, Result, Value};
use std::time::Duration;

const TYPES: &[&str] = &["modem"];
const REQUIRES: &[&str] = &["open", "transmit", "isWireless"];

#[derive(Clone, Debug, PartialEq)]
pub struct Modem(Device);

impl Modem {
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

    /// Listen on a channel, 0 to 65535 (128 at most at once).
    pub fn open(&self, channel: i64) -> Result<()> {
        self.0.call("open", 1, vec![channel.into_value()])?.none()
    }

    pub fn is_open(&self, channel: i64) -> Result<bool> {
        self.0.call("isOpen", 1, vec![channel.into_value()])?.get(0)
    }

    pub fn close(&self, channel: i64) -> Result<()> {
        self.0.call("close", 1, vec![channel.into_value()])?.none()
    }

    pub fn close_all(&self) -> Result<()> {
        self.0.call("closeAll", 0, vec![])?.none()
    }

    /// Send a message to every modem listening on channel.
    pub fn transmit(&self, channel: i64, reply_channel: i64, message: Value) -> Result<()> {
        self.0.call("transmit", 3, vec![channel.into_value(), reply_channel.into_value(), message.into_value()])?.none()
    }

    pub fn is_wireless(&self) -> Result<bool> {
        self.0.call("isWireless", 0, vec![])?.get(0)
    }

    /// Wait for a message on an open channel. The distance is in blocks, nothing if it came
    /// from another dimension. Its channel, reply_channel, message, distance, or `None` after
    /// `timeout` (`None` waits forever). Other events are dropped while waiting.
    pub fn wait_message(&self, timeout: Option<Duration>) -> Result<Option<(i64, i64, Value, Option<f64>)>> {
        let Some(r) = self.0.wait_event("modem_message", timeout)? else { return Ok(None) };
        Ok(Some((r.get(0)?, r.get(1)?, r.get(2)?, r.get(3)?)))
    }
}
