"""A ComputerCraft Disk Drive: labels, disk numbers and music discs. Needs the CC:Tweaked mod.
A floppy's files can't be read from an EvansComputerMod computer."""
# Written by periphgen from a definition file; change that and run periphgen again.

import peripheral


class Drive(peripheral.Typed):
    TYPES = ("drive",)
    REQUIRES = ("isDiskPresent", "ejectDisk",)

    def is_disk_present(self) -> bool:
        return self._invoke("isDiskPresent", 0, ())

    def get_disk_label(self) -> "str | None":
        return self._invoke("getDiskLabel", 0, ())

    def set_disk_label(self, label: "str | None" = None) -> None:
        """Name the disk; nothing removes its name."""
        self._invoke("setDiskLabel", 0, (label,))

    def get_disk_id(self) -> "int | None":
        """The number of a floppy disk."""
        return self._invoke("getDiskID", 0, ())

    def has_audio(self) -> bool:
        """Whether it holds a music disc."""
        return self._invoke("hasAudio", 0, ())

    def get_audio_title(self) -> object:
        """The title of the music disc, false if the disk isn't one, nothing without a disk."""
        return self._invoke("getAudioTitle", 0, ())

    def play_audio(self) -> None:
        self._invoke("playAudio", 0, ())

    def stop_audio(self) -> None:
        self._invoke("stopAudio", 0, ())

    def eject_disk(self) -> None:
        self._invoke("ejectDisk", 0, ())

    def wait_disk(self, timeout: "float | None" = None) -> bool:
        """Wait until a disk is put in. Whether it came within `timeout` seconds (False if
        not). Other events are dropped while waiting."""
        return self._wait("disk", timeout) is not None

    def wait_eject(self, timeout: "float | None" = None) -> bool:
        """Wait until the disk is taken out. Whether it came within `timeout` seconds (False if
        not). Other events are dropped while waiting."""
        return self._wait("disk_eject", timeout) is not None
