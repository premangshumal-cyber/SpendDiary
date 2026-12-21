"""For disposable CI emulators only. Upgrade without uninstall or storage reset."""
import json, re, subprocess, sys, time
from pathlib import Path
from xml.etree import ElementTree as ET

app = 'in.premangshu.spenddiary'
out = Path('native/build/evidence')
out.mkdir(parents=True, exist_ok=True)

def adb(*args):
    return subprocess.check_output(['adb', *map(str,args)],timeout=90)

def shell(*args):
    return adb('shell',*args).decode().strip()

def shot(name):
    (out / (name+'.png')).write_bytes(adb('exec-out','screencap','-p'))

def locate(label,tap=True):
    deadline = time.monotonic() + 45
    while time.monotonic() < deadline:
        if 'dumped' not in shell('uiautomator','dump','/sdcard/diag.xml').lower():
            continue
        tree = ET.fromstring(shell('cat','/sdcard/diag.xml'))
        for e in tree.iter('node'):
            text = e.get('text') or e.get('content-desc') or ''
            if label.casefold() not in text.casefold() or (len(label)==1 and text!=label): continue
            if tap:
                x,y,r,b = map(int,re.findall(r'\d+',e.get('bounds')))
                shell('input','tap',(x+r)//2,(y+b)//2)
            return
        time.sleep(.4)
    shot('failed')
    print("Synthetic emulator screen",[(e.get("text") or e.get("content-desc")) for e in tree.iter("node")][:24],flush=True)
    raise AssertionError(label)

def launch(activity):
    print(shell('am','start','-W','-n',app+'/'+activity),flush=True)
    locate('New expense',False)

assert shell('getprop','ro.kernel.qemu') == '1'
shell('svc','wifi','disable')
shell('svc','data','disable')
shell('wm','size','780x1840')
shell('wm','density','320')
shell('input','keyevent','82')
for key in ['window_animation_scale','transition_animation_scale','animator_duration_scale']:
    shell('settings','put','global',key,'0')
adb('install',sys.argv[1])
launch('.MainActivity')
shot('v1-entry')
# Seed using v1's own restore form. The emulator calendar may differ from the fixture.
fixture = Path('native/src/test/resources/summary-v1.json')
adb('push',fixture,'/sdcard/Download/summary-v1.json')
shell('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file:///sdcard/Download/summary-v1.json')
for name in ['Summary','Backup & restore','Restore from file','summary-v1.json','Restore missing entries']:
    locate(name)
locate('Backup & restore',False)
shell('input','keyevent','4')
for name in ['2','Food','Cash','Save ₹2']: locate(name)
locate('Save ₹0',False)
shell('am','force-stop',app)
adb('install','-r',sys.argv[2])
launch('diary.MainActivity')
shot('v2-entry')
for name in ['Summary','Backup & restore','Back up all expenses','SAVE']: locate(name)
locate('Backup & restore',False)
files = shell('ls','/sdcard/Download/').splitlines()
backup = next(f for f in files if f.startswith('SpendDiary_backup_'))
data = json.loads(adb('exec-out','cat','/sdcard/Download/'+backup))
records = data['entries']
assert len(records)==9 and sum(r['paise'] for r in records)==1235200
assert all(r in records for r in json.loads(fixture.read_text())['entries'])
shot('v2-summary')
locate('Export to Excel')
locate('SAVE')
locate('Backup & restore',False)
time.sleep(2)
xlsx = next(f for f in shell('ls','/sdcard/Download/').splitlines() if f.endswith('.xlsx'))
adb('pull','/sdcard/Download/'+xlsx,out/'device.xlsx')
from openpyxl import load_workbook
book = load_workbook(out/'device.xlsx')
assert book.sheetnames == ['Expenses','Monthly totals']
assert book.worksheets[1]['B10'].value in (2,12352)
shell('am','force-stop',app)
launch('diary.MainActivity')
print('Upgrade and offline files verified')
