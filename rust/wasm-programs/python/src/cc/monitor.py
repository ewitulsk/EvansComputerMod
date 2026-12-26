"""A ComputerCraft Monitor: text in 16 colours, and touches. Needs the CC:Tweaked mod.
Columns and rows count from 1. A colour is a power of two: 1 white, 2 orange, 4 magenta, 8
light blue, 16 yellow, 32 lime, 64 pink, 128 grey, 256 light grey, 512 cyan, 1024 purple,
2048 blue, 4096 brown, 8192 green, 16384 red, 32768 black."""
# Written by periphgen from a definition file; change that and run periphgen again.

import peripheral


class Monitor(peripheral.Typed):
    TYPES = ("monitor",)
    REQUIRES = ("setTextScale", "write", "blit",)

    def set_text_scale(self, scale: float) -> None:
        """Set the size of the text, 0.5 to 5 in steps of 0.5. Smaller text means more columns
        and rows."""
        self._invoke("setTextScale", 1, (scale,))

    def get_text_scale(self) -> float:
        return self._invoke("getTextScale", 0, ())

    def get_size(self) -> tuple:
        """Columns and rows."""
        return self._invoke("getSize", 0, ())

    def write(self, text: str) -> None:
        """Write at the cursor and move it along. Text past the edge is cut off."""
        self._invoke("write", 1, (text,))

    def blit(self, text: str, text_colours: str, background_colours: str) -> None:
        """Write with a colour per character: one hex digit each (0 white to f black), as many
        as in text."""
        self._invoke("blit", 3, (text, text_colours, background_colours,))

    def clear(self) -> None:
        """Fill the monitor with the background colour."""
        self._invoke("clear", 0, ())

    def clear_line(self) -> None:
        self._invoke("clearLine", 0, ())

    def scroll(self, lines: int) -> None:
        """Move everything up (down if negative)."""
        self._invoke("scroll", 1, (lines,))

    def get_cursor_pos(self) -> tuple:
        """Column and row."""
        return self._invoke("getCursorPos", 0, ())

    def set_cursor_pos(self, x: int, y: int) -> None:
        self._invoke("setCursorPos", 2, (x, y,))

    def get_cursor_blink(self) -> bool:
        return self._invoke("getCursorBlink", 0, ())

    def set_cursor_blink(self, blink: bool) -> None:
        self._invoke("setCursorBlink", 1, (blink,))

    def get_text_colour(self) -> int:
        return self._invoke("getTextColour", 0, ())

    def set_text_colour(self, colour: int) -> None:
        self._invoke("setTextColour", 1, (colour,))

    def get_background_colour(self) -> int:
        return self._invoke("getBackgroundColour", 0, ())

    def set_background_colour(self, colour: int) -> None:
        self._invoke("setBackgroundColour", 1, (colour,))

    def is_colour(self) -> bool:
        """Whether it is an Advanced Monitor: only those have colours and touches."""
        return self._invoke("isColour", 0, ())

    def get_palette_colour(self, colour: int) -> tuple:
        """Red, green and blue of a colour, each 0 to 1."""
        return self._invoke("getPaletteColour", 1, (colour,))

    def set_palette_colour(self, colour: int, red: float, green: float, blue: float) -> None:
        """Change what a colour looks like: red, green and blue, each 0 to 1."""
        self._invoke("setPaletteColour", 4, (colour, red, green, blue,))

    def wait_touch(self, timeout: "float | None" = None) -> "tuple | None":
        """Wait until a player right-clicks this (Advanced) Monitor. Returns x, y, or None
        after `timeout` seconds. Other events are dropped while waiting."""
        return self._wait("monitor_touch", timeout)

    def wait_resize(self, timeout: "float | None" = None) -> bool:
        """Wait until this monitor changes size. Whether it came within `timeout` seconds
        (False if not). Other events are dropped while waiting."""
        return self._wait("monitor_resize", timeout) is not None
