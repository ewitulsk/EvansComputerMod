"""Peripherals: blocks next to the computer and modules in its bays.

    import peripheral

    peripheral.names()                 # ['left', 'left_bay_1']
    link = peripheral.find("redstone_link")
    link.set_channel(0, "minecraft:red_dye", "minecraft:red_dye", "tx")
    link.set_output(0, 15)

    event = peripheral.pull_event("redstone_link", timeout=5)
    if event:
        name, attachment, channel, power, old = event

Attachment names: sides "front", "back", "left", "right", "top", "bottom"
(left/right as for redstone sides) and bay slots "left_bay_1", "left_bay_2",
"right_bay_1", "right_bay_2".

Events are tuples (event, attachment, *args). Built-in events:
    ("peripheral", name, type)       something was attached
    ("peripheral_detach", name)      it went away

With the CC:Tweaked mod installed, ComputerCraft's peripherals work the same
way, with their own method names, which may also be written in snake_case:

    m = peripheral.find("monitor")
    m.setTextScale(0.5)                # or m.set_text_scale(0.5)
    w, h = m.getSize()                 # several results are a tuple

`Typed` is the base of APIs made for one kind of peripheral.
"""

import _peripheral


class PeripheralError(Exception):
    """Raised when a peripheral rejects a call (bad argument, no such peripheral, ...)."""


def attached():
    """[(name, type), ...] for everything attached to this computer."""
    return _peripheral.list()


def names():
    """Names of all attached peripherals."""
    return [n for n, _ in _peripheral.list()]


def is_present(name):
    return any(n == name for n, _ in _peripheral.list())


def get_type(name):
    """Type of the peripheral attached as `name`, or None."""
    for n, t in _peripheral.list():
        if n == name:
            return t
    return None


def get_types(name):
    """Every type of the peripheral attached as `name`, its main one first, or
    None. (A ComputerCraft wired modem is a 'modem' and a 'peripheral_hub'.)"""
    for n, types in _peripheral.types():
        if n == name:
            return types
    return None


def has_type(name, type):
    """Whether the peripheral attached as `name` is a `type` (any of its types)."""
    return type in (get_types(name) or ())


def get_methods(name):
    """Method names of the peripheral attached as `name`, or None."""
    ok, result = _peripheral.methods(name)
    return result[1] if ok else None


def call(name, method, *args):
    """Call `method` on the peripheral attached as `name`. A method with
    several results returns a tuple."""
    ok, result = _peripheral.call(name, method, list(args))
    if not ok:
        raise PeripheralError(result)
    return result


def _plain(method):
    return method.replace("_", "").lower()


class Peripheral:
    """A wrapped peripheral: its methods are attributes, e.g. link.set_output(0, 15)."""

    def __init__(self, name, type, methods):
        self.name = name
        self.type = type
        self._methods = list(methods)
        self._plain = set(_plain(m) for m in self._methods)

    def methods(self):
        return list(self._methods)

    def call(self, method, *args):
        return call(self.name, method, *args)

    def __getattr__(self, attr):
        # The computer finds setTextScale for set_text_scale.
        if attr.startswith("_") or (attr not in self._methods and _plain(attr) not in self._plain):
            raise AttributeError("%s peripheral '%s' has no method '%s'" % (self.type, self.name, attr))
        name = self.name

        def method(*args):
            return call(name, attr, *args)

        method.__name__ = attr
        return method

    def __dir__(self):
        return ["name", "type", "methods", "call"] + self._methods

    def __eq__(self, other):
        return isinstance(other, Peripheral) and other.name == self.name and other.type == self.type

    def __hash__(self):
        return hash((self.name, self.type))

    def __repr__(self):
        return "<peripheral %s '%s'>" % (self.type, self.name)


def wrap(name):
    """Peripheral attached as `name`, or None."""
    ok, result = _peripheral.methods(name)
    if not ok:
        return None
    return Peripheral(name, result[0], result[1])


def find_all(type, filter=None):
    """Every attached peripheral of `type`, in attachment order; with `filter`,
    those for which filter(peripheral) is true."""
    out = []
    for n, types in _peripheral.types():
        if type in types:
            p = wrap(n)
            if p is not None and (filter is None or filter(p)):
                out.append(p)
    return out


def find(type, filter=None):
    """First attached peripheral of `type` (for which filter(peripheral) is
    true, if given), or None."""
    for n, types in _peripheral.types():
        if type in types:
            p = wrap(n)
            if p is not None and (filter is None or filter(p)):
                return p
    return None


def pull_event(filter=None, timeout=None):
    """Wait for the next event (named `filter`, if given) and return it as
    (event, attachment, *args). Other events are discarded while waiting.
    `timeout` in seconds; None waits forever, 0 only checks. Returns None
    on timeout."""
    if timeout is None:
        ms = -1
    else:
        ms = min(max(0, int(timeout * 1000)), 2147483647)
    return _peripheral.wait_event(filter, ms)


class Typed(Peripheral):
    """Base of an API for one kind of peripheral. `periphgen python` writes
    such classes from a definition file; by hand:

        class Lamp(peripheral.Typed):
            TYPES = ("lamp",)                # what it may be
            REQUIRES = ("setBrightness",)    # methods it must have

            def set_brightness(self, level):
                self._invoke("setBrightness", 1, (level,))

        lamp = Lamp.find()                   # or Lamp.wrap("left"); None if there is none

    Everything else about the peripheral still works: lamp.call("x"), lamp.x().
    """

    TYPES = ()
    REQUIRES = ()

    @classmethod
    def _of(cls, name, types):
        if not any(t in cls.TYPES for t in types):
            return None
        ok, result = _peripheral.methods(name)
        if not ok or any(m not in result[1] for m in cls.REQUIRES):
            return None
        return cls(name, result[0], result[1])

    @classmethod
    def find_all(cls, filter=None):
        """Every attached peripheral this class is for."""
        out = [cls._of(n, types) for n, types in _peripheral.types()]
        return [p for p in out if p is not None and (filter is None or filter(p))]

    @classmethod
    def find(cls, filter=None):
        """The first attached peripheral this class is for, or None."""
        found = cls.find_all(filter)
        return found[0] if found else None

    @classmethod
    def wrap(cls, name):
        """The peripheral attached as `name`, or None if it isn't one this class is for."""
        return cls._of(name, get_types(name) or ())

    def _invoke(self, method, required, args):
        """Call `method`, leaving out the Nones at the end of `args` after the first `required`."""
        args = list(args)
        while len(args) > required and args[-1] is None:
            args.pop()
        return call(self.name, method, *args)

    def _wait(self, event, timeout):
        """This peripheral's next `event`: its values after the name, or None on timeout."""
        import time
        deadline = None if timeout is None else time.time() + timeout
        while True:
            left = None if deadline is None else max(0, deadline - time.time())
            got = pull_event(event, left)
            if got is None:
                return None
            if len(got) > 1 and got[1] == self.name:
                return got[2:]
