"""Tests for Ogro test-stack host-port selection.

Author: BrunoRNS
Version: 1.1.0
"""

import socket
import unittest
from subprocess import CompletedProcess
from unittest.mock import patch

from scripts.run_ogro_test import select_classroom_port_range, select_database_port


class SelectDatabasePortTest(unittest.TestCase):
    def test_keeps_preferred_port_when_available(self):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as listener:
            listener.bind(("127.0.0.1", 0))
            preferred = str(listener.getsockname()[1])
        self.assertEqual(preferred, select_database_port(preferred))

    def test_uses_an_available_port_when_preferred_is_occupied(self):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as listener:
            listener.bind(("127.0.0.1", 0))
            listener.listen()
            occupied = listener.getsockname()[1]
            selected = int(select_database_port(str(occupied)))
            self.assertNotEqual(occupied, selected)

            with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
                probe.bind(("127.0.0.1", selected))

    def test_rejects_invalid_port(self):
        for value in ("not-a-port", "0", "65536"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                select_database_port(value)

    @patch("scripts.run_ogro_test.subprocess.run")
    def test_selects_free_classroom_range(self, run):
        run.return_value = CompletedProcess([], 0, stdout="8103-8122\n", stderr="")
        self.assertEqual("8103-8122", select_classroom_port_range({}))

    @patch("scripts.run_ogro_test.subprocess.run")
    def test_reports_when_no_classroom_range_is_free(self, run):
        run.return_value = CompletedProcess(
            [], 1, stdout="8083-8102\n", stderr="classroom_ports: no free range"
        )
        with self.assertRaisesRegex(RuntimeError, "no free range"):
            select_classroom_port_range({})


if __name__ == "__main__":
    unittest.main()
