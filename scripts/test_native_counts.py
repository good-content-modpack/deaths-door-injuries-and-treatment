from native_counts import validate
import unittest


class NativeCountsTest(unittest.TestCase):
    def test_profile_requires_both_exact_counts(self):
        header = '[01Jan2026 00:00:00.000] [Server thread/INFO] [net.minecraft.gametest.framework.GameTestServer/]: '

        def evidence(total, passed):
            return header + f'=== {total} GAME TESTS COMPLETE ===\n' + header + f'All {passed} required tests passed :)\n'

        validate(evidence(30, 30), False)
        validate(evidence(34, 34), True)
        for total, passed, epic in [(30, 30, True), (34, 34, False), (130, 30, False), (34, 30, True)]:
            with self.subTest(total=total, passed=passed, epic=epic), self.assertRaises(ValueError):
                validate(evidence(total, passed), epic)
