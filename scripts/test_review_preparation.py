from pathlib import Path
import os
import signal
import tempfile
import time
import unittest
from unittest.mock import patch

import review_hearts as review
import review_hearts_production as production


class PreparationTest(unittest.TestCase):
    def test_checksum_rejects_absent_tokens_and_malformed_prefixes(self):
        for payload in (b'', b'  \n\t', b'bogus', b'\xff' * 40):
            with self.subTest(payload=payload), self.assertRaisesRegex(RuntimeError, 'Invalid Forge installer checksum'):
                production.installer_checksum(payload)
        self.assertEqual('a'*40, production.installer_checksum(b'a'*40 + b'  installer.jar\n'))

    def test_wall_clock_deadline_interrupts_blocked_operation_and_runs_cleanup(self):
        cleaned = []
        old_alarm = signal.getsignal(signal.SIGALRM)
        def blocked(*_):
            try:
                time.sleep(10)
            finally:
                cleaned.append(True)
        with self.assertRaisesRegex(TimeoutError, 'wall-clock'):
            production.prepare_with_deadline(None, None, .035, blocked)
        self.assertEqual([True], cleaned)
        self.assertEqual(old_alarm, signal.getsignal(signal.SIGALRM))
        self.assertEqual((0., 0.), signal.getitimer(signal.ITIMER_REAL))

    def test_late_return_is_rejected_even_if_alarm_did_not_run(self):
        with patch.object(production.time, 'monotonic', side_effect=[0, 2]):
            with self.assertRaises(TimeoutError):
                production.prepare_with_deadline(None, None, 1, lambda *_: 'late')

    def test_uses_correct_pins_and_hashes_selected_provider_layout(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / 'owner'
            root.mkdir()
            staged = root / 'staged'
            staged.mkdir()
            for directory in (None, str(staged)):
                files = review.provider_paths(root, directory)
                self.assertEqual(['auto-fading-survival-hud-1.0.0.jar', 'hud-notification-library-1.0.1.jar'], [p.name for p in files])
                for file in files:
                    file.parent.mkdir(exist_ok=True, parents=True)
                    file.write_bytes(b'input')
            with patch.object(review, 'ROOT', root), patch.object(review.subprocess, 'check_output', return_value=b''):
                with patch.dict(os.environ, {'BC_CUSTOM_MOD_JAR_DIR': str(staged)}):
                    old = review.source_identity()
                    review.provider_paths(root, None)[1].write_bytes(b'unused sibling')
                    self.assertEqual(old, review.source_identity())
                    review.provider_paths(root, str(staged))[1].write_bytes(b'phase changed')
                    self.assertNotEqual(old, review.source_identity())
