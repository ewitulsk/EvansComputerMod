# cc_typed.py: the cc library that comes with Python.
import peripheral
from cc.monitor import Monitor
from cc.speaker import Speaker

m = Monitor.find()
m.set_text_scale(1.0)
m.set_background_colour(2048)
m.clear()
m.set_cursor_pos(1, 1)
m.write("Typed")
w, h = m.get_size()
print("PYTHON", w, h, m.get_text_scale(), m.is_colour())
print("GENERIC", m.getSize() == (w, h), m.call("getTextScale"))
print("SPEAKER", Speaker.find())
print("TOUCH it now")
print("TOUCHED", *m.wait_touch(30))
