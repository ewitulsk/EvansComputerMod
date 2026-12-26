"""A ComputerCraft modem, wireless or wired. Needs the CC:Tweaked mod.
What is on a wired modem's network is attached to the computer by itself, under its name
there: peripheral.wrap("monitor_0")."""
# Written by periphgen from a definition file; change that and run periphgen again.

import peripheral


class Modem(peripheral.Typed):
    TYPES = ("modem",)
    REQUIRES = ("open", "transmit", "isWireless",)

    def open(self, channel: int) -> None:
        """Listen on a channel, 0 to 65535 (128 at most at once)."""
        self._invoke("open", 1, (channel,))

    def is_open(self, channel: int) -> bool:
        return self._invoke("isOpen", 1, (channel,))

    def close(self, channel: int) -> None:
        self._invoke("close", 1, (channel,))

    def close_all(self) -> None:
        self._invoke("closeAll", 0, ())

    def transmit(self, channel: int, reply_channel: int, message: object) -> None:
        """Send a message to every modem listening on channel."""
        self._invoke("transmit", 3, (channel, reply_channel, message,))

    def is_wireless(self) -> bool:
        return self._invoke("isWireless", 0, ())

    def wait_message(self, timeout: "float | None" = None) -> "tuple | None":
        """Wait for a message on an open channel. The distance is in blocks, nothing if it came
        from another dimension. Returns channel, reply_channel, message, distance, or None
        after `timeout` seconds. Other events are dropped while waiting."""
        return self._wait("modem_message", timeout)
