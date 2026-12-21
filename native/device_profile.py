"""Release measurements on an ephemeral GitHub runner. Only synthetic ledgers."""
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from datetime import date, timedelta
from pathlib import Path
from statistics import median

APP = 'in.premangshu.spenddiary'
OUT = Path('native/build/evidence')
OUT.mkdir(parents=True, exist_ok=True)


def adb(*args):
    return subprocess.check_output(['adb', *map(str, args)], timeout=120)


def shell(*args):
    return adb('shell', *args).decode().strip()


def labels():
    # Accessibility inspection is read-only. On a contended emulator Android
    # can evict the inspector (exit 137). Never retry input, save or restore.
    for attempt in range(4):
        try:
            result = shell('uiautomator', 'dump', '/sdcard/diag.xml')
            if 'dumped' not in result.lower():
                return {}
            tree = ET.fromstring(shell('cat', '/sdcard/diag.xml'))
            break
        except subprocess.CalledProcessError as error:
            if error.returncode != 137 or attempt == 3:
                raise
            print('Android evicted UI inspector, retrying read',flush=True)
            time.sleep(2 + attempt)
    positions = {}
    for e in tree.iter('node'):
        label = e.get('text') or e.get('content-desc') or ''
        if label:
            x, y, r, b = map(int, re.findall(r'\d+', e.get('bounds')))
            positions[label] = ((x+r)//2, (y+b)//2)
    return positions


def wait(label, tap=False):
    deadline = time.monotonic() + 120
    scrolls = 0
    while time.monotonic() < deadline:
        nodes = labels()
        # DocumentsUI exposes a separate Preview button before the file row.
        # Always choose the exact row, even in the grid layout.
        if label in nodes:
            if tap:
                shell('input', 'tap', *nodes[label])
            return nodes
        if label.endswith('.json'):
            continue
        for text, point in nodes.items():
            if label in text:
                if tap:
                    shell('input', 'tap', *point)
                return nodes
        if (label in ('See all', 'Backup & restore') and 'Previous month' in nodes
                and scrolls < 3):
            shell('input', 'swipe', 380, 1410, 380, 930, 350)
            scrolls += 1
    raise AssertionError((label, list(nodes)[:30]))


def click(*names):
    for label in names:
        wait(label, True)


def seed(version, size, day):
    # The second import adds a further 90,000 purchases, of which 10,000
    # span ten years. Exactly 90,000 purchases are in the selected month.
    name = f'{version}-{size}.json'
    start = 10000 if size == 100000 else 0
    source = json.loads(Path('native/src/test/resources/summary-v1.json').read_text())
    rows = source['entries']
    busy = day.replace(day=1)
    def record(i):
        when = busy if i < 90000 else busy - timedelta(days=1 + i % 3650)
        return dict(rows[i % 8], id=f'p{i}', date=str(when), paise=100, created=i+1, updated=i+1)
    source['entries'] = [record(i) for i in range(start,size)]
    path = Path(os.environ['RUNNER_TEMP']) / name
    path.write_text(json.dumps(source, separators=(',', ':')))
    adb('push',path,'/sdcard/Download/'+name)
    shell('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE',
          '-d','file:///sdcard/Download/'+name)
    click('Summary','Backup & restore','Restore from file',name,'Restore missing entries')
    wait('₹10,000' if size == 10000 else '₹90,000')
    shell('input','keyevent','4')
    wait('New expense')


def profile(version, activity, n):
    starts = []
    for _ in range(5):
        shell('am','force-stop',APP)
        launch = shell('am','start','-W','-n',APP+'/'+activity)
        assert 'Status: ok' in launch, launch
        starts.append(int(re.search(r'TotalTime:\s*(\d+)',launch)[1]))
        nodes = wait('New expense')
    if any('Save ₹1234567.89' in k for k in nodes):
        shell(' && '.join('input tap %d %d' % nodes['Delete digit'] for _ in range(10)))
        wait('Save ₹0')
    shell('dumpsys','gfxinfo',APP,'reset')
    # Send taps through Android's input service in one shell. This checks
    # the resulting value. It does not measure key-to-frame latency.
    sequence = '1234567.89'
    shell(' && '.join('input tap %d %d' % nodes[c] for c in sequence))
    wait('Save ₹'+sequence)
    x,y = nodes['Food']
    shell('input','swipe',x,y,x,y,650)
    wait('What kind of food?')
    shell('input','keyevent','4')
    click('Summary')
    wait('No expenses this month' if n == 0 else ('₹10,000' if n == 10000 else '₹90,000'))
    click('Previous month')
    wait('Next month')
    click('Next month','See all')
    if n:
        wait('Edit')
        for _ in range(8):
            shell('input','swipe',380,1450,380,400,220)
    time.sleep(1)
    memory = shell('dumpsys','meminfo',APP)
    frames = shell('dumpsys','gfxinfo',APP)
    result = dict(version=version, records=n, launch_ms=starts, median_ms=median(starts),
                  pss_kib=re.findall(r'TOTAL PSS:\s*(\d+)',memory),
                  frames=[x.strip() for x in frames.splitlines()
                          if 'Total frames rendered' in x or 'Janky frames:' in x or '95th percentile' in x])
    print('DIARY_PROFILE', json.dumps(result),flush=True)
    (OUT / f'{version}-{n}.txt').write_text(json.dumps(result)+'\n'+memory+'\n'+frames)
    shell('am','force-stop',APP)
    shell('am','start','-W','-n',APP+'/'+activity)
    wait('New expense')


def main():
    # This code never targets a physical device or a user-supplied emulator.
    if (os.environ.get('GITHUB_ACTIONS') != 'true' or
            os.environ.get('RUNNER_OS') != 'Linux' or
            shell('getprop','ro.kernel.qemu') != '1' or
            adb('emu','avd','name').decode().splitlines()[0].strip() != 'diary'):
        raise RuntimeError('Requires the disposable GitHub-hosted diary emulator')
    day = date.fromisoformat(shell('date','+%F'))
    failures = []
    for v, activity, target in [('v1','.MainActivity',sys.argv[1]),('v2','diary.MainActivity',sys.argv[2])]:
        # The upgrade trial has finished. Every scale trial starts separately.
        if APP in shell('pm','list','packages',APP):
            adb('uninstall',APP)
        adb('install',target)
        for n in [0,10000,100000]:
            try:
                if n:
                    seed(v,n,day)
                profile(v,activity,n)
            except Exception as error:
                failures.append((v,n,str(error)))
                print('Profile failed',failures[-1],flush=True)
                (OUT / f'{v}-{n}-failed.png').write_bytes(adb('exec-out','screencap','-p'))
                break
    if failures:
        raise AssertionError(failures)


if __name__ == '__main__':
    main()
