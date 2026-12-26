# cc_monitor.py: a ComputerCraft Monitor from Python, without any library.
import peripheral

m = peripheral.find("monitor")
print("METHODS", len(m.methods()) > 20, "setTextScale" in m.methods())
m.setTextScale(1)
m.setBackgroundColour(2048)
m.clear()
m.setCursorPos(2, 1)
m.write("Hello from Python")
w, h = m.getSize()
print("SIZE", w, h)
m.set_cursor_pos(1, 2)              # snake_case works too
m.blit("RGB", "ed3", "fff")
print("CURSOR", *m.get_cursor_pos())
print("SCALE", peripheral.call(m.name, "getTextScale"))
try:
    m.setTextScale(99)
except peripheral.PeripheralError as e:
    print("REFUSED", e)
try:
    peripheral.call(m.name, "explode")
except peripheral.PeripheralError as e:
    print("REFUSED", e)
print("QUIET", peripheral.pull_event("monitor_touch", 1))
print("TOUCH it now")
event = peripheral.pull_event("monitor_touch", 30)
print("TOUCHED", event[1] == m.name, event[2], event[3])
