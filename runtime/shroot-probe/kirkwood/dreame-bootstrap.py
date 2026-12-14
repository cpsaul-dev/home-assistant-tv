"""Expose the bundled wheel and load Alpine compatibility only for PyMiniRacer."""
import ctypes
from importlib.machinery import PathFinder
from pathlib import Path
import sys

root = Path(__file__).parent


class MiniRacerCompatibility:
    def find_spec(self, fullname, path=None, target=None):
        if fullname != "py_mini_racer":
            return None
        spec = PathFinder.find_spec(fullname, path, target)
        if spec is not None:
            ctypes.CDLL(str(root / "lib/libgcompat.so.0"), mode=ctypes.RTLD_GLOBAL)
            sys.meta_path.remove(self)
        return spec


# Let packages already installed by Home Assistant take precedence.
sys.path.append(str(root / "site"))
sys.meta_path.insert(0, MiniRacerCompatibility())
