from pathlib import Path
import stat
import tempfile
import unittest
from unittest.mock import patch

import review_display


class ReviewDisplayTest(unittest.TestCase):
    def test_commands_disable_tcp_and_require_per_run_private_authority(self):
        with tempfile.TemporaryDirectory() as root:
            directory = Path(root)
            with patch.object(review_display, 'socket_path', return_value=directory / 'unused'):
                first = review_display.make_authority(directory, 394)
                second = review_display.make_authority(directory, 394)
            self.assertNotEqual(first, second)
            self.assertNotEqual(first.read_bytes(), second.read_bytes())
            self.assertEqual(0o600, stat.S_IMODE(first.stat().st_mode))
            self.assertIn(b'MIT-MAGIC-COOKIE-1', first.read_bytes())
            command = review_display.xvfb_command(394, first)
            self.assertEqual('tcp', command[command.index('-nolisten') + 1])
            self.assertEqual(str(first), command[command.index('-auth') + 1])
            self.assertNotIn('-ac', command)
            self.assertNotIn('-listen', command)

    def test_existing_socket_path_is_not_reused(self):
        with tempfile.TemporaryDirectory() as root:
            directory = Path(root)
            occupied = directory / 'display'
            occupied.touch()
            with patch.object(review_display, 'socket_path', return_value=occupied):
                with self.assertRaisesRegex(RuntimeError, 'existing review display'):
                    review_display.make_authority(directory, 394)
            self.assertEqual([occupied], list(directory.iterdir()))
