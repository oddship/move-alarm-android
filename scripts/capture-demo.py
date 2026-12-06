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

now = dt.datetime.now(dt.timezone.utc)
alarms = []
for name, minutes, exercise, target, daily, enabled in [
    ('first', 390, 'PUSH_UP', 5, True, True), ('second', 435, 'DANCE', 20, True, True),
    ('third', 480, 'JACK', 10, False, False),
]:
    hour, minute = divmod(minutes, 60)
    intended = now.replace(hour=hour, minute=minute, second=0, microsecond=0)
    if intended <= now:
        intended += dt.timedelta(days=1)
    alarms.append(dict(alarmId=name, hour=hour, minute=minute, exercise=exercise,
        goal=target, daily=daily, when=int(intended.timestamp()*1000) if enabled else 0,
        audio='', audioName=''))
prefs = ET.Element('map')
ET.SubElement(prefs, 'string', {'name':'alarms'}).text = json.dumps(alarms)
adb('shell', '-T', "run-as net.oddship.movealarm sh -c 'mkdir -p shared_prefs; cat > shared_prefs/alarm.xml'",
    input=ET.tostring(prefs, encoding='utf-8', xml_declaration=True))
device('am', 'start', '-n', package + '/.MainActivity')
verify_label('Push-ups · 5 reps')
shoot('alarms')

tap('+  Add alarm')
verify_label('New alarm')
tap('Change challenge, Push-ups')
verify_label('Jumping jacks')
tap('Jumping jacks')
verify_label('Change challenge, Jumping jacks')
verify_label('10 reps')
shoot('editor')
tap('Increase target')
verify_label('11 reps')
tap('Change alarm time,', prefix=True)
tap('Cancel')
verify_label('11 reps')
tap('Save alarm')
verify_label('Jumping jacks · 11 reps')

device('am', 'force-stop', package)
device('settings', 'put', 'system', 'font_scale', '1.45')
device('wm', 'size', '640x1440')
device('wm', 'density', '300')
device('am', 'start', '-n', package + '/.MainActivity')
verify_label('Jumping jacks · 11 reps')
tap('Edit alarm 7:00 am, Jumping jacks')
verify_label('Edit alarm')
verify_label('Change challenge, Jumping jacks')
verify_label('11 reps')
shoot('editor-large-text')
tap('Change challenge, Jumping jacks')
verify_label('Jumping jacks')
shoot('picker-large-text')
tap('Dance')
verify_label('Change challenge, Dance')
verify_label('15 sec')
tap('Save alarm')
verify_label('Dance · 15 sec')
print('Editor verified at the default and larger text scales', flush=True)
