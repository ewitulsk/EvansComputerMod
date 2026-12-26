--[[ Peripherals: blocks next to the computer and modules in its bays.
The Lua counterpart of Python's `peripheral` module (same functions).

    peripheral.names()                 -- {"left", "left_bay_1"}
    local link = peripheral.find("redstone_link")
    link.set_channel(0, "minecraft:red_dye", "minecraft:red_dye", "tx")
    link.set_output(0, 15)             -- link:set_output(0, 15) works too

    local event, attachment, channel, power, old = peripheral.pull_event("redstone_link", 5)

Attachment names: sides "front", "back", "left", "right", "top", "bottom"
(left/right as for redstone sides) and bay slots "left_bay_1", "left_bay_2",
"right_bay_1", "right_bay_2".

Events come back as several values (event, attachment, args...). Built-in events:
    "peripheral", name, type        something was attached
    "peripheral_detach", name       it went away

With the CC:Tweaked mod installed, ComputerCraft's peripherals work the same
way, with their own method names, which may also be written in snake_case:

    local m = peripheral.find("monitor")
    m.setTextScale(0.5)                -- or m.set_text_scale(0.5)
    local w, h = m.getSize()

`Typed` makes APIs for one kind of peripheral.

A peripheral's error is raised as a Lua error (catch it with pcall).
]]

local native = require("_peripheral")

local M = {}

local function entry(name, ty)
  return { name = name, type = ty, name, ty }
end

--- { {name=, type=}, ... } for everything attached to this computer
--- (each entry is also {name, type}).
function M.attached()
  local out = {}
  for i, p in ipairs(native.list()) do
    out[i] = entry(p[1], p[2])
  end
  return out
end
M.list = M.attached

--- Names of all attached peripherals.
function M.names()
  local out = {}
  for i, p in ipairs(native.list()) do out[i] = p[1] end
  return out
end

function M.is_present(name)
  for _, p in ipairs(native.list()) do
    if p[1] == name then return true end
  end
  return false
end

--- Type of the peripheral attached as `name`, or nil.
function M.get_type(name)
  for _, p in ipairs(native.list()) do
    if p[1] == name then return p[2] end
  end
  return nil
end

--- Every type of the peripheral attached as `name`, its main one first, or
--- nil. (A ComputerCraft wired modem is a "modem" and a "peripheral_hub".)
function M.get_types(name)
  for _, p in ipairs(native.types()) do
    if p[1] == name then return p[2] end
  end
  return nil
end

local function contains(list, value)
  for _, v in ipairs(list or {}) do
    if v == value then return true end
  end
  return false
end

--- Whether the peripheral attached as `name` is a `ty` (any of its types).
function M.has_type(name, ty)
  return contains(M.get_types(name), ty)
end

--- Method names of the peripheral attached as `name`, or nil.
function M.get_methods(name)
  local ok, _, methods = native.methods(name)
  if ok then return methods end
  return nil
end

--- type, method names of the peripheral attached as `name` (an error if there is none).
function M.methods(name)
  local ok, ty, methods = native.methods(name)
  if not ok then error(ty, 2) end
  return ty, methods
end

local function results(ok, ...)
  if not ok then error((...), 3) end
  return ...
end

--- Call `method` on the peripheral attached as `name`; returns all its results.
function M.call(name, method, ...)
  return results(native.call(name, method, ...))
end

local function plain(method)
  return (method:gsub("_", ""):lower())
end

--- The peripheral attached as `name` as a table with one function per method
--- (p.method(...) or p:method(...)), plus name, type, methods() and call(); nil
--- if nothing is attached as `name`.
function M.wrap(name)
  local ok, ty, methods = native.methods(name)
  if not ok then return nil end
  local p = { name = name, type = ty }
  -- p.method(...) and p:method(...): leave p out, and add nothing to no arguments.
  local function strip(...)
    if select("#", ...) > 0 and rawequal((...), p) then return select(2, ...) end
    return ...
  end
  local other = {} -- set_text_scale for setTextScale
  for _, m in ipairs(methods) do
    local f = function(...) return M.call(name, m, strip(...)) end
    p[m] = f
    other[plain(m)] = f
  end
  local list = {}
  for i, m in ipairs(methods) do list[i] = m end
  p.methods = function() local c = {} for i, m in ipairs(list) do c[i] = m end return c end
  p.call = function(...) return M.call(name, strip(...)) end
  return setmetatable(p, {
    __index = function(_, k) return type(k) == "string" and other[plain(k)] or nil end,
    __tostring = function() return "peripheral " .. ty .. " '" .. name .. "'" end,
  })
end

--- Every attached peripheral of `ty`, in attachment order; with `filter`,
--- those for which filter(peripheral) is true.
function M.find_all(ty, filter)
  local out = {}
  for _, p in ipairs(native.types()) do
    if contains(p[2], ty) then
      local w = M.wrap(p[1])
      if w and (filter == nil or filter(w)) then out[#out + 1] = w end
    end
  end
  return out
end

--- First attached peripheral of `ty` (for which filter(peripheral) is true, if given), or nil.
function M.find(ty, filter)
  for _, p in ipairs(native.types()) do
    if contains(p[2], ty) then
      local w = M.wrap(p[1])
      if w and (filter == nil or filter(w)) then return w end
    end
  end
  return nil
end

--- Wait for the next event (named `filter`, if given) and return it as
--- event, attachment, args...; other events are discarded while waiting.
--- `timeout` in seconds: nil waits forever, 0 only checks. nil on timeout.
function M.pull_event(filter, timeout)
  local ms = -1
  if timeout ~= nil then
    ms = math.min(math.max(0, math.floor(timeout * 1000)), 2147483647)
  end
  return native.wait_event(filter, ms)
end
M.wait_event = M.pull_event

--[[ An API for one kind of peripheral. `periphgen lua` writes these from a
definition file; by hand:

    local Lamp = peripheral.Typed("Lamp", {"lamp"}, {"setBrightness"})
    function Lamp:set_brightness(level)
      self:_invoke("setBrightness", 1, level)
    end

    local lamp = Lamp.find()     -- or Lamp.wrap("left"); nil if there is none

`types` is what it may be, `requires` the methods it must have. The object has
name, type and methods(), and the peripheral's own methods still work:
lamp:call("x", ...) or lamp:x(...). ]]
function M.Typed(class, types, requires)
  local C = { TYPES = types, REQUIRES = requires or {} }
  C.__index = function(self, k)
    local v = C[k]
    if v ~= nil or type(k) ~= "string" then return v end
    local own = rawget(self, "_own")[plain(k)]
    if own then
      return function(...)
        if select("#", ...) > 0 and rawequal((...), self) then return M.call(self.name, own, select(2, ...)) end
        return M.call(self.name, own, ...)
      end
    end
  end
  C.__tostring = function(self) return class .. " '" .. self.name .. "'" end

  local function of(name, has)
    local fits = false
    for _, t in ipairs(types) do fits = fits or contains(has, t) end
    if not fits then return nil end
    local ok, ty, methods = native.methods(name)
    if not ok then return nil end
    for _, m in ipairs(C.REQUIRES) do
      if not contains(methods, m) then return nil end
    end
    local own = {}
    for _, m in ipairs(methods) do own[plain(m)] = m end
    return setmetatable({ name = name, type = ty, _own = own }, C)
  end

  --- Every attached peripheral this class is for.
  function C.find_all(filter)
    local out = {}
    for _, p in ipairs(native.types()) do
      local d = of(p[1], p[2])
      if d and (filter == nil or filter(d)) then out[#out + 1] = d end
    end
    return out
  end

  --- The first attached peripheral this class is for, or nil.
  function C.find(filter)
    return C.find_all(filter)[1]
  end

  --- The peripheral attached as `name`, or nil if it isn't one this class is for.
  function C.wrap(name)
    return of(name, M.get_types(name))
  end

  function C:methods()
    return M.get_methods(self.name)
  end

  function C:call(method, ...)
    return M.call(self.name, method, ...)
  end

  -- Call `method`, leaving out the nils at the end after the first `required`.
  function C:_invoke(method, required, ...)
    local n, args = select("#", ...), { ... }
    while n > required and args[n] == nil do n = n - 1 end
    return M.call(self.name, method, table.unpack(args, 1, n))
  end

  -- This peripheral's next `event`: true and its values after the name, or nil on timeout.
  function C:_wait(event, timeout)
    local now = require("_ecm").now
    local deadline = timeout and now() + timeout
    while true do
      local got = table.pack(M.pull_event(event, deadline and math.max(0, deadline - now())))
      if got[1] == nil then return nil end
      if got[2] == self.name then return true, table.unpack(got, 3, got.n) end
    end
  end

  return C
end

return M
