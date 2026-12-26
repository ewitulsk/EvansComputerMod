# cc_drafted.py: an API written by periphgen on this computer.
from lib.screen import Monitor

m = Monitor.find()
m.set_text_scale(2.0)
print("DRAFTED", m.name, m.get_text_scale())
