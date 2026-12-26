-- A ComputerCraft modem, wireless or wired. Needs the CC:Tweaked mod.
-- What is on a wired modem's network is attached to the computer by itself, under its name
-- there: peripheral.wrap("monitor_0").
-- Written by periphgen from a definition file; change that and run periphgen again.

local peripheral = require("peripheral")

local Modem = peripheral.Typed("Modem", {"modem"}, {"open", "transmit", "isWireless"})

--- Listen on a channel, 0 to 65535 (128 at most at once).
--- channel: number
function Modem:open(channel)
  self:_invoke("open", 1, channel)
end

--- channel: number; returns boolean
function Modem:is_open(channel)
  return self:_invoke("isOpen", 1, channel)
end

--- channel: number
function Modem:close(channel)
  self:_invoke("close", 1, channel)
end

function Modem:close_all()
  self:_invoke("closeAll", 0)
end

--- Send a message to every modem listening on channel.
--- channel: number, reply_channel: number, message: any
function Modem:transmit(channel, reply_channel, message)
  self:_invoke("transmit", 3, channel, reply_channel, message)
end

--- returns boolean
function Modem:is_wireless()
  return self:_invoke("isWireless", 0)
end

--- Wait for a message on an open channel. The distance is in blocks, nothing if it came from
--- another dimension. Returns channel, reply_channel, message, distance, or nil after `timeout`
--- seconds. Other events are dropped while waiting.
function Modem:wait_message(timeout)
  local got, channel, reply_channel, message, distance = self:_wait("modem_message", timeout)
  if got then return channel, reply_channel, message, distance end
end

return Modem
