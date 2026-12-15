"""Pruebas del agente. Las acciones de energía se sustituyen: nunca se ejecutan."""
import http.client
import importlib.util
import json
import os
import socket
import ssl
import sys
import tempfile
import threading
import time
import unittest
from pathlib import Path
from unittest import mock

AGENT = Path(__file__).resolve().parents[1] / "agent" / "agent.py"


class AgentTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        with socket.socket() as s:
            s.bind(("127.0.0.1", 0))
            cls.port = s.getsockname()[1]
        env = {
            "XDG_CONFIG_HOME": cls.tmp.name,
            "APPDATA": cls.tmp.name,
            "POWER_CONTROL_PORT": str(cls.port),
        }
        with mock.patch.dict(os.environ, env):
            spec = importlib.util.spec_from_file_location("agent", AGENT)
            cls.agent = importlib.util.module_from_spec(spec)
            sys.modules["agent"] = cls.agent
            spec.loader.exec_module(cls.agent)
        cls.actions = []
        cls.agent.execute_action = lambda action: (cls.actions.append(action) or True, "simulada")
        cls.agent.init_agent()
        cls.token = cls.agent.load_config()["token"]
        threading.Thread(target=cls.agent.serve, daemon=True).start()
        for _ in range(50):
            try:
                socket.create_connection(("127.0.0.1", cls.port), timeout=1).close()
                break
            except OSError:
                time.sleep(0.1)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def request(self, method, path, body=None, token=None):
        # Certificado autofirmado: la app lo valida por huella
        context = ssl._create_unverified_context()
        con = http.client.HTTPSConnection("127.0.0.1", self.port, timeout=5, context=context)
        headers = {"Authorization": f"Bearer {token}".encode()} if token else {}
        con.request(method, path, body, headers)
        res = con.getresponse()
        data = json.loads(res.read())
        con.close()
        return res.status, data

    def test_health_is_public(self):
        self.assertEqual(self.request("GET", "/health")[0], 200)

    def test_requires_valid_token(self):
        for token in (None, "incorrecto", "contraseña"):
            self.assertEqual(self.request("GET", "/api/status", token=token)[0], 401)
        self.assertEqual(self.request("GET", "/api/status", token=self.token)[0], 200)

    def test_rejects_invalid_bodies(self):
        for body in ("no json", "[]", '{"action": []}', '{"action": "format"}'):
            self.assertEqual(self.request("POST", "/api/action", body, self.token)[0], 400, body)
        self.assertEqual(self.actions, [])

    def test_accepts_allowed_action(self):
        with mock.patch.object(self.agent.time, "sleep"):
            status, _ = self.request("POST", "/api/action", '{"action": "lock"}', self.token)
            self.assertEqual(status, 202)
            for _ in range(1000):
                if self.actions:
                    break
                threading.Event().wait(0.005)
        self.assertEqual(self.actions, ["lock"])
        self.actions.clear()

    def test_idle_client_does_not_block_others(self):
        with socket.create_connection(("127.0.0.1", self.port)):
            self.assertEqual(self.request("GET", "/health")[0], 200)

    def test_only_private_networks(self):
        self.assertTrue(self.agent.private_ip_allowed("192.168.1.20"))
        self.assertFalse(self.agent.private_ip_allowed("8.8.8.8"))


if __name__ == "__main__":
    unittest.main()
