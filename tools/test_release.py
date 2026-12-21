"""Offline checks. Run python -B tools/test_release.py with Python 3.10+."""
from pathlib import Path
import json
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from subprocess import CompletedProcess
from zipfile import ZipFile

import build_linked_android as build
import check_signer as signer


class ReleaseChecks(unittest.TestCase):
    def test_configuration(self):
        with TemporaryDirectory() as folder:
            path = Path(folder) / 'config.json'
            for case in ['valid', 'project', 'number', 'app', 'package', 'fingerprint', 'web', 'key']:
                with self.subTest(case=case):
                    project = {'project_id': build.PROJECT, 'project_number': build.APP_ID.split(':')[1]}
                    android = {'package_name': build.PACKAGE}
                    info = {'android_client_info': android, 'mobilesdk_app_id': build.APP_ID}
                    oauth = [{'client_type': 1, 'android_info': dict(android, certificate_hash=build.CERT['SHA-1'])},
                             {'client_type': 3, 'client_id': 'fixture.apps.googleusercontent.com'}]
                    client = {'client_info': info, 'oauth_client': oauth, 'api_key': [{'current_key': 'fixture'}]}
                    if case == 'project':
                        project['project_id'] = 'demo-test'
                    elif case == 'number':
                        project['project_number'] = '0'
                    elif case == 'app':
                        info['mobilesdk_app_id'] = 'test'
                    elif case == 'package':
                        android['package_name'] += '.trial'
                    elif case == 'fingerprint':
                        oauth[0]['android_info']['certificate_hash'] = '00' * 20
                    elif case == 'web':
                        oauth.pop()
                    elif case == 'key':
                        client['api_key'] = []
                    path.write_text(json.dumps({'project_info': project, 'client': [client]}))
                    if case == 'valid':
                        build.check_config(path)
                    else:
                        with self.assertRaises(SystemExit):
                            build.check_config(path)

    def test_local_names_and_certificate(self):
        with TemporaryDirectory() as folder:
            key = Path(folder) / 'sample.p12'
            key.touch()
            with ZipFile(Path(folder) / 'SpendDiary-backup.zip', 'w') as archive:
                archive.writestr('sample/example.jks', b'')
            self.assertEqual(len(list(signer.candidates([folder]))), 2)
            for kind, digest, ok in [('PrivateKeyEntry', build.CERT['SHA-256'], True),
                                     ('PrivateKeyEntry', '00' * 32, False),
                                     ('trustedCertEntry', build.CERT['SHA-256'], False)]:
                report = 'Entry type: ' + kind + '\nSHA256: ' + bytes.fromhex(digest).hex(':').upper()
                result = CompletedProcess([], 0, report.encode())
                with patch('shutil.which', return_value='keytool'), patch('subprocess.run', return_value=result), patch('builtins.print'):
                    if ok:
                        signer.check(key, 'sample')
                    else:
                        with self.assertRaises(SystemExit):
                            signer.check(key, 'sample')


if __name__ == '__main__':
    unittest.main()
