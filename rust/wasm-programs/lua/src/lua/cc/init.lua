--[[ Typed APIs for ComputerCraft's peripherals. They need the CC:Tweaked mod;
without it find() returns nil. The same library as Python's `cc`.

    local Monitor = require("cc.monitor")
    local m = Monitor.find()
    m:set_text_scale(0.5)

Modules: cc.monitor, cc.speaker, cc.modem, cc.drive, cc.printer. None of this
is needed to use a peripheral: peripheral.find("monitor") works for any. ]]
return setmetatable({}, {
  __index = function(t, k)
    local ok, m = pcall(require, "cc." .. tostring(k))
    if not ok then return nil end
    rawset(t, k, m)
    return m
  end,
})
