"""A ComputerCraft Speaker: note block notes and Minecraft sounds. Needs the CC:Tweaked mod.
(EvansComputerMod's own Speaker is also a 'speaker'; this class leaves it out. For that one
use the audio module.)"""
# Written by periphgen from a definition file; change that and run periphgen again.

import peripheral


class Speaker(peripheral.Typed):
    TYPES = ("speaker",)
    REQUIRES = ("playNote", "playSound",)

    def play_note(self, instrument: str, volume: "float | None" = None, pitch: "float | None" = None) -> bool:
        """Play a note block note, such as harp or bell. Volume 0 to 3 (1 if left out), pitch 0
        to 24 (12 if left out). False if the speaker can't play another note this tick."""
        return self._invoke("playNote", 1, (instrument, volume, pitch,))

    def play_sound(self, sound: str, volume: "float | None" = None, pitch: "float | None" = None) -> bool:
        """Play a Minecraft sound, such as minecraft:block.bell.use. Volume 0 to 3, speed 0.5
        to 2 (both 1 if left out). False if the speaker is busy."""
        return self._invoke("playSound", 1, (sound, volume, pitch,))

    def play_audio(self, samples: list, volume: "float | None" = None) -> bool:
        """Play up to 131072 samples (-128 to 127) at 48 kHz. False if its buffer is full:
        wait_audio_empty, then try again."""
        return self._invoke("playAudio", 1, (samples, volume,))

    def stop(self) -> None:
        self._invoke("stop", 0, ())

    def wait_audio_empty(self, timeout: "float | None" = None) -> bool:
        """Wait until play_audio takes more samples. Whether it came within `timeout` seconds
        (False if not). Other events are dropped while waiting."""
        return self._wait("speaker_audio_empty", timeout) is not None
