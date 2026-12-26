# cc_network.py: what is on a ComputerCraft wired network, by its names there.
import peripheral

hub = peripheral.find("peripheral_hub")
print("HUB", hub.type, peripheral.has_type(hub.name, "modem"), hub.isWireless())
names = sorted(n for n in peripheral.names() if "_" in n)
print("NETWORK", *names)
if names:
    m = peripheral.wrap("monitor_0")
    m.setTextScale(1)
    m.clear()
    m.setCursorPos(1, 1)
    m.write("Remote")
    print("REMOTE", *m.getSize())
    chest = [n for n in names if n.startswith("minecraft:chest")][0]
    print("CHEST", peripheral.has_type(chest, "inventory"), peripheral.call(chest, "size"))
    for slot, item in peripheral.call(chest, "list").items():
        print("SLOT", slot, item["name"], item["count"])
    print("TOUCH the monitor")
    print("EVENT", *peripheral.pull_event("monitor_touch", 30)[:2])
    print("CUT the cable")
    gone = sorted(peripheral.pull_event("peripheral_detach", 30)[1] for _ in names)
    print("GONE", *gone)
    try:
        m.write("x")
    except peripheral.PeripheralError as e:
        print("REFUSED", e)
