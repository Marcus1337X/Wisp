"""Verify that the signed candidate upgrades the previously delivered APK in place."""
import http.server
from pathlib import Path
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


def tap(text, click=True):
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        adb('shell', 'uiautomator', 'dump', '/sdcard/window.xml')
        xml = adb('exec-out', 'cat', '/sdcard/window.xml')
        for node in ET.fromstring(xml).iter('node'):
            if text in (node.get('text'), node.get('content-desc')) and node.get('enabled') == 'true':
                if not click:
                    return
                x, y, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
                adb('shell', 'input', 'tap', str((x + right)//2), str((y + bottom)//2))
                return
    raise RuntimeError(f'Missing {text}: {xml}')


def screenshot(name):
    with open(name + '.png', 'wb') as image:
        subprocess.run(['adb', 'exec-out', 'screencap', '-p'], stdout=image, check=True)


loaded = threading.Event()
desktop = threading.Event()


class Page(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(200)
        self.send_header('Content-Type', 'text/html')
        self.end_headers()
        self.wfile.write(b'<h1>Wisp</h1><script>fetch("/ready")</script>')
        if self.path == '/ready':
            loaded.set()
            if 'Android' not in self.headers.get('User-Agent', '') and 'Firefox/' in self.headers.get('User-Agent', ''):
                desktop.set()


package = 'app.wisp.browser'
assert 'package:' + package not in adb('shell', 'pm', 'list', 'packages', package).splitlines()
versions = [int(re.search(r"versionCode='(\d+)'", Path(d, 'badging').read_text()).group(1))
            for d in ('previous', 'candidate')]
assert versions[1] > versions[0]
with http.server.HTTPServer(('127.0.0.1', 0), Page) as server:
    threading.Thread(target=server.serve_forever, daemon=True).start()
    adb('reverse', 'tcp:8800', f'tcp:{server.server_port}')
    for index, args in enumerate([['previous/Wisp.apk'], ['-r', 'candidate/Wisp.apk']]):
        install = adb('install', *args)
        print(install)
        assert 'Success' in install
        print(adb('shell', 'am', 'start', '-W', '-a', 'android.intent.action.MAIN',
                  '-c', 'android.intent.category.LAUNCHER', '-n', package + '/.MainActivity'))
        dump = adb('shell', 'dumpsys', 'package', package)
        version = int(re.search(r'versionCode=(\d+)', dump).group(1))
        installed = re.search(r'firstInstallTime=(.+)', dump).group(1)
        print(f'versionCode={version} firstInstallTime={installed}')
        assert version == versions[index]
        if index == 0:
            first = installed
        else:
            assert installed == first
        if index:
            tap('新建环境', click=False)
            screenshot('home')
            tap('浏览设置')
            tap('仅 HTTPS 模式', click=False)
            screenshot('defaults')
            tap('取消')
            tap('自动匹配地区  ·  自动语言')
            tap('确定', click=False)
            screenshot('preferences')
            tap('取消')
        tap('新建环境')
        if index:
            tap('销毁', click=False)
            screenshot('browser')
        tap('地址栏')
        if index:
            tap('访问', click=False)
            screenshot('keyboard')
        loaded.clear()
        adb('shell', 'input', 'text', 'http://127.0.0.1:8800/')
        adb('shell', 'input', 'keyevent', 'ENTER')
        assert loaded.wait(30), 'No JavaScript callback from release build'
        if index:
            tap('历史记录')
            tap('清空记录', click=False)
            screenshot('history')
            tap('关闭')
            tap('当前环境设置')
            tap('桌面版网站', click=False)
            screenshot('settings')
            tap('桌面版网站')
            desktop.clear()
            tap('应用')
            assert desktop.wait(30), 'Desktop browser UA not observed after reload'
        tap('销毁')
        if index:
            tap('确认销毁', click=False)
            screenshot('confirm')
        tap('确认销毁')
        tap('新建环境', click=False)
print('Upgrade and both browser lifecycles verified')
