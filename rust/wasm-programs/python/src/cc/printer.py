"""A ComputerCraft Printer. Needs the CC:Tweaked mod.
Start with new_page, write, then end_page. Columns and rows count from 1."""
# Written by periphgen from a definition file; change that and run periphgen again.

import peripheral


class Printer(peripheral.Typed):
    TYPES = ("printer",)
    REQUIRES = ("newPage", "endPage", "getInkLevel",)

    def new_page(self) -> bool:
        """Start a page; false without ink or paper."""
        return self._invoke("newPage", 0, ())

    def end_page(self) -> bool:
        """Finish the page and put it in the output; false if there is no room."""
        return self._invoke("endPage", 0, ())

    def write(self, text: str) -> None:
        """Write at the cursor on the page."""
        self._invoke("write", 1, (text,))

    def get_cursor_pos(self) -> tuple:
        """Column and row."""
        return self._invoke("getCursorPos", 0, ())

    def set_cursor_pos(self, x: int, y: int) -> None:
        self._invoke("setCursorPos", 2, (x, y,))

    def get_page_size(self) -> tuple:
        """Columns and rows of the page."""
        return self._invoke("getPageSize", 0, ())

    def set_page_title(self, title: "str | None" = None) -> None:
        self._invoke("setPageTitle", 0, (title,))

    def get_ink_level(self) -> int:
        return self._invoke("getInkLevel", 0, ())

    def get_paper_level(self) -> int:
        return self._invoke("getPaperLevel", 0, ())
