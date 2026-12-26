//! A ComputerCraft Speaker: note block notes and Minecraft sounds. Needs the CC:Tweaked mod.
//! (EvansComputerMod's own Speaker is also a 'speaker'; this class leaves it out. For that one
//! use the audio module.)
// Written by periphgen from a definition file; change that and run periphgen again.

use ecm_peripheral::{Device, IntoValue, Result, Value};
use std::time::Duration;

const TYPES: &[&str] = &["speaker"];
const REQUIRES: &[&str] = &["playNote", "playSound"];

#[derive(Clone, Debug, PartialEq)]
pub struct Speaker(Device);

impl Speaker {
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

    /// Play a note block note, such as harp or bell. Volume 0 to 3 (1 if left out), pitch 0 to
    /// 24 (12 if left out). False if the speaker can't play another note this tick.
    pub fn play_note(&self, instrument: &str, volume: Option<f64>, pitch: Option<f64>) -> Result<bool> {
        self.0.call("playNote", 1, vec![instrument.into_value(), volume.into_value(), pitch.into_value()])?.get(0)
    }

    /// Play a Minecraft sound, such as minecraft:block.bell.use. Volume 0 to 3, speed 0.5 to 2
    /// (both 1 if left out). False if the speaker is busy.
    pub fn play_sound(&self, sound: &str, volume: Option<f64>, pitch: Option<f64>) -> Result<bool> {
        self.0.call("playSound", 1, vec![sound.into_value(), volume.into_value(), pitch.into_value()])?.get(0)
    }

    /// Play up to 131072 samples (-128 to 127) at 48 kHz. False if its buffer is full:
    /// wait_audio_empty, then try again.
    pub fn play_audio(&self, samples: &[Value], volume: Option<f64>) -> Result<bool> {
        self.0.call("playAudio", 1, vec![samples.into_value(), volume.into_value()])?.get(0)
    }

    pub fn stop(&self) -> Result<()> {
        self.0.call("stop", 0, vec![])?.none()
    }

    /// Wait until play_audio takes more samples. Whether it came within `timeout` (`None` waits
    /// forever). Other events are dropped while waiting.
    pub fn wait_audio_empty(&self, timeout: Option<Duration>) -> Result<bool> {
        Ok(self.0.wait_event("speaker_audio_empty", timeout)?.is_some())
    }
}
