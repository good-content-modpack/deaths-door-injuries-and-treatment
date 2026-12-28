"""Disposable review display policy: authenticated, Unix-only, never a shared display."""
import os
from pathlib import Path
import secrets
import socket
import struct
import tempfile
import time


def socket_path(display):
    if not 0 <= display <= 65535:
        raise ValueError('Invalid X display number')
    return Path('/tmp/.X11-unix') / f'X{display}'  # X server socket, not a scratch path.


def make_authority(directory, display):
    endpoint = socket_path(display)
    if endpoint.exists() or endpoint.is_symlink():
        raise RuntimeError(f'Refusing existing review display: :{display}')
    # Xauthority FamilyWild, display number, standard authentication name and per-run secret.
    def field(raw):
        return struct.pack('!H', len(raw)) + raw

    handle, path = tempfile.mkstemp(dir=directory, prefix='review-Xauthority-')
    with os.fdopen(handle, 'wb') as stream:
        stream.write(struct.pack('!H', 65535) + field(b'') + field(str(display).encode('ascii'))
                     + field(b'MIT-MAGIC-COOKIE-1') + field(secrets.token_bytes(16)))
    return Path(path)


def xvfb_command(display, authority):
    return ['unshare', '-Ur', 'Xvfb', f':{display}', '-screen', '0', '1920x1080x24',
            '-nolisten', 'tcp', '-auth', str(authority), '-noreset']


def wait_unix_display(process, display):
    for _ in range(50):
        if process.poll() is not None:
            raise RuntimeError('Owned Xvfb exited; inspect the attempt Xvfb log')
        try:
            with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as client:
                client.settimeout(.2)
                client.connect(str(socket_path(display)))
            return
        except OSError:
            time.sleep(.1)
    raise RuntimeError('Xvfb Unix display did not become ready')