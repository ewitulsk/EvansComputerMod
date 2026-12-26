# cc_speaker.py: a ComputerCraft Speaker next to one of ours. Both are of type
# "speaker"; the methods tell them apart.
import peripheral

print("SPEAKERS", len(peripheral.find_all("speaker")))
s = peripheral.find("speaker", lambda p: "playNote" in p.methods())
ours = peripheral.find("speaker", lambda p: "playNote" not in p.methods())
print("OURS", ours.get_info() is not None)
print("NOTE", s.playNote("harp", 1, 12))
try:
    s.playNote("kazoo")
except peripheral.PeripheralError as e:
    print("REFUSED", e)
tone = [60 if i % 110 < 55 else -60 for i in range(24000)]   # half a second, 436 Hz
waits = 0
for i in range(5):
    while not s.playAudio(tone):    # its buffer is full: wait until it isn't
        event = peripheral.pull_event("speaker_audio_empty", 15)
        waits += event[1] == s.name
print("PLAYED", i + 1, "WAITED", waits > 0)
s.stop()
