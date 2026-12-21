"""Build an owner-signed candidate locally. No publishing or installation."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

from check_signer import check
from verify_android_update import CERT, PACKAGE, inspect, require

ROOT = Path(__file__).resolve().parents[1]
APP_ID = '1:535781260749:android:004ed344e1a08b92059884'
PROJECT = 'spenddiary-eb774'


def check_config(path):
    data = json.loads(path.read_text(encoding='utf-8-sig'))
    project = data['project_info']
    require(project['project_id'] == PROJECT and str(project['project_number']) == APP_ID.split(':')[1],
            'Unexpected Firebase project')
    matches = [client for client in data['client']
               if client['client_info'].get('android_client_info', {}).get('package_name') == PACKAGE]
    require(len(matches) == 1 and matches[0]['client_info']['mobilesdk_app_id'] == APP_ID,
            'Unexpected Android registration')
    client = matches[0]
    oauth = client.get('oauth_client', [])
    require(any(c.get('client_type') == 3 and c.get('client_id', '').endswith('.apps.googleusercontent.com')
                for c in oauth), 'Missing web OAuth client')
    require(any(c.get('client_type') == 1 and c.get('android_info', {}).get('package_name') == PACKAGE
                and c['android_info'].get('certificate_hash', '').lower().replace(':', '') == CERT['SHA-1']
                for c in oauth), 'Refresh your Android configuration after registering the release SHA-1')
    require(any(item.get('current_key') for item in client.get('api_key', [])), 'Missing Android API key')


def run(*args, **kwargs):
    command = [str(arg) for arg in args]
    command[0] = shutil.which(command[0]) or command[0]
    subprocess.run(command, cwd=ROOT, check=True, **kwargs)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('original', type=Path, help='Original 2.1.0 APK')
    parser.add_argument('--check-only', action='store_true', help='Only check the original and Firebase config')
    parser.add_argument('--out', type=Path, default=Path('SpendDiary-2.2.0.apk'))
    parser.add_argument('--alias', default='spenddiary')
    args = parser.parse_args()
    inspect(args.original, True)
    config = ROOT / 'native/google-services.json'
    output = args.out.absolute()
    if not args.check_only:
        require(output.suffix.lower() == '.apk' and not os.path.lexists(output), 'Choose a fresh .apk output path')
        require('KEYSTORE' in os.environ, 'Set KEYSTORE to the original private keystore path on this computer')
        key = Path(os.environ['KEYSTORE']).resolve(strict=True)
        require(key.is_file() and ROOT not in key.parents, 'Keep the keystore outside this repository')
        check(key, args.alias)
    with tempfile.TemporaryDirectory(prefix='diary-build-') as name:
        folder = Path(name)
        staged = folder / 'google-services.json'
        created = False
        try:
            if not os.path.lexists(config):
                cli = shutil.which('firebase')
                require(cli, 'Install and sign in to the official Firebase CLI or provide native/google-services.json')
                run(cli, 'apps:sdkconfig', 'ANDROID', APP_ID, '--project', PROJECT,
                    '--non-interactive', '--out', staged, stdout=subprocess.DEVNULL)
                check_config(staged)
                if not args.check_only:
                    with config.open('xb') as stream:
                        created = True
                        stream.write(staged.read_bytes())
            else:
                require(config.is_file() and not config.is_symlink(), 'Expected a regular Android config file')
                check_config(config)
            print('Firebase project, app, package, web client and signing SHA-1 verified.')
            if args.check_only:
                return
            wrapper = ROOT / 'android' / ('gradlew.bat' if os.name == 'nt' else 'gradlew')
            run(wrapper, '-p', 'native', '-Pcloud=true', '-Ptrial=false', '-Pstandalone=false',
                'lintRelease', 'assembleRelease')
            apks = list((ROOT / 'native/build/outputs/apk/release').glob('*-unsigned.apk'))
            require(len(apks) == 1, 'Expected one unsigned release APK')
            signed = folder / 'candidate.apk'
            run('zipalign', '-c', '-P', '16', '4', apks[0])
            # apksigner prompts privately on the terminal. Never accept passwords in arguments.
            run('apksigner', 'sign', '--ks', key, '--ks-key-alias', args.alias, '--out', signed, apks[0])
            inspect(signed, False)
            with output.open('xb') as dest, signed.open('rb') as src:
                shutil.copyfileobj(src, dest)
            inspect(output, False)
            print('Candidate verified at', output)
            print('Still required: isolated device update, Google login and restore checks.')
        finally:
            if created and config.is_file() and config.read_bytes() == staged.read_bytes():
                config.unlink()


if __name__ == '__main__':
    main()
