"""🪐 (v1.0.23) 「구름이 태양계」 위젯 그림 만들기.

구름 홈 태양계 가운데의 구름이(www/img/red/idle_c_rest_open.webp)를 앱과 같은 방식으로
흉상(얼굴 크게 + 어깨)으로 자르고 청록·파랑으로 물들인 뒤, 작은 궤도·행성·고리와 함께
android/app/src/main/res/drawable-nodpi/solar_widget_art.png 로 저장해요.

실행: python3 scripts/make-solar-widget-art.py
"""
import math
import os, re
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'www/img/red/idle_c_rest_open.webp')
OUT = os.path.join(ROOT, 'android/app/src/main/res/drawable-nodpi/solar_widget_art.png')
N = 512          # 결과 크기
SS = 3           # 매끄럽게 그리려고 크게 그린 뒤 줄여요
W = N * SS


def bust(img):
    """launcher.js buildBust 와 같은 자르기 (원본 108×240 기준)"""
    sw, sh = img.size
    kx, ky = sw / 108, sh / 240
    head_end, body_start, body_end = 127, 118, 172
    hs, hsx, bs, overlap, fade = 1.62, 1.06, 0.45, 12, 26
    head_h, body_h = head_end * ky, (body_end - body_start) * ky
    head_w, body_w = sw * hs * hsx, sw * bs
    Wd = int(math.ceil(max(head_w, body_w))) + 2
    Hd = int(math.ceil(head_h * hs + body_h * bs - overlap + 2))
    out = Image.new('RGBA', (Wd, Hd), (0, 0, 0, 0))
    cx = Wd / 2
    head_y = (Hd - (head_h * hs + body_h * bs - overlap)) / 2
    body_y = head_y + head_h * hs - overlap
    body = img.crop((0, int(body_start * ky), sw, int(body_end * ky))).resize((max(1, round(body_w)), max(1, round(body_h * bs))), Image.LANCZOS)
    out.alpha_composite(body, (int(round(cx - body_w / 2)), int(round(body_y))))
    head = img.crop((0, 0, sw, int(head_h))).resize((max(1, round(head_w)), max(1, round(head_h * hs))), Image.LANCZOS)
    out.alpha_composite(head, (int(round(cx - head_w / 2)), int(round(head_y))))
    a = np.array(out).astype(np.float32)
    keep = Hd - fade
    for y in range(keep, Hd):
        t = (y - keep) / max(1, fade)
        k = t / .55 * .55 if t < .55 else .55 + (t - .55) / .45 * .45
        a[y, :, 3] *= (1 - min(1, k))
    return Image.fromarray(a.clip(0, 255).astype(np.uint8))


def hue_rotate(rgb, deg):
    a = math.radians(deg); c, s = math.cos(a), math.sin(a)
    m = np.array([
        [0.213 + c * 0.787 - s * 0.213, 0.715 - c * 0.715 - s * 0.715, 0.072 - c * 0.072 + s * 0.928],
        [0.213 - c * 0.213 + s * 0.143, 0.715 + c * 0.285 + s * 0.140, 0.072 - c * 0.072 - s * 0.283],
        [0.213 - c * 0.213 - s * 0.787, 0.715 - c * 0.715 + s * 0.715, 0.072 + c * 0.928 + s * 0.072]])
    return rgb @ m.T


def saturate(rgb, v):
    m = np.array([
        [0.213 + 0.787 * v, 0.715 - 0.715 * v, 0.072 - 0.072 * v],
        [0.213 - 0.213 * v, 0.715 + 0.285 * v, 0.072 - 0.072 * v],
        [0.213 - 0.213 * v, 0.715 - 0.715 * v, 0.072 + 0.928 * v]])
    return rgb @ m.T


def lum(c):
    return c[..., 0] * .3 + c[..., 1] * .59 + c[..., 2] * .11


def set_lum(c, l):
    d = l - lum(c)
    c = c + d[..., None]
    L = lum(c)[..., None]
    n = c.min(-1, keepdims=True); x = c.max(-1, keepdims=True)
    c = np.where(n < 0, L + (c - L) * L / np.maximum(L - n, 1e-6), c)
    c = np.where(x > 1, L + (c - L) * (1 - L) / np.maximum(x - L, 1e-6), c)
    return c


def tint(img):
    """launcher.js tintPet 과 같은 물들이기 (hue-rotate 200° · saturate 1.5 · brightness 1.45 → color 블렌드 → screen)"""
    a = np.array(img).astype(np.float32) / 255
    rgb, al = a[..., :3], a[..., 3]
    rgb = np.clip(hue_rotate(rgb, 200), 0, 1)
    rgb = np.clip(saturate(rgb, 1.5), 0, 1)
    rgb = np.clip(rgb * 1.45, 0, 1)
    h, w = al.shape
    yy, xx = np.mgrid[0:h, 0:w]
    t = ((xx / max(1, w - 1)) + (yy / max(1, h - 1))) / 2
    c0, c1, c2 = np.array([59, 130, 246]) / 255, np.array([34, 211, 238]) / 255, np.array([129, 140, 248]) / 255
    a0, a1, a2 = .55, .45, .5
    t2 = t[..., None]
    gcol = np.where(t2 < .5, c0 + (c1 - c0) * (t2 / .5), c1 + (c2 - c1) * ((t2 - .5) / .5))
    galp = np.where(t < .5, a0 + (a1 - a0) * (t / .5), a1 + (a2 - a1) * ((t - .5) / .5))[..., None]
    blended = set_lum(gcol, lum(rgb))
    rgb = rgb * (1 - galp) + blended * galp
    sc = np.array([120, 210, 255]) / 255
    scr = 1 - (1 - rgb) * (1 - sc)
    rgb = rgb * .75 + scr * .25
    out = np.dstack([np.clip(rgb, 0, 1), al]) * 255
    return Image.fromarray(out.astype(np.uint8))


def rgba(hexs, a):
    hexs = hexs.lstrip('#')
    return tuple(int(hexs[i:i + 2], 16) for i in (0, 2, 4)) + (int(a * 255),)


def radial(size, cx, cy, r, stops):
    yy, xx = np.mgrid[0:size, 0:size].astype(np.float32)
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / r
    out = np.zeros((size, size, 4), np.float32)
    for (p0, c0), (p1, c1) in zip(stops, stops[1:]):
        m = (d >= p0) & (d <= p1)
        k = ((d - p0) / max(1e-6, p1 - p0))[m][:, None]
        out[m] = np.array(c0) * (1 - k) + np.array(c1) * k
    return Image.fromarray(out.clip(0, 255).astype(np.uint8))


def main():
    S = lambda v: v * SS
    cx, cy = W / 2, W * 0.5
    canvas = Image.new('RGBA', (W, W), (0, 0, 0, 0))

    # 1) 유리 원판: 어두운 우주 + 은은한 청록 테
    disk = radial(W, cx, cy, S(248), [(0, (14, 30, 52, 214)), (.62, (7, 16, 30, 200)), (1.0, (4, 9, 18, 186)), (1.0001, (0, 0, 0, 0)), (9, (0, 0, 0, 0))])
    canvas.alpha_composite(disk)
    d = ImageDraw.Draw(canvas)
    d.ellipse([cx - S(247), cy - S(247), cx + S(247), cy + S(247)], outline=(121, 216, 210, 95), width=S(2))
    # 2) 작은 별빛
    rng = np.random.default_rng(23)
    for _ in range(46):
        a = rng.uniform(0, math.tau); r = math.sqrt(rng.uniform(0.02, 0.9)) * S(236)
        x, y = cx + math.cos(a) * r, cy + math.sin(a) * r
        s = rng.uniform(.6, 1.6) * SS
        d.ellipse([x - s, y - s, x + s, y + s], fill=(220, 240, 255, int(rng.uniform(70, 170))))
    # 3) 후광
    canvas.alpha_composite(radial(W, cx, cy, S(200), [(0, (99, 242, 226, 46)), (.5, (110, 168, 255, 20)), (1, (0, 0, 0, 0)), (9, (0, 0, 0, 0))]))

    # 4) 궤도 (안쪽 청록 → 연보라 → 바깥 금빛) + 행성
    tilt = 0.40
    rings = [(S(96), '#79d8d2'), (S(136), '#7c9fd6'), (S(174), '#a294d4'), (S(210), '#d8c69c')]
    planets = [(0, 2.2, '#63f2e2', 7), (1, 5.4, '#6ea8ff', 9), (2, 0.6, '#b49cff', 8), (2, 3.6, '#ffb38a', 6), (3, 4.4, '#f5d58a', 10), (3, 1.3, '#7fe6ff', 7)]
    lay = Image.new('RGBA', (W, W), (0, 0, 0, 0)); ld = ImageDraw.Draw(lay)
    for rx, col in rings:
        ry = rx * tilt
        ld.ellipse([cx - rx, cy - ry, cx + rx, cy + ry], outline=rgba(col, .55), width=S(2))
    canvas.alpha_composite(lay)
    glow = Image.new('RGBA', (W, W), (0, 0, 0, 0)); gd = ImageDraw.Draw(glow)
    dots = Image.new('RGBA', (W, W), (0, 0, 0, 0)); dd = ImageDraw.Draw(dots)
    for ri, ang, col, rad in planets:
        rx = rings[ri][0]; ry = rx * tilt
        x, y = cx + math.cos(ang) * rx, cy + math.sin(ang) * ry
        r = S(rad)
        gd.ellipse([x - r * 2.2, y - r * 2.2, x + r * 2.2, y + r * 2.2], fill=rgba(col, .45))
        dd.ellipse([x - r, y - r, x + r, y + r], fill=rgba(col, 1))
        dd.ellipse([x - r * .45 - r * .25, y - r * .45 - r * .25, x - r * .45 + r * .25, y - r * .45 + r * .25], fill=(255, 255, 255, 150))
    canvas.alpha_composite(glow.filter(ImageFilter.GaussianBlur(S(6))))
    canvas.alpha_composite(dots)

    # 5) 구름이 둘레 코로나 + 도는 고리 조각
    h = S(250)                      # 흉상 전체 높이
    head_y = cy
    canvas.alpha_composite(radial(W, cx, head_y, h * 1.0, [(0, (0, 0, 0, 0)), (.42, (0, 0, 0, 0)), (.55, (236, 252, 255, 60)), (.75, (168, 232, 252, 26)), (1, (96, 160, 235, 0)), (9, (0, 0, 0, 0))]))
    rr = h * 0.46
    ring = Image.new('RGBA', (W, W), (0, 0, 0, 0)); rd = ImageDraw.Draw(ring)
    box = [cx - rr, head_y - rr, cx + rr, head_y + rr]
    rd.ellipse(box, outline=rgba('#7fe6ff', .2), width=S(1))
    for a0, col in [(0, '#22d3ee'), (1.9, '#38bdf8'), (3.6, '#8b5cf6'), (5.2, '#2563eb')]:
        rd.arc(box, math.degrees(a0 + .4), math.degrees(a0 + .9), fill=rgba(col, .75), width=S(4))
    canvas.alpha_composite(ring)

    # 6) 구름이 (앱과 같은 흉상 + 청록 물들이기)
    # 🐱 새 캐릭터(www/grum-character.js 의 ACTIVE 가 classic 이 아님)면 본래 색 그대로
    _act = re.search(r"const ACTIVE = '([a-z0-9-]+)'", open(os.path.join(ROOT, 'www/grum-character.js'), encoding='utf-8').read()) if os.path.exists(os.path.join(ROOT, 'www/grum-character.js')) else None
    pet = bust(Image.open(SRC).convert('RGBA'))
    if not _act or _act.group(1) == 'classic': pet = tint(pet)
    ar = pet.width / pet.height
    pw, ph = int(h * ar), int(h)
    pet = pet.resize((pw, ph), Image.LANCZOS)
    top = int(head_y - h * 0.52)
    shadow = Image.new('RGBA', (W, W), (0, 0, 0, 0))
    sh = Image.new('RGBA', pet.size, (40, 160, 230, 0)); sh.putalpha(pet.getchannel('A').point(lambda v: int(v * .55)))
    shadow.alpha_composite(sh, (int(cx - pw / 2), top))
    canvas.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(S(9))))
    canvas.alpha_composite(pet, (int(cx - pw / 2), top))

    # 7) 앞쪽 궤도 반쪽(구름이 아래로 지나가는 선)을 살짝 다시 그어 입체감
    front = Image.new('RGBA', (W, W), (0, 0, 0, 0)); fd = ImageDraw.Draw(front)
    for rx, col in rings[:2]:
        ry = rx * tilt
        fd.arc([cx - rx, cy - ry, cx + rx, cy + ry], 20, 160, fill=rgba(col, .45), width=S(2))
    canvas.alpha_composite(front)

    out = canvas.resize((N, N), Image.LANCZOS)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    out.save(OUT, optimize=True)
    print('저장:', OUT, out.size)


if __name__ == '__main__':
    main()
