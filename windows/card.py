import ctypes as c
import ctypes.wintypes as w
import os
import time

from PIL import Image, ImageDraw, ImageFont

u = c.windll.user32
g = c.windll.gdi32
H = c.c_void_p


def api(f, ret, *args):
    f.restype = ret
    f.argtypes = args
    return f


def art(scale, connected=True):
    W = round(228 * scale)
    Y = round(58 * scale)
    im = Image.new("RGBA", (W * 3, Y * 3))
    d = ImageDraw.Draw(im)

    def box(x):
        return tuple(round(a * scale * 3) for a in x)

    d.rounded_rectangle(
        box((1, 1, 227, 57)),
        round(16 * scale * 3),
        fill=(19, 27, 40, 212),
        outline=(115, 139, 162, 210),
        width=round(2 * scale),
    )
    accent = "#60E6B4" if connected else "#FFB45E"
    d.rounded_rectangle(
        box((17, 14, 37, 44)),
        round(10 * scale * 3),
        outline=accent,
        width=round(1.9 * scale * 3),
    )
    d.rounded_rectangle(box((26, 19, 28, 26)), round(scale * 3), fill=accent)
    d.ellipse(
        box((29, 31, 44, 46)), fill=accent, outline="#182434", width=round(scale * 3)
    )
    d.line(
        box((33, 38, 36, 41, 40, 36) if connected else (33, 38, 40, 38)),
        fill="#122138",
        width=round(1.6 * scale * 3),
        joint="curve",
    )
    for x, y, s, size, f, color in [
        (55, 17, "MX MASTER 3", 10, "segoeuib.ttf", "#B8CDDF"),
        (
            55,
            36,
            "已连接 Windows" if connected else "已断开 Windows",
            16,
            "msyhbd.ttc",
            "#FFFFFF",
        ),
    ]:
        font = ImageFont.truetype(
            os.path.join(os.environ["WINDIR"], "Fonts", f), round(size * scale * 3)
        )
        d.text(box((x, y)), s, fill=color, font=font, anchor="lm")
    return im.resize((W, Y), Image.Resampling.LANCZOS)


def show(connected=True, cancel=None):
    api(u.SetThreadDpiAwarenessContext, H, H)(-4)
    scale = u.GetDpiForSystem() / 96
    im = art(scale, connected)
    W, Y = im.size
    loc = w.RECT()
    u.SystemParametersInfoW(48, 0, c.byref(loc), 0)
    pos = w.POINT((loc.left + loc.right - W) // 2, loc.top + round(42 * scale))
    size = w.SIZE(W, Y)
    src = w.POINT()
    hwnd = api(
        u.CreateWindowExW,
        H,
        w.DWORD,
        w.LPCWSTR,
        w.LPCWSTR,
        w.DWORD,
        c.c_int,
        c.c_int,
        c.c_int,
        c.c_int,
        H,
        H,
        H,
        H,
    )(
        0x80800A8,
        "STATIC",
        "MX3 Switch",
        0x80000000,
        pos.x,
        pos.y,
        W,
        Y,
        None,
        None,
        None,
        None,
    )
    if not hwnd:
        raise c.WinError()
    dc = api(g.CreateCompatibleDC, H, H)(None)
    info = (c.c_int * 11)(40, W, -Y, 0x200001, 0, W * Y * 4)
    bits = H()
    bmp = api(g.CreateDIBSection, H, H, H, c.c_uint, H, H, w.DWORD)(
        dc, info, 0, c.byref(bits), None, 0
    )
    sel = api(g.SelectObject, H, H, H)
    old = sel(dc, bmp)
    try:
        buf = im.convert("RGBa").tobytes("raw", "BGRa")
        if not bmp or not bits:
            raise c.WinError()
        c.memmove(bits, buf, len(buf))
        update = api(
            u.UpdateLayeredWindow, w.BOOL, H, H, H, H, H, H, w.DWORD, H, w.DWORD
        )
        t = time.monotonic()
        visible = False
        while cancel is None or not cancel.is_set():
            dt = time.monotonic() - t
            if dt > 2.1:
                break
            blend = (c.c_ubyte * 4)(
                0, 0, round(255 * min(1, dt / 0.13, (2.1 - dt) / 0.27)), 1
            )
            if not update(
                hwnd, None, c.byref(pos), c.byref(size), dc, c.byref(src), 0, blend, 2
            ):
                raise c.WinError()
            if not visible:
                api(u.ShowWindow, w.BOOL, H, c.c_int)(hwnd, 4)
                visible = True
            time.sleep(0.016 if dt < 0.14 or dt > 1.8 else 0.08)
    finally:
        api(u.DestroyWindow, w.BOOL, H)(hwnd)
        sel(dc, old)
        api(g.DeleteObject, w.BOOL, H)(bmp)
        api(g.DeleteDC, w.BOOL, H)(dc)
