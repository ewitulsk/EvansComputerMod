# Python bootstrap code for virtual filesystem import support
# This file is executed when the Python interpreter starts to set up
# custom import hooks that allow importing .py files from the virtual filesystem.

import sys
import builtins

# Get ModuleType from an existing module (avoids needing 'types' module)
ModuleType = type(sys)

# Save original __import__ BEFORE we do anything
_original_import = builtins.__import__

# Import shell module using the original import (before we replace it)
import shell as _terminal_module


# Libraries that come with the interpreter ({module: source}, packages without
# a dot); the computer's own files win over them.
import _libraries
_library_sources = _libraries.sources()

# Names of the modules loaded from here, as opposed to Python's own.
_ours = set()


def _find_source(fullname):
    """(path, source or None to read the file, is a package) of a module on the
    computer or in the bundled libraries, or None."""
    base = fullname.replace('.', '/')
    if _terminal_module.file_exists(base + '.py'):
        return base + '.py', None, False
    if _terminal_module.file_exists(base + '/__init__.py'):
        return base + '/__init__.py', None, True
    if fullname in _library_sources:
        return '<' + fullname + '>', _library_sources[fullname], '.' not in fullname
    return None


def _load(fullname):
    """The module `fullname` (with its parent packages), or None if it is not ours."""
    if fullname in sys.modules:
        return sys.modules[fullname]
    found = _find_source(fullname)
    if found is None:
        return None
    parent_name, _, leaf = fullname.rpartition('.')
    parent = None
    if parent_name:
        parent = _load(parent_name)
        if parent is None:
            parent = _namespace(parent_name)
        # The package's __init__ may have imported it already.
        if fullname in sys.modules:
            return sys.modules[fullname]
    module = _load_virtual_module(fullname, *found)
    if parent is not None:
        setattr(parent, leaf, module)
    return module


def _namespace(name):
    """A plain folder of modules, without an __init__.py."""
    module = sys.modules[name] = ModuleType(name)
    module.__path__ = [name.replace('.', '/')]
    module.__package__ = name
    _ours.add(name)
    above = name.rpartition('.')
    if above[0]:
        setattr(_load(above[0]) or _namespace(above[0]), above[2], module)
    return module


def _virtual_fs_import(name, globals=None, locals=None, fromlist=(), level=0):
    """Custom __import__ that checks virtual filesystem first."""

    if level > 0:
        # from . import x, inside one of our packages.
        package = (globals or {}).get('__package__') or ''
        if package not in _ours:
            return _original_import(name, globals, locals, fromlist, level)
        parts = package.split('.')
        if level > len(parts):
            raise ImportError("attempted relative import beyond top-level package")
        base = '.'.join(parts[:len(parts) - level + 1])
        full = base + '.' + name if name else base
        module = _load(full)
        if module is None:
            raise ModuleNotFoundError("No module named '" + full + "'")
        return _with_submodules(module, full, fromlist) if fromlist else module

    if name in sys.modules and name not in _ours:
        return _original_import(name, globals, locals, fromlist, level)
    module = _load(name)
    if module is None:
        return _original_import(name, globals, locals, fromlist, level)
    if fromlist:
        return _with_submodules(module, name, fromlist)
    # `import a.b` binds a.
    return sys.modules[name.partition('.')[0]]


def _with_submodules(module, name, fromlist):
    """`from package import submodule` loads the submodule."""
    if hasattr(module, '__path__'):
        for item in fromlist:
            if item != '*' and not hasattr(module, item):
                _load(name + '.' + item)
    return module


def _load_virtual_module(fullname, filepath, source, is_package):
    """Load a module from the virtual filesystem or a bundled library."""

    if source is None:
        source = _terminal_module.read_file(filepath)
    if source is None:
        raise ImportError("Cannot read " + filepath)

    # Create module
    module = ModuleType(fullname)
    module.__file__ = filepath
    module.__name__ = fullname

    if is_package:
        module.__path__ = [fullname.replace('.', '/')]
        module.__package__ = fullname
    else:
        module.__package__ = fullname.rpartition('.')[0]

    # Register before executing (handles circular imports)
    sys.modules[fullname] = module
    _ours.add(fullname)

    # Compile and execute
    try:
        code = compile(source, filepath, 'exec')
        exec(code, module.__dict__)
    except:
        del sys.modules[fullname]
        _ours.discard(fullname)
        raise

    return module


# The `peripheral` module is Python source shipped inside the native
# `_peripheral` module; build it once so `import peripheral` finds it in
# sys.modules.
import _peripheral as _peripheral_native
_peripheral_module = ModuleType('peripheral')
_peripheral_module.__file__ = '<peripheral>'
exec(compile(_peripheral_native._source, '<peripheral>', 'exec'), _peripheral_module.__dict__)
sys.modules['peripheral'] = _peripheral_module

# `sensors` (Wired Sensor Module / lidar helpers) ships the same way.
_sensors_module = ModuleType('sensors')
_sensors_module.__file__ = '<sensors>'
exec(compile(_peripheral_native._sensors_source, '<sensors>', 'exec'), _sensors_module.__dict__)
sys.modules['sensors'] = _sensors_module

# `controller` (Wireless Xbox Controller) too.
_controller_module = ModuleType('controller')
_controller_module.__file__ = '<controller>'
exec(compile(_peripheral_native._controller_source, '<controller>', 'exec'), _controller_module.__dict__)
sys.modules['controller'] = _controller_module

# `audio` (Speaker / /dev/audio).
_audio_module = ModuleType('audio')
_audio_module.__file__ = '<audio>'
exec(compile(_peripheral_native._audio_source, '<audio>', 'exec'), _audio_module.__dict__)
sys.modules['audio'] = _audio_module

# `cards` (card readers, NFC readers, printers, .card designs).
_cards_module = ModuleType('cards')
_cards_module.__file__ = '<cards>'
exec(compile(_peripheral_native._cards_source, '<cards>', 'exec'), _cards_module.__dict__)
sys.modules['cards'] = _cards_module

# `phone` (the phone's number, calls, texts and contacts, over telephonyd).
_phone_module = ModuleType('phone')
_phone_module.__file__ = '<phone>'
exec(compile(_peripheral_native._phone_source, '<phone>', 'exec'), _phone_module.__dict__)
sys.modules['phone'] = _phone_module

# `radio` (SDR flowgraphs) ships inside the native `_radio` module.
import _radio as _radio_native
_radio_module = ModuleType('radio')
_radio_module.__file__ = '<radio>'
exec(compile(_radio_native._source, '<radio>', 'exec'), _radio_module.__dict__)
sys.modules['radio'] = _radio_module

# `ui` (GUI apps over ecm-ui) ships inside the native `_ui` module.
import _ui as _ui_native
_ui_module = ModuleType('ui')
_ui_module.__file__ = '<ui>'
exec(compile(_ui_native._source, '<ui>', 'exec'), _ui_module.__dict__)
sys.modules['ui'] = _ui_module

# `web` (web servers and CGI scripts for the Browser) ships inside the native `_web` module.
import _web as _web_native
_web_module = ModuleType('web')
_web_module.__file__ = '<web>'
exec(compile(_web_native._source, '<web>', 'exec'), _web_module.__dict__)
sys.modules['web'] = _web_module

# `auth` (accounts on an Auth server) ships inside the native `_auth` module.
import _auth as _auth_native
_auth_module = ModuleType('auth')
_auth_module.__file__ = '<auth>'
exec(compile(_auth_native._source, '<auth>', 'exec'), _auth_module.__dict__)
sys.modules['auth'] = _auth_module

# Replace __import__ with our custom version
builtins.__import__ = _virtual_fs_import


# === Redirect sys.stdout/sys.stderr to terminal ===
# This makes Python's built-in print() and expression display work.

class _TerminalWriter:
    """File-like object that writes to the terminal via the terminal module."""
    def __init__(self):
        self.encoding = 'utf-8'
        self.errors = 'strict'
    def write(self, s):
        if s:
            _terminal_module.write(str(s))
        return len(s) if s else 0
    def flush(self):
        pass
    def fileno(self):
        raise OSError("no file descriptor in WASM environment")
    def isatty(self):
        return True
    def readable(self):
        return False
    def writable(self):
        return True

sys.stdout = _TerminalWriter()
sys.stderr = _TerminalWriter()


# === Replace builtin input() with the echoing version from the shell module ===
# The default Rust stdin read_line() doesn't echo characters as the user types,
# so we route input() through shell.input() which reads byte-by-byte and echoes.
def _shell_input(prompt=""):
    return _terminal_module.input(prompt)
builtins.input = _shell_input
