-- A ComputerCraft Monitor: text in 16 colours, and touches. Needs the CC:Tweaked mod.
-- Columns and rows count from 1. A colour is a power of two: 1 white, 2 orange, 4 magenta, 8
-- light blue, 16 yellow, 32 lime, 64 pink, 128 grey, 256 light grey, 512 cyan, 1024 purple,
-- 2048 blue, 4096 brown, 8192 green, 16384 red, 32768 black.
-- Written by periphgen from a definition file; change that and run periphgen again.

local peripheral = require("peripheral")

local Monitor = peripheral.Typed("Monitor", {"monitor"}, {"setTextScale", "write", "blit"})

--- Set the size of the text, 0.5 to 5 in steps of 0.5. Smaller text means more columns and
--- rows.
--- scale: number
function Monitor:set_text_scale(scale)
  self:_invoke("setTextScale", 1, scale)
end

--- returns number
function Monitor:get_text_scale()
  return self:_invoke("getTextScale", 0)
end

--- Columns and rows.
--- returns number, number
function Monitor:get_size()
  return self:_invoke("getSize", 0)
end

--- Write at the cursor and move it along. Text past the edge is cut off.
--- text: string
function Monitor:write(text)
  self:_invoke("write", 1, text)
end

--- Write with a colour per character: one hex digit each (0 white to f black), as many as in
--- text.
--- text: string, text_colours: string, background_colours: string
function Monitor:blit(text, text_colours, background_colours)
  self:_invoke("blit", 3, text, text_colours, background_colours)
end

--- Fill the monitor with the background colour.
function Monitor:clear()
  self:_invoke("clear", 0)
end

function Monitor:clear_line()
  self:_invoke("clearLine", 0)
end

--- Move everything up (down if negative).
--- lines: number
function Monitor:scroll(lines)
  self:_invoke("scroll", 1, lines)
end

--- Column and row.
--- returns number, number
function Monitor:get_cursor_pos()
  return self:_invoke("getCursorPos", 0)
end

--- x: number, y: number
function Monitor:set_cursor_pos(x, y)
  self:_invoke("setCursorPos", 2, x, y)
end

--- returns boolean
function Monitor:get_cursor_blink()
  return self:_invoke("getCursorBlink", 0)
end

--- blink: boolean
function Monitor:set_cursor_blink(blink)
  self:_invoke("setCursorBlink", 1, blink)
end

--- returns number
function Monitor:get_text_colour()
  return self:_invoke("getTextColour", 0)
end

--- colour: number
function Monitor:set_text_colour(colour)
  self:_invoke("setTextColour", 1, colour)
end

--- returns number
function Monitor:get_background_colour()
  return self:_invoke("getBackgroundColour", 0)
end

--- colour: number
function Monitor:set_background_colour(colour)
  self:_invoke("setBackgroundColour", 1, colour)
end

--- Whether it is an Advanced Monitor: only those have colours and touches.
--- returns boolean
function Monitor:is_colour()
  return self:_invoke("isColour", 0)
end

--- Red, green and blue of a colour, each 0 to 1.
--- colour: number; returns number, number, number
function Monitor:get_palette_colour(colour)
  return self:_invoke("getPaletteColour", 1, colour)
end

--- Change what a colour looks like: red, green and blue, each 0 to 1.
--- colour: number, red: number, green: number, blue: number
function Monitor:set_palette_colour(colour, red, green, blue)
  self:_invoke("setPaletteColour", 4, colour, red, green, blue)
end

--- Wait until a player right-clicks this (Advanced) Monitor. Returns x, y, or nil after
--- `timeout` seconds. Other events are dropped while waiting.
function Monitor:wait_touch(timeout)
  local got, x, y = self:_wait("monitor_touch", timeout)
  if got then return x, y end
end

--- Wait until this monitor changes size. Whether it came within `timeout` seconds (false if
--- not). Other events are dropped while waiting.
function Monitor:wait_resize(timeout)
  return (self:_wait("monitor_resize", timeout)) ~= nil
end

return Monitor
