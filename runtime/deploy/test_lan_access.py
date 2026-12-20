"""Regression checks for the managed Home Assistant listener."""
import importlib.util
import json
from pathlib import Path
import socket
import tempfile
import types
import unittest
from unittest.mock import patch

ASSET = Path(__file__).resolve().parents[1] / "app/src/server/assets/lan-access.py"
SPEC = importlib.util.spec_from_file_location("lan_access", ASSET)
LAN_ACCESS = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(LAN_ACCESS)

CONFIG = (
    "default_config:\nhttp:\n  server_host: 127.0.0.1\n  server_port: 18127\n"
    "automation: !include automations.yaml\n"
)


class LanAccessTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.directory = Path(temporary.name)
        self.settings = self.directory / "configuration.yaml"
        self.settings.write_text(CONFIG)
        module = types.ModuleType("homeassistant.components.onboarding.const")
        module.STEPS = ("user", "core_config", "analytics", "integration")
        modules = patch.dict("sys.modules", {module.__name__: module})
        modules.start()
        self.addCleanup(modules.stop)
        self.steps = module.STEPS

    def change(self, address):
        return LAN_ACCESS.change_listener(self.directory, "18127", address)

    def test_requires_completed_onboarding(self):
        self.assertEqual(self.change("192.168.1.15"), 11)
        self.assertEqual(self.settings.read_text(), CONFIG)

    def test_rejects_non_lan_address(self):
        self.assertEqual(self.change("8.8.8.8"), 13)
        self.assertEqual(self.settings.read_text(), CONFIG)

    def test_enables_and_disables_without_rewriting_other_settings(self):
        storage = self.directory / ".storage"
        storage.mkdir()
        (storage / "onboarding").write_text(json.dumps({"data": {"done": self.steps}}))
        self.assertEqual(self.change("192.168.1.15"), 0)
        self.assertEqual(self.settings.read_text(),
                         CONFIG.replace("server_host: 127.0.0.1",
                                        "server_host: [127.0.0.1, 192.168.1.15]"))
        self.assertEqual(self.change(""), 0)
        self.assertEqual(self.settings.read_text(), CONFIG)

    def test_withdraws_stale_listener_on_network_change(self):
        enabled = CONFIG.replace("server_host: 127.0.0.1",
                                 "server_host: [127.0.0.1, 192.168.1.15]")
        self.settings.write_text(enabled)
        self.assertEqual(LAN_ACCESS.withdraw_stale_listener(self.directory, "18127",
                                                           "192.168.1.15"), 0)
        self.assertEqual(self.settings.read_text(), enabled)
        self.assertEqual(LAN_ACCESS.withdraw_stale_listener(self.directory, "18127",
                                                           "192.168.2.15"), 0)
        self.assertEqual(self.settings.read_text(), CONFIG)

    def test_preserves_symlink(self):
        target = self.directory / "custom.yaml"
        self.settings.rename(target)
        self.settings.symlink_to(target)
        self.assertEqual(self.change(""), 12)
        self.assertTrue(self.settings.is_symlink())
        self.assertEqual(target.read_text(), CONFIG)

    def test_preserves_custom_http_configuration(self):
        custom = CONFIG.replace("server_port: 18127", "server_port: 8123")
        self.settings.write_text(custom)
        self.assertEqual(self.change(""), 12)
        self.assertEqual(self.settings.read_text(), custom)

    def test_updates_persisted_listener_without_touching_other_values(self):
        storage = self.directory / ".storage"
        storage.mkdir()
        (storage / "onboarding").write_text(json.dumps({"data": {"done": self.steps}}))
        record = storage / "http"
        stable = {"server_port": 18127, "server_host": ["127.0.0.1"], "ip_ban_enabled": True}
        document = {"version": 3, "key": "http", "data": {"stable": stable, "pending": None}}
        record.write_text(json.dumps(document))
        self.assertEqual(self.change("192.168.1.15"), 0)
        actual = json.loads(record.read_text())["data"]["stable"]
        self.assertEqual(actual, {**stable, "server_host": ["127.0.0.1", "192.168.1.15"]})
        self.assertEqual(self.change(""), 0)
        self.assertEqual(json.loads(record.read_text()), document)

    def test_leaves_persisted_user_changes_untouched(self):
        storage = self.directory / ".storage"
        storage.mkdir()
        (storage / "onboarding").write_text(json.dumps({"data": {"done": self.steps}}))
        record = storage / "http"
        stable = {"server_port": 18128, "server_host": ["127.0.0.1"]}
        document = {"version": 3, "key": "http", "data": {"stable": stable, "pending": None}}
        record.write_text(json.dumps(document))
        self.assertEqual(self.change("192.168.1.15"), 12)
        self.assertEqual(self.settings.read_text(), CONFIG)
        self.assertEqual(json.loads(record.read_text()), document)

    def test_port_rejects_reserved_and_busy_values(self):
        self.assertEqual(LAN_ACCESS.change_port(self.directory, "18127", "443"), 14)
        with socket.socket() as busy:
            busy.bind(("127.0.0.1", 0))
            port = str(busy.getsockname()[1])
            self.assertEqual(LAN_ACCESS.change_port(self.directory, "18127", port), 15)
        self.assertEqual(self.settings.read_text(), CONFIG)

    def test_port_updates_yaml_and_persisted_http_settings(self):
        storage = self.directory / ".storage"
        storage.mkdir()
        record = storage / "http"
        stable = {"server_port": 18127, "server_host": ["127.0.0.1"], "ip_ban_enabled": True}
        record.write_text(json.dumps({"version": 3, "key": "http",
                                      "data": {"stable": stable, "pending": None}}))
        with patch.object(LAN_ACCESS.socket, "socket"):
            self.assertEqual(LAN_ACCESS.change_port(self.directory, "18127", "18129"), 0)
        self.assertEqual(self.settings.read_text(), CONFIG.replace("18127", "18129"))
        self.assertEqual(LAN_ACCESS.configured_port(self.settings, "18127"), "18129")
        actual = json.loads(record.read_text())["data"]["stable"]
        self.assertEqual(actual, {**stable, "server_port": 18129})

    def test_interrupted_port_change_restores_previous_configuration(self):
        storage = self.directory / ".storage"
        storage.mkdir()
        record = storage / "http"
        stable = {"server_port": 18127, "server_host": ["127.0.0.1"]}
        original = json.dumps({"version": 3, "key": "http",
                               "data": {"stable": stable, "pending": None}})
        record.write_text(original)
        replace_text = LAN_ACCESS.replace_text

        def interrupt_before_http_write(path, contents):
            if path == record:
                raise KeyboardInterrupt
            replace_text(path, contents)

        with patch.object(LAN_ACCESS.socket, "socket"), patch.object(
            LAN_ACCESS, "replace_text", side_effect=interrupt_before_http_write
        ):
            with self.assertRaises(KeyboardInterrupt):
                LAN_ACCESS.change_port(self.directory, "18127", "18129")
        self.assertIn("18129", self.settings.read_text())
        self.assertEqual(LAN_ACCESS.recover_listener(self.directory), 0)
        self.assertEqual(self.settings.read_text(), CONFIG)
        self.assertEqual(record.read_text(), original)
        self.assertFalse((self.directory / ".home-runtime-http-change").exists())

    def test_retired_yaml_keeps_listener_managed_and_preserves_other_blocks(self):
        storage = self.directory / ".storage"
        storage.mkdir()
        record = storage / "http"
        stable = {"server_port": 18127, "server_host": ["127.0.0.1"]}
        document = {"version": 3, "key": "http",
                    "data": {"stable": stable, "pending": None, "yaml_migration_done": True}}
        record.write_text(json.dumps(document))
        LAN_ACCESS.retire_migrated_yaml(self.directory, "18127")
        expected = "default_config:\nautomation: !include automations.yaml\n"
        self.assertEqual(self.settings.read_text(), expected)
        with patch.object(LAN_ACCESS.socket, "socket"):
            self.assertEqual(LAN_ACCESS.change_port(self.directory, "18127", "18129"), 0)
        self.assertEqual(self.settings.read_text(), expected)
        self.assertEqual(LAN_ACCESS.configured_port(self.settings, "18127"), "18129")
        self.assertEqual(json.loads(record.read_text())["data"]["stable"]["server_port"], 18129)

    def test_retirement_keeps_http_block_with_custom_options(self):
        storage = self.directory / ".storage"
        storage.mkdir()
        record = storage / "http"
        stable = {"server_port": 18127, "server_host": ["127.0.0.1"]}
        document = {"version": 3, "key": "http",
                    "data": {"stable": stable, "pending": None, "yaml_migration_done": True}}
        record.write_text(json.dumps(document))
        updated = CONFIG.replace("18127\n", "18127\n  use_x_frame_options: false\n")
        self.settings.write_text(updated)
        LAN_ACCESS.retire_migrated_yaml(self.directory, "18127")
        self.assertEqual(self.settings.read_text(), updated)
        self.assertFalse((self.directory / LAN_ACCESS.MANAGED_HTTP).exists())


if __name__ == "__main__":
    unittest.main()
