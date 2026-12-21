"""Create an emulator-only client config in the disposable runner."""
from pathlib import Path
import json, shutil
dest=Path('native/google-services.json')
assert not dest.exists()
client={'project_info':{'project_id':'demo-spenddiary','project_number':'123456789'},
        'client':[{'client_info':{'mobilesdk_app_id':'1:123456789:android:12345678',
                   'android_client_info':{'package_name':'in.premangshu.spenddiary.trial'}},
                   'api_key':[{'current_key':'demo-spenddiary-only'}],
                   'oauth_client':[{'client_type':3,'client_id':'demo.apps.googleusercontent.com'}]}],
        'configuration_version':'1'}
dest.write_text(json.dumps(client))
shutil.copy('verification/CloudDevice.kt','native/src/androidTest/kotlin/diary/')
conf=json.loads(Path('firebase.json').read_text())
conf['emulators']['auth']={'host':'127.0.0.1','port':9099}
Path('firebase.json').write_text(json.dumps(conf))
