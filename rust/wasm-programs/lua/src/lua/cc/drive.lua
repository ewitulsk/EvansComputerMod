-- A ComputerCraft Disk Drive: labels, disk numbers and music discs. Needs the CC:Tweaked mod.
-- A floppy's files can't be read from an EvansComputerMod computer.
-- Written by periphgen from a definition file; change that and run periphgen again.

local peripheral = require("peripheral")

local Drive = peripheral.Typed("Drive", {"drive"}, {"isDiskPresent", "ejectDisk"})

--- returns boolean
function Drive:is_disk_present()
  return self:_invoke("isDiskPresent", 0)
end

--- returns string?
function Drive:get_disk_label()
  return self:_invoke("getDiskLabel", 0)
end

--- Name the disk; nothing removes its name.
--- label: string?
function Drive:set_disk_label(label)
  self:_invoke("setDiskLabel", 0, label)
end

--- The number of a floppy disk.
--- returns number?
function Drive:get_disk_id()
  return self:_invoke("getDiskID", 0)
end

--- Whether it holds a music disc.
--- returns boolean
function Drive:has_audio()
  return self:_invoke("hasAudio", 0)
end

--- The title of the music disc, false if the disk isn't one, nothing without a disk.
--- returns any
function Drive:get_audio_title()
  return self:_invoke("getAudioTitle", 0)
end

function Drive:play_audio()
  self:_invoke("playAudio", 0)
end

function Drive:stop_audio()
  self:_invoke("stopAudio", 0)
end

function Drive:eject_disk()
  self:_invoke("ejectDisk", 0)
end

--- Wait until a disk is put in. Whether it came within `timeout` seconds (false if not). Other
--- events are dropped while waiting.
function Drive:wait_disk(timeout)
  return (self:_wait("disk", timeout)) ~= nil
end

--- Wait until the disk is taken out. Whether it came within `timeout` seconds (false if not).
--- Other events are dropped while waiting.
function Drive:wait_eject(timeout)
  return (self:_wait("disk_eject", timeout)) ~= nil
end

return Drive
