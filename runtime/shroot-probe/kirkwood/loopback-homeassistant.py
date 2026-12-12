"""Start the isolated Core fixture with a loopback adapter on restricted Android."""
import errno
import runpy
import sys

import ifaddr

get_adapters = ifaddr.get_adapters


def adapters(*args, **kwargs):
    try:
        return get_adapters(*args, **kwargs)
    except OSError as error:
        if error.errno not in (errno.EACCES, errno.EPERM):
            raise
        return [ifaddr.Adapter("lo", "lo", [ifaddr.IP("127.0.0.1", 8, "lo")], index=1)]


ifaddr.get_adapters = adapters
sys.argv[0] = "homeassistant"
runpy.run_module("homeassistant", run_name="__main__", alter_sys=True)
