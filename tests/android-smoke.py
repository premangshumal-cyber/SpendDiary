"""Exercise a clean Android emulator with synthetic data and no network."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

APP = 'in.premangshu.spenddiary'


def shell(*args):
    return subprocess.check_output(['adb', 'shell', *map(str, args)], text=True, timeout=20)


def locate(text, tap=False):
    deadline = time.monotonic() + 40
    labels = []
    while time.monotonic() < deadline:
        dump = shell('uiautomator', 'dump', '/sdcard/screen.xml')
        if 'dumped' not in dump.lower():
            time.sleep(1)
            continue
        root = ET.fromstring(shell('cat', '/sdcard/screen.xml'))
        labels = []
        for node in root.iter('node'):
            label = node.get('text') or node.get('content-desc') or ''
            if not label:
                continue
            labels.append(label)
            if re.sub(r'\s', '', text).lower() in re.sub(r'\s', '', label).lower():
                if tap:
                    l, t, r, b = map(int, re.findall(r'\d+', node.get('bounds')))
                    shell('input', 'tap', (l+r)//2, (t+b)//2)
                print('Found', text, flush=True)
                return
        time.sleep(1)
    raise RuntimeError(f'Could not find {text}. Visible labels: {labels}')


shell('svc', 'wifi', 'disable')
shell('svc', 'data', 'disable')
shell('wm', 'size', '1080x2400')
shell('wm', 'density', '400')
shell('am', 'start', '-W', '-n', APP + '/.MainActivity')
locate('New expense')
locate('Summary', tap=True)
locate('No expenses this month')
locate('Export to Excel', tap=True)
locate('SpendDiary_')
shell('input', 'keyevent', '4')
locate('Backup & restore', tap=True)
locate('Back up all expenses', tap=True)
locate('SpendDiary_backup_')
