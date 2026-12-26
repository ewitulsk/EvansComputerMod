-- A ComputerCraft Printer. Needs the CC:Tweaked mod.
-- Start with new_page, write, then end_page. Columns and rows count from 1.
-- Written by periphgen from a definition file; change that and run periphgen again.

local peripheral = require("peripheral")

local Printer = peripheral.Typed("Printer", {"printer"}, {"newPage", "endPage", "getInkLevel"})

--- Start a page; false without ink or paper.
--- returns boolean
function Printer:new_page()
  return self:_invoke("newPage", 0)
end

--- Finish the page and put it in the output; false if there is no room.
--- returns boolean
function Printer:end_page()
  return self:_invoke("endPage", 0)
end

--- Write at the cursor on the page.
--- text: string
function Printer:write(text)
  self:_invoke("write", 1, text)
end

--- Column and row.
--- returns number, number
function Printer:get_cursor_pos()
  return self:_invoke("getCursorPos", 0)
end

--- x: number, y: number
function Printer:set_cursor_pos(x, y)
  self:_invoke("setCursorPos", 2, x, y)
end

--- Columns and rows of the page.
--- returns number, number
function Printer:get_page_size()
  return self:_invoke("getPageSize", 0)
end

--- title: string?
function Printer:set_page_title(title)
  self:_invoke("setPageTitle", 0, title)
end

--- returns number
function Printer:get_ink_level()
  return self:_invoke("getInkLevel", 0)
end

--- returns number
function Printer:get_paper_level()
  return self:_invoke("getPaperLevel", 0)
end

return Printer
