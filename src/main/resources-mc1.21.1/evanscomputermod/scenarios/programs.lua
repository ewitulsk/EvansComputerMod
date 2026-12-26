-- programs.lua: start other programs from a script (programs.py is the same in Python).
print("RUN " .. shell.run("echo hello"):gsub("%s+$", ""))
local id = shell.start("sleep 30000")
print("RUNNING " .. tostring(shell.running(id)))
print("STOP " .. tostring(shell.stop(id)) .. " " .. tostring(shell.running(id)) .. " " .. tostring(shell.stop(id)))
local ask = shell.start("lua /programs_ask.lua")
local said = ""
while not said:find("name%?") and shell.running(ask) do
  said = said .. shell.output(ask)
  shell.sleep(0.05)
end
shell.send(ask, "Ann\n")
while shell.running(ask) do shell.sleep(0.05) end
said = said .. shell.output(ask)
print("ASK " .. tostring(said:match("hi %w+")))
-- Finished programs make room for new ones.
for i = 1, 10 do
  local e = assert(shell.start("echo " .. i))
  while shell.running(e) do shell.sleep(0.02) end
end
print("TEN ok")
-- Controls: a program that takes too long, a command that isn't there, no command.
local text, why = shell.run("sleep 30000", 0.5)
print("SLOW " .. tostring(text) .. " " .. why)
print("MISSING " .. tostring(shell.run("nosuchprogram"):find("nosuchprogram") ~= nil))
print("EMPTY " .. tostring(shell.start(" ")))
