#!/usr/bin/env python3
"""Builds app/src/main/assets/sky/milkyway_map.png: Milky Way brightness on an RA/Dec map (x: RA 0→360°, y: Dec +90→−90°).

From the d3-celestial outlines in assets/sky/milkyway.txt (five brightness levels). Each level is filled
even-odd (holes stay dark); the two faintest outlines go all the way round the sky, so they are closed over the
north pole and the even-odd fill leaves the band between them. Then softened and given a faint star-cloud texture."""
import os
import numpy as np, cv2
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'app/src/main/assets/sky/milkyway.txt')
OUT = os.path.join(ROOT, 'app/src/main/assets/sky/milkyway_map.png')
W, H = 2048, 1024
def px(ra, dec): return np.stack([ra / 360 * W, (90 - dec) / 180 * H], 1)

levels = np.zeros((6, H, W), np.uint8)
for line in open(SRC):
    if not line.strip() or line.startswith('#'): continue
    p = line.split(); lv = int(p[0]); v = np.array(p[1:], float).reshape(-1, 2)
    ra = np.degrees(np.unwrap(np.radians(v[:, 0]))); dec = v[:, 1]
    if abs(ra[-1] - ra[0]) > 180:  # goes round the sky: close it over the north pole
        ra = np.concatenate([ra, [ra[-1], ra[0]]]); dec = np.concatenate([dec, [90, 90]])
    m = np.zeros((H, W), np.uint8)
    for off in (-720, -360, 0, 360, 720):
        pts = np.round(px(ra + off, dec) * 4).astype(np.int32)  # 2 bits of sub-pixel precision
        cv2.fillPoly(m, [pts], 1, lineType=cv2.LINE_8, shift=2)
    levels[lv] ^= m
# The pole closures leave seams where neighbouring copies meet; the Milky Way never comes near the poles
levels[:, : int(H * 18 / 180)] = 0; levels[:, int(H * 168 / 180):] = 0
b = sum(levels[k].astype(np.float32) for k in range(1, 6)) / 5.0
b = cv2.GaussianBlur(b, (0, 0), W / 360 * 0.6)
rng = np.random.default_rng(7)
tex = np.zeros((H, W), np.float32)
for s, a in ((40, 0.6), (12, 0.4)):  # star clouds; the fine grain comes from the faint stars drawn on top
    n = cv2.resize(rng.random((H // s + 2, W // s + 2)).astype(np.float32), (W, H), interpolation=cv2.INTER_CUBIC)
    tex += a * n
tex = (tex - tex.mean()) / tex.std()
b *= np.clip(1 + 0.28 * tex, 0.4, 2)
b = np.clip(b, 0, 1) ** 0.9
cv2.imwrite(OUT, np.round(b * 255).astype(np.uint8), [cv2.IMWRITE_PNG_COMPRESSION, 9])
print(OUT, os.path.getsize(OUT) // 1024, 'KB')
