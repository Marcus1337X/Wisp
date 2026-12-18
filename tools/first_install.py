"""Exercise the ordinary launcher on a fresh emulator with the locally signed APK."""
import http.server
import re
import subprocess
import threading
import time
import xml.etree.ElementTree as ET


def adb(*args):
    result = subprocess.run(['adb', *args], text=True, stdout=subprocess.PIPE)
    if result.returncode:
        print(result.stdout)
        result.check_returncode()
    return result.stdout


def tap(text):
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        adb('shell', 'uiautomator', 'dump', '/sdcard/window.xml')
        xml = adb('exec-out', 'cat', '/sdcard/window.xml')
        for node in ET.fromstring(xml).iter('node'):
            if text in (node.get('text'), node.get('content-desc')) and node.get('enabled') == 'true':
                x, y, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
                adb('shell', 'input', 'tap', str((x + right)//2), str((y + bottom)//2))
                return
    raise RuntimeError(f'Missing {text}: {xml}')


loaded = threading.Event()


class Page(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(200)
        self.send_header('Content-Type', 'text/html')
        self.end_headers()
        self.wfile.write(b'<h1>Wisp</h1><script>fetch("/ready")</script>')
        if self.path == '/ready':
            loaded.set()


package = 'app.wisp.browser'
assert 'package:' + package not in adb('shell', 'pm', 'list', 'packages', package).splitlines()
install = adb('install', 'Wisp.apk')
print(install)
assert 'Success' in install
print(adb('shell', 'am', 'start', '-W', '-a', 'android.intent.action.MAIN',
          '-c', 'android.intent.category.LAUNCHER', '-n', package + '/.MainActivity'))
print(adb('shell', 'dumpsys', 'package', package, '|', 'grep', '-E', "'versionCode=|firstInstallTime='"))
tap('新建环境')
tap('地址栏')
with http.server.HTTPServer(('127.0.0.1', 0), Page) as server:
    threading.Thread(target=server.serve_forever, daemon=True).start()
    adb('reverse', 'tcp:8800', f'tcp:{server.server_port}')
    adb('shell', 'input', 'text', 'http://127.0.0.1:8800/')
    adb('shell', 'input', 'keyevent', 'ENTER')
    assert loaded.wait(30), 'No JavaScript callback from release build'
tap('销毁')
tap('确认销毁')
tap('新建环境')
tap('销毁')
tap('确认销毁')
print('First installation and browser lifecycle verified')
