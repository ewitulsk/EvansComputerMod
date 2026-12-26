"""Typed APIs for ComputerCraft's peripherals. They need the CC:Tweaked mod;
without it find() returns None. The same library as Lua's `cc`.

    from cc.monitor import Monitor
    m = Monitor.find()
    m.set_text_scale(0.5)

Modules: cc.monitor, cc.speaker, cc.modem, cc.drive, cc.printer. None of this
is needed to use a peripheral: peripheral.find("monitor") works for any.
"""
