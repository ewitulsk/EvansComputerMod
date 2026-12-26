//! A ComputerCraft Disk Drive: labels, disk numbers and music discs. Needs the CC:Tweaked mod.
//! A floppy's files can't be read from an EvansComputerMod computer.
// Written by periphgen from a definition file; change that and run periphgen again.

use ecm_peripheral::{Device, IntoValue, Result, Value};
use std::time::Duration;

const TYPES: &[&str] = &["drive"];
const REQUIRES: &[&str] = &["isDiskPresent", "ejectDisk"];

#[derive(Clone, Debug, PartialEq)]
pub struct Drive(Device);

impl Drive {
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

    pub fn is_disk_present(&self) -> Result<bool> {
        self.0.call("isDiskPresent", 0, vec![])?.get(0)
    }

    pub fn get_disk_label(&self) -> Result<Option<String>> {
        self.0.call("getDiskLabel", 0, vec![])?.get(0)
    }

    /// Name the disk; nothing removes its name.
    pub fn set_disk_label(&self, label: Option<&str>) -> Result<()> {
        self.0.call("setDiskLabel", 0, vec![label.into_value()])?.none()
    }

    /// The number of a floppy disk.
    pub fn get_disk_id(&self) -> Result<Option<i64>> {
        self.0.call("getDiskID", 0, vec![])?.get(0)
    }

    /// Whether it holds a music disc.
    pub fn has_audio(&self) -> Result<bool> {
        self.0.call("hasAudio", 0, vec![])?.get(0)
    }

    /// The title of the music disc, false if the disk isn't one, nothing without a disk.
    pub fn get_audio_title(&self) -> Result<Value> {
        self.0.call("getAudioTitle", 0, vec![])?.get(0)
    }

    pub fn play_audio(&self) -> Result<()> {
        self.0.call("playAudio", 0, vec![])?.none()
    }

    pub fn stop_audio(&self) -> Result<()> {
        self.0.call("stopAudio", 0, vec![])?.none()
    }

    pub fn eject_disk(&self) -> Result<()> {
        self.0.call("ejectDisk", 0, vec![])?.none()
    }

    /// Wait until a disk is put in. Whether it came within `timeout` (`None` waits forever).
    /// Other events are dropped while waiting.
    pub fn wait_disk(&self, timeout: Option<Duration>) -> Result<bool> {
        Ok(self.0.wait_event("disk", timeout)?.is_some())
    }

    /// Wait until the disk is taken out. Whether it came within `timeout` (`None` waits
    /// forever). Other events are dropped while waiting.
    pub fn wait_eject(&self, timeout: Option<Duration>) -> Result<bool> {
        Ok(self.0.wait_event("disk_eject", timeout)?.is_some())
    }
}
