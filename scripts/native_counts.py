#!/usr/bin/env python3
"""Check required and total completion against the selected source-native fixture profile."""
from pathlib import Path
import re
import sys

HEADER = r'^\[[^\]\r\n]+\] \[[^\]\r\n]+/INFO\] \[net\.minecraft\.gametest\.framework\.GameTestServer/\]: '
COMPLETE = re.compile(HEADER + r'=+ (\d+) GAME TESTS COMPLETE =+$', re.MULTILINE)
PASSED = re.compile(HEADER + r'All (\d+) required tests passed :\)$', re.MULTILINE)


def validate(text, include_epic):
    required = 34 if include_epic else 30
    if COMPLETE.findall(text) != [str(required)] or PASSED.findall(text) != [str(required)]:
        raise ValueError(f'Missing exact native completion for selected profile: expected {required} required/total')


if __name__ == '__main__':
    profile, log = sys.argv[1:]
    if profile not in ('true', 'false'):
        raise ValueError('Expected explicitly selected native profile flag')
    validate(Path(log).read_text(), profile == 'true')
