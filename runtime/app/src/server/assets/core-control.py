"""Pass a shutdown request from the runtime to its own Core process."""

import os
from pathlib import Path
import signal
import threading
import time


def wait_for_stop():
    request = Path("/tmp/home-runtime-control/stop")
    while not request.is_file():
        time.sleep(0.25)
    os.kill(os.getpid(), signal.SIGTERM)


threading.Thread(target=wait_for_stop, name="homeruntime-stop", daemon=True).start()
