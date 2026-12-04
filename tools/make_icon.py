"""產生 App 啟動圖示 PNG（mipmap-*/ic_launcher.png）。

Android 5.x 的部分桌面程式（例如 OPPO ColorOS）讀不了向量圖示，所以舊版系統用 PNG。
圖形依儀表畫面的比例（docs/04_儀表繪製規格.md），座標以 48×48 為基準，
先放大 SS 倍畫再縮小，得到平滑邊緣。

用法：python tools/make_icon.py
"""
import math
import os

from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
SS = 4  # 超取樣倍數

# 48×48 基準座標
C = 24.0          # 中心
R = 20.4          # 窗半徑 0.425S
PPD = R / 25      # 每度俯仰


def hex_rgb(h, a=255):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def lerp(c1, c2, t):
    return tuple(int(round(a + (b - a) * t)) for a, b in zip(c1, c2))


def render(px):
    k = px * SS / 48.0
    n = int(round(48 * k))

    def P(x, y):
        return (x * k, y * k)

    def W(w):
        return max(1, int(round(w * k)))

    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))

    # ---- 儀表殼：垂直漸層圓角方形 ----
    case = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    cd = ImageDraw.Draw(case)
    top, bottom = 0.48, 47.52
    c1, c2 = hex_rgb("#3A3F47"), hex_rgb("#1B1E23")
    for y in range(int(top * k), int(bottom * k) + 1):
        t = (y / k - top) / (bottom - top)
        cd.line([(0, y), (n, y)], fill=lerp(c1, c2, t))
    mask = Image.new("L", (n, n), 0)
    ImageDraw.Draw(mask).rounded_rectangle([P(0.48, 0.48), P(47.52, 47.52)], radius=2.88 * k, fill=255)
    img.paste(case, (0, 0), mask)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([P(0.63, 0.63), P(47.37, 47.37)], radius=2.8 * k, outline=hex_rgb("#4A505A"), width=W(0.3))

    # ---- 四角螺絲 ----
    for sx, sy in [(3.6, 3.6), (44.4, 3.6), (3.6, 44.4), (44.4, 44.4)]:
        d.ellipse([P(sx - 1.2, sy - 1.2), P(sx + 1.2, sy + 1.2)], fill=hex_rgb("#8A8F98"),
                  outline=hex_rgb("#222222"), width=W(0.25))
        d.line([P(sx - 0.6, sy - 0.6), P(sx + 0.6, sy + 0.6)], fill=hex_rgb("#333333"), width=W(0.35))

    # ---- 圓窗外框 ----
    rb = 1.053 * R
    d.ellipse([P(C - rb, C - rb), P(C + rb, C + rb)], fill=hex_rgb("#0C0D10"))

    # ---- 圓窗內容（另一層畫完再用圓形遮罩） ----
    win = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    wd = ImageDraw.Draw(win)
    sky_top, sky_hor = hex_rgb("#1E5FB8"), hex_rgb("#6FB2EE")
    gnd_hor, gnd_bot = hex_rgb("#B06A2C"), hex_rgb("#6E3D15")
    for y in range(n):
        yy = y / k
        if yy < C:
            t = min(1.0, max(0.0, (yy - (C - R)) / R))
            col = lerp(sky_top, sky_hor, t)
        else:
            t = min(1.0, max(0.0, (yy - C) / R))
            col = lerp(gnd_hor, gnd_bot, t)
        wd.line([(0, y), (n, y)], fill=col)

    white = hex_rgb("#FFFFFF")
    wd.line([P(0, C), P(48, C)], fill=white, width=W(0.6))                 # 地平線
    for deg, half in [(10, 0.40 * R), (-10, 0.40 * R), (5, 0.20 * R), (-5, 0.20 * R)]:
        y = C - deg * PPD
        wd.line([P(C - half, y), P(C + half, y)], fill=white, width=W(0.5))  # 俯仰梯

    def polar(a_deg, rho):
        a = math.radians(a_deg)
        return (C + rho * math.sin(a), C - rho * math.cos(a))

    for a in (10, -10, 20, -20):                                             # 短刻度
        wd.line([P(*polar(a, R + 0.3)), P(*polar(a, R - 1.22))], fill=white, width=W(0.6))
    for a in (30, -30, 60, -60):                                             # 長刻度
        wd.line([P(*polar(a, R + 0.3)), P(*polar(a, R - 2.24))], fill=white, width=W(0.7))
    for a in (45, -45):                                                      # 小三角
        tri = [polar(a - 1.95, R - 0.1), polar(a + 1.95, R - 0.1), polar(a, R - 1.33)]
        wd.polygon([P(*p) for p in tri], fill=white)
    zero = [(C - 1.08, C - R + 0.12), (C + 1.08, C - R + 0.12), (C, C - R + 1.92)]
    wd.polygon([P(*p) for p in zero], outline=white, width=W(0.35))           # 0° 空心三角

    # 玻璃陰影：0.88R → R 由透明到 45% 黑
    shade = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shade)
    steps = 24
    for i in range(steps):
        rr = R - (R * 0.12) * i / steps
        alpha = int(115 * (1 - i / steps))
        sd.ellipse([P(C - rr, C - rr), P(C + rr, C + rr)], outline=(0, 0, 0, alpha), width=W(0.12) + 1)
    win = Image.alpha_composite(win, shade)

    wmask = Image.new("L", (n, n), 0)
    ImageDraw.Draw(wmask).ellipse([P(C - R, C - R), P(C + R, C + R)], fill=255)
    img.paste(win, (0, 0), wmask)
    d = ImageDraw.Draw(img)

    # ---- 固定滾轉指標 ----
    yellow, dark = hex_rgb("#FFC400"), hex_rgb("#1A1A1A")
    d.polygon([P(C, C - R + 2.16), P(C - 1.08, C - R + 3.96), P(C + 1.08, C - R + 3.96)],
              fill=yellow, outline=dark, width=W(0.25))

    # ---- 飛機符號（圓頭線） ----
    def wing(sign, color, w):
        pts = [P(C + sign * 11.16, C), P(C + sign * 3.67, C), P(C + sign * 2.04, C + 1.67)]
        d.line(pts, fill=color, width=W(w), joint="curve")
        for x, y in (pts[0], pts[2]):
            r = W(w) / 2
            d.ellipse([x - r, y - r, x + r, y + r], fill=color)

    for s in (-1, 1):
        wing(s, dark, 1.5)
    for s in (-1, 1):
        wing(s, yellow, 0.9)
    d.ellipse([P(C - 0.85, C - 0.85), P(C + 0.85, C + 0.85)], fill=dark)
    d.ellipse([P(C - 0.6, C - 0.6), P(C + 0.6, C + 0.6)], fill=yellow)

    return img.resize((px, px), Image.LANCZOS)


def main():
    for qual, px in SIZES.items():
        out_dir = os.path.join(RES, f"mipmap-{qual}")
        os.makedirs(out_dir, exist_ok=True)
        path = os.path.join(out_dir, "ic_launcher.png")
        render(px).save(path, optimize=True)
        print(f"{path}  {px}×{px}")
    preview = os.path.join(ROOT, "docs", "icon_preview.png")
    render(512).save(preview, optimize=True)
    print(f"{preview}  512×512（預覽用）")


if __name__ == "__main__":
    main()
