import datetime as dt
import json
import re
import subprocess
import sys
import time
from pathlib import Path
from xml.etree import ElementTree as ET

package = 'net.oddship.movealarm'
output = Path(sys.argv[2])
output.mkdir(exist_ok=True, parents=True)

def adb(*args, input=None, timeout=55):
    return subprocess.check_output(['adb', *args], input=input, timeout=timeout)

def device(*args):
    return adb('shell', *args).decode().strip()

def wait_for(check, message, seconds=60):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        result = check()
        if result is not None and result is not False:
            return result
        time.sleep(2)
    raise RuntimeError(message)

def ui():
    try:
        device('uiautomator', 'dump', '/sdcard/demo-ui.xml')
        return ET.fromstring(adb('shell', 'cat', '/sdcard/demo-ui.xml'))
    except (ET.ParseError, subprocess.SubprocessError):
        return None

def find(label, prefix=False):
    tree = ui()
    if tree is not None:
        for node in tree.iter('node'):
            for value in (node.get('text', ''), node.get('content-desc', '')):
                if value.casefold().startswith(label.casefold()) if prefix else value.casefold() == label.casefold():
                    return node
    return None

def tap(label, prefix=False):
    node = wait_for(lambda: find(label, prefix), f'Button or text unavailable: {label}')
    a, b, c, d = map(int, re.findall(r'\d+', node.get('bounds')))
    device('input', 'tap', str((a+c)//2), str((b+d)//2))

def verify_label(label, prefix=False):
    wait_for(lambda: find(label, prefix), f'Screen or label unavailable: {label}')

def shoot(name):
    data = adb('exec-out', 'screencap', '-p')
    if not data.startswith(b'\x89PNG\r\n\x1a\n'):
        raise RuntimeError('Invalid PNG from emulator')
    (output/f'{name}.png').write_bytes(data)
    print(f'Captured {name}', flush=True)

wait_for(lambda: device('getprop', 'sys.boot_completed') == '1', 'Android boot timed out', seconds=480)
adb('install', '--no-streaming', '-r', sys.argv[1], timeout=200)
device('appops', 'set', package, 'SCHEDULE_EXACT_ALARM', 'allow')
for permission in ('CAMERA', 'POST_NOTIFICATIONS'):
    device('pm', 'grant', package, 'android.permission.' + permission)
device('appops', 'set', package, 'USE_FULL_SCREEN_INTENT', 'allow')
device('settings', 'put', 'system', 'time_12_24', '12')
device('settings', 'put', 'system', 'screen_off_timeout', '1200000')
device('input', 'keyevent', 'KEYCODE_WAKEUP')
device('wm', 'dismiss-keyguard')

device('am', 'force-stop', package)
now = int(device('date', '+%s')) * 1000
plan = dict(alarmId='check', hour=7, minute=0, exercise='PUSH_UP',
            goal=5, daily=False, when=0, audio='', audioName='')
prefs = ET.Element('map')
ET.SubElement(prefs, 'string', {'name':'alarms'}).text = json.dumps([plan])
ET.SubElement(prefs, 'string', {'name':'queue'}).text = json.dumps([
    dict(session=111, started=now, plan=plan),
    dict(session=112, started=0, plan=plan),
])
adb('shell', '-T', "run-as net.oddship.movealarm sh -c 'mkdir -p shared_prefs; cat > shared_prefs/alarm.xml'",
    input=ET.tostring(prefs, encoding='utf-8', xml_declaration=True))

def queue():
    xml=ET.fromstring(adb('shell', 'run-as', package, 'cat', 'shared_prefs/alarm.xml'))
    return [item['session'] for item in json.loads(xml.findtext("./string[@name='queue']"))]

def hold_for(duration, leave=False):
    node = wait_for(lambda: find('Hold to stop'), 'Hold control missing')
    a,b,c,d = map(int,re.findall(r'\d+',node.get('bounds')))
    x,y = (a+c)//2, (b+d)//2
    device('input','swipe',str(x),str(y),str(x),str(y if not leave else max(y-400,0)),str(duration))

assert queue() == [111,112]
device('am', 'start', '-n', package + '/.MainActivity')
try:
    tap('Open ringing alarm')
except RuntimeError:
    print('Queue at launch:', queue(), flush=True)
    tree = ui()
    if tree is not None:
        print([(n.get('text'), n.get('content-desc')) for n in tree.iter('node')], flush=True)
    raise
verify_label('Alarm help')
assert find('Stop alarm') is None
tap('Alarm help')
verify_label('Emergency stop')
tap('Hold to stop')
assert queue() == [111,112]
hold_for(1700)
assert queue() == [111,112]
hold_for(6000, leave=True)
assert queue() == [111,112]
tap('Keep ringing')
verify_label('Alarm help')
assert queue() == [111,112]
tap('Alarm help')
hold_for(5600)
verify_label('Alarm stopped')
assert queue() == [112]
tap('Next alarm')
verify_label('Alarm help')
tap('Alarm help')
tap('Type instead')
verify_label('Type STOP to confirm')
device('input','text','SLEEP')
tap('Stop alarm')
assert queue() == [112]
device('input','keyevent','--longpress','KEYCODE_MOVE_END')
for _ in range(5):
    device('input','keyevent','KEYCODE_DEL')
device('input','text','STOP')
tap('Stop alarm')
verify_label('Alarm stopped')
assert queue() == []
print('Verified tap, early release, drag-out, cancellation, hold, queued alarm, and typed fallback', flush=True)
