"""Local-only search by filename, or compare one chosen keystore using JDK keytool."""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
from zipfile import ZipFile, BadZipFile

from verify_android_update import CERT, require

SUFFIXES = {'.jks', '.p12', '.keystore', '.pfx', '.pkcs12'}


def candidates(roots):
    for root in roots:
        for folder, dirs, files in os.walk(root):
            dirs[:] = [d for d in dirs if d not in {'.git', 'node_modules', '.gradle'}
                       and not (Path(folder) / d).is_symlink()]
            for name in files:
                path = Path(folder) / name
                if path.is_symlink():
                    continue
                if path.suffix.lower() in SUFFIXES:
                    yield str(path)
                elif path.suffix.lower() == '.zip' and 'spenddiary' in name.lower():
                    try:
                        with ZipFile(path) as archive:
                            for member in archive.namelist():
                                if Path(member).suffix.lower() in SUFFIXES:
                                    yield f'{path} → {member}'
                    except (OSError, BadZipFile):
                        print('Check this archive manually:', path)


def check(path, alias):
    tool = shutil.which('keytool')
    require(tool, 'JDK keytool is required for certificate comparison.')
    print('Use the local keytool prompt. Never share the password.', flush=True)
    result = subprocess.run([tool, '-J-Duser.language=en', '-J-Duser.country=US',
                             '-list', '-v', '-keystore', str(path.resolve(strict=True)),
                             '-alias', alias], stdout=subprocess.PIPE)
    require(result.returncode == 0, 'Cannot verify the selected file and alias. Check them locally.')
    report = result.stdout.decode(errors='replace')
    require('Entry type: PrivateKeyEntry' in report, 'No signing entry under this alias.')
    leaf = re.search(r'SHA256:\s*([a-fA-F0-9:]+)', report)
    require(leaf and leaf[1].replace(':', '').lower() == CERT['SHA-256'],
            'The certificate does not match SpendDiary 2.1.0. Do not use it for this update.')
    print('MATCH: SpendDiary 2.1.0 signing certificate. Keep the key private.')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('folders', nargs='*', type=Path)
    parser.add_argument('--check', type=Path)
    parser.add_argument('--alias', default='spenddiary')
    args = parser.parse_args()
    if args.check:
        check(args.check, args.alias)
    else:
        roots = args.folders or [Path.home() / d for d in ('Downloads', 'Documents', 'Desktop')]
        found = list(candidates(roots))
        print(*found, sep='\n')
        print(len(found), 'possible entries. Names alone do not establish compatibility.')
