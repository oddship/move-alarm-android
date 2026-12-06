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
        nodes = list(tree.iter('node'))
        if any("Quickstep isn't responding" == node.get('text') for node in nodes):
            close = next((node for node in nodes if node.get('text') == 'Close app'), None)
            if close is not None:
                a, b, c, d = map(int, re.findall(r'\d+', close.get('bounds')))
                device('input', 'tap', str((a+c)//2), str((b+d)//2))
                device('am', 'start', '-n', package + '/.MainActivity')
                return None
        for node in nodes:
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

wait_for(lambda: device('getprop', 'sys.boot_completed') == '1', 'Android boot timed out', seconds=350)
adb('install', '-r', sys.argv[1], timeout=150)
device('appops', 'set', package, 'SCHEDULE_EXACT_ALARM', 'allow')
device('pm', 'grant', package, 'android.permission.POST_NOTIFICATIONS')
device('appops', 'set', package, 'USE_FULL_SCREEN_INTENT', 'allow')
device('settings', 'put', 'system', 'screen_off_timeout', '1200000')
device('settings', 'put', 'global', 'hide_error_dialogs', '1')
device('settings', 'put', 'secure', 'anr_show_background', '0')
device('wm', 'size', '1080x2400')
device('wm', 'density', '440')
device('input', 'keyevent', 'KEYCODE_WAKEUP')
device('wm', 'dismiss-keyguard')
device('am', 'force-stop', 'com.android.launcher3')
time.sleep(3)
device('am', 'start', '-W', '-n', package + '/.MainActivity')

tap('Add alarm manually')
verify_label('New alarm')
assert find('Add alarm manually') is None
for day in ('Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'):
    assert find(day).get('checked') == 'true'
shoot('new-alarm')
tap('Repeat · Every day')
tap('Weekdays')
verify_label('Repeat · Weekdays')
tap('Wednesday')
assert find('Wednesday').get('checked') == 'false'
verify_label('Repeat · Mon, Tue, Thu, Fri')
shoot('custom-schedule')
tap('Save alarm')
verify_label('Add alarm')
prefs = ET.fromstring(adb('exec-out','run-as',package,'cat','shared_prefs/alarm.xml'))
data = json.loads(prefs.find("./string[@name='alarms']").text)
assert len(data) == 1 and data[0]['repeatDays'] == 27 and data[0]['when'] > 0, data

tap('Edit alarm', prefix=True)
verify_label('Edit alarm')
verify_label('Delete alarm')
assert find('Wednesday').get('checked') == 'false'
tap('Wednesday')
tap('Close')
tap('Edit alarm', prefix=True)
assert find('Wednesday').get('checked') == 'false'
shoot('edit-alarm')

device('wm', 'size', '800x1750')
device('wm', 'density', '400')
device('settings', 'put', 'system', 'font_scale', '1.35')
verify_label('Edit alarm')
for day in ('Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'):
    verify_label(day)
verify_label('Save alarm')
shoot('edit-narrow-large-text')
tap('Delete alarm')
tap('Cancel')
verify_label('Save alarm')
tap('Close')
tap('Add alarm')
verify_label('New alarm')
device('input', 'keyevent', 'KEYCODE_BACK')
verify_label('Add alarm')
print('The alarm sheet, repeat controls, saving, and narrow layout passed.', flush=True)
