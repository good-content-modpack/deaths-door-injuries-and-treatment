"""Unit tests only; never launches subprocesses, a server, Gradle, or Xvfb."""
import concurrent.futures
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock, patch

from review_hearts import stop
from review_hearts_production import new_attempt


class ReviewOwnershipTest(unittest.TestCase):
    def test_quiet_cleanup_does_not_signal_a_reaped_process_group(self):
        exited = Mock(pid=123, returncode=0)
        exited.poll.return_value = 0
        with patch('review_hearts.os.killpg') as kill_group:
            stop(exited)
            kill_group.assert_not_called()
        exited.wait.assert_not_called()

    def test_active_owner_is_signalled_then_reaped(self):
        active = Mock(pid=123)
        active.poll.return_value = None
        with patch('review_hearts.os.killpg') as kill_group:
            stop(active)
            self.assertEqual(kill_group.call_args.args[0], active.pid)
            kill_group.assert_called_once()
        active.wait.assert_called_once_with(timeout=20)

    def test_same_profile_never_reuses_an_interrupted_attempt(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            previous = new_attempt(root, 'WITH_MAX')
            marker = previous / 'client.log'
            marker.write_text('previous attempt')
            with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
                first, second = list(pool.map(lambda _: new_attempt(root, 'WITH_MAX'), range(2)))
            self.assertEqual(len({previous, first, second}), 3)
            self.assertTrue(first.is_dir() and second.is_dir())
            self.assertEqual(marker.read_text(), 'previous attempt')


if __name__ == '__main__':
    unittest.main()
