# cc_none.py: without any ComputerCraft block, the library finds nothing and
# our own Speaker works as ever.
import peripheral
from cc.monitor import Monitor
from cc.speaker import Speaker

print("MONITOR", Monitor.find(), peripheral.find("monitor"))
print("CCSPEAKER", Speaker.find())
s = peripheral.find("speaker")
s.set_volume(50)
print("OURS", s.type, s.get_volume())
