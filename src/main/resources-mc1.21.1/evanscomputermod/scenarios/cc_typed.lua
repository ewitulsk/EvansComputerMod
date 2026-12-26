-- cc_typed.lua: the same library in Lua.
local Monitor = require("cc.monitor")
local m = Monitor.find()
m:set_text_scale(1)
m:set_cursor_pos(1, 1)
m:clear()
m:write("Lua")
local w, h = m:get_size()
print("LUA " .. w .. " " .. h .. " " .. tostring(m:is_colour()) .. " " .. tostring(require("cc.speaker").find()))
