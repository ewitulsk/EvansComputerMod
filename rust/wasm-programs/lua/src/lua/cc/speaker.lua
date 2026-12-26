-- A ComputerCraft Speaker: note block notes and Minecraft sounds. Needs the CC:Tweaked mod.
-- (EvansComputerMod's own Speaker is also a 'speaker'; this class leaves it out. For that one
-- use the audio module.)
-- Written by periphgen from a definition file; change that and run periphgen again.

local peripheral = require("peripheral")

local Speaker = peripheral.Typed("Speaker", {"speaker"}, {"playNote", "playSound"})

--- Play a note block note, such as harp or bell. Volume 0 to 3 (1 if left out), pitch 0 to 24
--- (12 if left out). False if the speaker can't play another note this tick.
--- instrument: string, volume: number?, pitch: number?; returns boolean
function Speaker:play_note(instrument, volume, pitch)
  return self:_invoke("playNote", 1, instrument, volume, pitch)
end

--- Play a Minecraft sound, such as minecraft:block.bell.use. Volume 0 to 3, speed 0.5 to 2
--- (both 1 if left out). False if the speaker is busy.
--- sound: string, volume: number?, pitch: number?; returns boolean
function Speaker:play_sound(sound, volume, pitch)
  return self:_invoke("playSound", 1, sound, volume, pitch)
end

--- Play up to 131072 samples (-128 to 127) at 48 kHz. False if its buffer is full:
--- wait_audio_empty, then try again.
--- samples: table, volume: number?; returns boolean
function Speaker:play_audio(samples, volume)
  return self:_invoke("playAudio", 1, samples, volume)
end

function Speaker:stop()
  self:_invoke("stop", 0)
end

--- Wait until play_audio takes more samples. Whether it came within `timeout` seconds (false if
--- not). Other events are dropped while waiting.
function Speaker:wait_audio_empty(timeout)
  return (self:_wait("speaker_audio_empty", timeout)) ~= nil
end

return Speaker
