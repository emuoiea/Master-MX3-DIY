"""MX Master 3 over Bluetooth. Direct HID++ on host 1, thumb switches to host 2."""

import ctypes as c
import threading
import time

import card
import hid

THUMB, TOP = 0xC3, 0xC4
CTRL, ALT = 0xA2, 0xA4
ENTER, ESC = 13, 27


def target(devices):
    matches = [
        d["path"]
        for d in devices
        if (d["vendor_id"], d["product_id"], d["usage_page"])
        == (0x046D, 0xB023, 0xFF43)
    ]
    if len(matches) > 1:
        raise SystemExit("检测到多个匹配接口。请只连接一只 MX Master 3。")
    return matches[0] if matches else None


def send(device, feature, function, *data):
    packet = bytes([17, 255, feature, function * 16 + 11, *data]).ljust(20, b"\0")
    if device.write(packet) != len(packet):
        raise OSError("HID 写入失败")
    return packet


def request(device, feature, function, *data):
    packet = send(device, feature, function, *data)
    deadline = time.monotonic() + 1.2
    while time.monotonic() < deadline:
        report = bytes(device.read(20, 100))
        if report[:4] == packet[:4] and len(report) == 20:
            return report[4:]
        if report[:5] == b"\x11\xff\xff" + packet[2:4]:
            raise OSError("鼠标拒绝了 HID++ 请求")
    raise OSError("HID++ 响应超时")


def capabilities(d):
    features = tuple(
        request(d, 0, 0, f >> 8, f & 255)[0] for f in (0x1B04, 0x1814, 0x2110)
    )
    if not all(features) or len(set(features)) != 3:
        raise SystemExit("当前鼠标不支持所需的 HID++ 功能。")
    if request(d, features[1], 0)[:2] != bytes([3, 0]):
        raise SystemExit("请将 Windows 蓝牙配对到通道 1。")
    return features


def key(v, up=False):
    u = c.windll.user32
    u.keybd_event(v, u.MapVirtualKeyW(v, 0), 2 if up else 0, 0)


def pressed(v):
    return bool(c.windll.user32.GetAsyncKeyState(v) & 32768)


class Buttons:
    def __init__(self):
        self.held = []
        self.top = self.pending = self.thumb = None
        self.voice = False

    def release(self):
        while self.held:
            key(self.held.pop(), True)
        self.voice = False

    def tap(self, v):
        try:
            key(v)
            time.sleep(0.035)
        finally:
            key(v, True)

    def step(self, t, buttons=None):
        # None = timeout with no new report. Empty set = all buttons released.
        if buttons is not None:
            if THUMB in buttons:
                if self.thumb is None:
                    self.thumb = t
            elif self.thumb is not None:
                switch = t - self.thumb < 0.8
                self.thumb = None
                if switch:
                    self.release()
                    self.top = self.pending = None
                    return True
            if TOP in buttons:
                if self.top is None:
                    self.top = t
            elif self.top is not None:
                if self.voice or t - self.top >= 0.30:
                    self.release()
                    self.pending = None
                elif self.pending is not None:
                    self.pending = None
                    self.tap(ESC)
                else:
                    self.pending = t
                self.top = None
        if self.top is not None:
            if t - self.top >= 0.30 and not self.voice:
                self.voice = True
                self.pending = None
                for v in (CTRL, ALT):
                    if not pressed(v):
                        self.held.append(v)
                        key(v)
            if t - self.top > 180:
                raise OSError("顶部键按住超时")
        elif self.pending is not None and t - self.pending >= 0.36:
            self.pending = None
            self.tap(ENTER)
        return False


class Notices:
    def __init__(self):
        self.cancel = threading.Event()
        self.online = False

    def update(self, online):
        if online == self.online:
            return
        self.online = online
        self.cancel.set()
        self.cancel = threading.Event()
        print("已连接 Windows" if online else "Windows 连接中断")

        def display(cancel):
            try:
                card.show(online, cancel)
            except (OSError, ValueError, AttributeError):
                print("无法显示提示卡，请查看控制台状态。")

        threading.Thread(target=display, args=(self.cancel,), daemon=True).start()


def session(d, notice):
    controls, host, wheel = capabilities(d)
    buttons = Buttons()
    changed = []
    original = request(d, wheel, 0)[:2]
    for cid in (THUMB, TOP):
        result = request(d, controls, 2, 0, cid)
        if result[:2] != bytes([0, cid]) or result[2] & 1:
            raise SystemExit("按键已被占用或不受支持。请退出其他鼠标助手后重新连接。")
    try:
        for cid in (THUMB, TOP):
            changed.append(cid)
            request(d, controls, 3, 0, cid, 3, 0, 0)
            if not request(d, controls, 2, 0, cid)[2] & 1:
                raise OSError("无法接管按键")
        if original != bytes([2, 255]):
            request(d, wheel, 1, 2, 255, 0)
        if request(d, wheel, 0)[:2] != bytes([2, 255]):
            raise OSError("无法设置固定刻度")
        notice.update(True)
        cooldown = 0
        while True:
            report = bytes(
                d.read(
                    20,
                    10
                    if buttons.top is not None or buttons.pending is not None
                    else 30,
                )
            )
            t = time.monotonic()
            if t < cooldown:
                continue
            codes = None
            if len(report) == 20 and report[:4] == bytes([17, 255, controls, 0]):
                codes = {
                    int.from_bytes(report[i : i + 2], "big") for i in range(4, 12, 2)
                }
            if buttons.step(t, codes):
                send(d, host, 1, 1)
                print("已请求切换到通道 2，请在目标设备上确认。")
                cooldown = t + 1.8
    finally:
        buttons.release()
        # Best effort only. A host switch can close the HID connection immediately.
        for cid in changed:
            try:
                send(d, controls, 3, 0, cid, 2, 0, 0)
            except OSError:
                pass
        if original != bytes([2, 255]):
            try:
                send(d, wheel, 1, *original, 0)
            except OSError:
                pass


def main():
    kernel = c.windll.kernel32
    kernel.CreateMutexW.restype = c.c_void_p
    if not kernel.CreateMutexW(None, False, "Local\\MX3DIYWindows"):
        raise c.WinError()
    if kernel.GetLastError() == 183:
        raise SystemExit("助手已在运行。")
    notice = Notices()
    print("等待 MX Master 3 蓝牙连接。按 Ctrl+C 停止。")
    while True:
        try:
            path = target(hid.enumerate(0x046D, 0xB023))
            if path:
                d = hid.device()
                d.open_path(path)
                try:
                    session(d, notice)
                finally:
                    d.close()
        except OSError as exc:
            notice.update(False)
            print("鼠标连接不可用，稍后重试。", type(exc).__name__)
        time.sleep(0.5)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        print("助手已停止。")
