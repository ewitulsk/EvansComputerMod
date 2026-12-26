# programs.py: start other programs from a script (programs.lua is the same in Lua).
import shell

print("RUN " + shell.run("echo hello").strip())
p = shell.start("sleep 30000")
print("RUNNING", shell.running(p))
print("STOP", shell.stop(p), shell.running(p), shell.stop(p))
ask = shell.start("lua /programs_ask.lua")
said = ""
while "name?" not in said and shell.running(ask):
    said += shell.output(ask)
    shell.sleep(0.05)
shell.send(ask, "Ann\n")
while shell.running(ask):
    shell.sleep(0.05)
said += shell.output(ask)
print("ASK", said[said.find("hi "):].strip() if "hi " in said else None)
# Finished programs make room for new ones.
for i in range(10):
    e = shell.start("echo " + str(i))
    while shell.running(e):
        shell.sleep(0.02)
print("TEN ok")
# Controls: a program that takes too long, a command that isn't there, no command.
try:
    shell.run("sleep 30000", 0.5)
except OSError as err:
    print("SLOW", err)
print("MISSING", "nosuchprogram" in shell.run("nosuchprogram"))
try:
    shell.start(" ")
except OSError as err:
    print("EMPTY", err)
