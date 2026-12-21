"""Read-only APK identity and integrity checks for the original SpendDiary install."""
import argparse
import hashlib
from pathlib import Path
import re
import shutil
import subprocess

PACKAGE = 'in.premangshu.spenddiary'
CERT = {
    'SHA-1': 'ccc1bfda2e681d51f897877d8fcd4caf18615e57',
    'SHA-256': '8bfe8110651ca6283cb982d4a5b15bc22accb1454ea498ef80e89ad2a0e2bd0b',
}
BASELINE = '8d521bc177e9a2e988815370b7d3a9619e4f7f1ac372876637756d118bb3563b'


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def inspect(path, baseline):
    apk = str(path.resolve(strict=True))
    report = subprocess.check_output(
        [shutil.which('apksigner') or 'apksigner', 'verify', '--verbose', '--print-certs', apk], text=True)
    require('Number of signers: 1' in report.splitlines(), 'Unexpected signer count')
    for name, expected in CERT.items():
        values = re.findall(r'certificate ' + name + r' digest: ([0-9a-fA-F]+)', report)
        require(values and all(v.lower() == expected for v in values), 'Wrong signer ' + name)
    subprocess.run(['zipalign', '-c', '-P', '16', '4', apk], check=True)
    info = subprocess.check_output(['aapt', 'dump', 'badging', apk], text=True)
    identity = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'", info)
    expected = ('3', '2.1.0') if baseline else ('4', '2.2.0')
    require(identity and identity.groups() == (PACKAGE, *expected), 'Wrong package or version')
    require("sdkVersion:'26'" in info.splitlines() and "targetSdkVersion:'37'" in info.splitlines(),
            'Unexpected Android SDK range')
    require('application-debuggable' not in info, 'Debug build')
    if not baseline:
        require("uses-permission: name='android.permission.INTERNET'" in info.splitlines(),
                'Missing network permission')
    with path.open('rb') as stream:
        h = hashlib.sha256()
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(block)
    require(not baseline or h.hexdigest() == BASELINE, 'Unexpected 2.1.0 file hash')
    print(PACKAGE, *expected, path.stat().st_size, 'bytes')
    print('APK SHA-256', h.hexdigest())
    for name, digest in CERT.items():
        print('Certificate', name, bytes.fromhex(digest).hex(':').upper())


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('original', type=Path)
    parser.add_argument('update', type=Path, nargs='?')
    args = parser.parse_args()
    inspect(args.original, True)
    if args.update:
        inspect(args.update, False)
        print('Signing identity matches. Verify in-place upgrade, sign-in and sync on a test device.')
