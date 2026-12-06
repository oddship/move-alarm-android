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
    print(device('dumpsys', 'activity', 'activities').split('mResumedActivity')[-1][:1800], flush=True)
    tree = ui()
    if tree is not None:
        print([(n.get('text'), n.get('content-desc')) for n in tree.iter('node')], flush=True)
    print(adb('logcat','-d','-b','crash','-t','120').decode(), flush=True)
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
device('settings', 'put', 'global', 'sysui_demo_allowed', '1')
device('am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command', 'enter')
device('am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command', 'clock', '-e', 'hhmm', '0630')
device('am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command', 'battery', '-e', 'level', '100', '-e', 'plugged', 'false')
device('settings', 'put', 'system', 'screen_off_timeout', '1200000')
device('input', 'keyevent', 'KEYCODE_WAKEUP')
device('wm', 'dismiss-keyguard')

print(device('am', 'start', '-W', '-n', package + '/.MainActivity'), flush=True)
print(device('dumpsys', 'package', package).split('versionName=')[-1].splitlines()[0], flush=True)
verify_label('Set your first alarm')
verify_label('Check for updates')
shoot('empty')
tap('Add alarm manually')
verify_label('New alarm')
tap('Back to alarms')
tap('Get started')
verify_label('Set your wake-up time')
tap('Continue')
verify_label('Choose a challenge')
tap('Change challenge, Push-ups')
tap('Dance')
tap('Increase target')
verify_label('20 sec')
tap('Continue')
verify_label('Try it before you save')
tap('Previous step')
verify_label('20 sec')
tap('Continue')
tap('Practice Dance')
verify_label('Dance example.', prefix=True)
tap('Back')
verify_label('Try it before you save')
tap('Save alarm')
verify_label('Dance · 20 sec')
assert find('Get started') is None
tap('Edit alarm', prefix=True)
verify_label('Edit alarm')
tap('Delete alarm')
tap('Delete')
verify_label('Set your first alarm')
tap('Get started')
device('input', 'keyevent', 'KEYCODE_BACK')
verify_label('Set your first alarm')
print('Guided setup, manual entry, draft retention, practice, saving and return to empty state passed.', flush=True)
