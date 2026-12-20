"""Run with: python3 -I tests/casa_reports_test.py casa_reports.py (no Home Assistant needed).

Home Assistant warns from inside a patched Path.read_text when it is called in the event loop.
In 0.2.28 that warning re-entered the reporter while it held its lock and froze Home Assistant.
"""
import importlib.util
import logging
import pathlib
import sys
import threading

original_read_text = pathlib.Path.read_text


def detecting_read_text(self, *args, **kwargs):
    # Like homeassistant.util.loop: any file read here is reported with a warning.
    logging.getLogger("homeassistant.util.loop").warning("Detected blocking call to read_text")
    return original_read_text(self, *args, **kwargs)


pathlib.Path.read_text = detecting_read_text
spec = importlib.util.spec_from_file_location("casa_reports", sys.argv[1])
reporter = importlib.util.module_from_spec(spec)
spec.loader.exec_module(reporter)
reporter._last = -1e9  # As on a device that has been up for a while.
logging.basicConfig(level=logging.WARNING, stream=open("/dev/null", "w"))


def log_errors():
    log = logging.getLogger("homeassistant")
    for _ in range(3):
        try:
            raise PermissionError(13, "Permission denied")
        except PermissionError:
            log.exception("Error doing job: Task exception was never retrieved")
    log.warning("plain warning")


worker = threading.Thread(target=log_errors, daemon=True)
worker.start()
worker.join(5)
assert not worker.is_alive(), "logging an error froze inside the reporter"
assert reporter._sent >= 1, "the error was not queued for the worker"
print("logging errors and blocking-call warnings never blocks; reports are queued")
