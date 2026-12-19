#!/usr/bin/env python3
"""Builds the drawn-sky data (app/src/main/assets/sky/) from d3-celestial (BSD-3, © Olaf Frohn):
stars to magnitude 5.0 with names, constellation lines and names, and the Milky Way outline.
    python3 tools/make_sky_data.py <folder with stars.6.json, starnames.json, constellations.json, constellations.lines.json, mw.json>"""
import json, math, os, sys

src = sys.argv[1]
out = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "app/src/main/assets/sky")
os.makedirs(out, exist_ok=True)
J = lambda f: json.load(open(os.path.join(src, f), encoding="utf-8"))
ra = lambda lon: lon % 360.0

names = J("starnames.json")
# Modern Greek constellation names, as in the app's texts (tools/greek.py)
import ast as _ast
_g = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "greek.py"), encoding="utf-8").read()
_i = _g.index("T = {"); GREEK = _ast.literal_eval(_g[_i + 4:_g.index("\n}\n", _i) + 2])
with open(os.path.join(out, "stars.txt"), "w", encoding="utf-8") as f:
    f.write("# ra_deg dec_deg mag bv name   (d3-celestial, BSD-3)\n")
    n = 0
    for s in J("stars.6.json")["features"]:
        mag = s["properties"]["mag"]
        if mag > 5.0: continue
        lon, lat = s["geometry"]["coordinates"]
        try: bv = float(s["properties"].get("bv") or 0.6)
        except ValueError: bv = 0.6
        nm = names.get(str(s["id"]), {}).get("name", "") if mag < 2.6 else ""
        f.write(f"{ra(lon):.3f} {lat:.3f} {mag:.2f} {bv:.2f} {nm}\n".rstrip() + "\n"); n += 1
print("stars", n)

with open(os.path.join(out, "lines.txt"), "w", encoding="utf-8") as f:
    f.write("# one polyline per line: ra dec ra dec ...\n")
    for c in J("constellations.lines.json")["features"]:
        for line in c["geometry"]["coordinates"]:
            f.write(" ".join(f"{ra(p[0]):.2f} {p[1]:.2f}" for p in line) + "\n")

with open(os.path.join(out, "names.txt"), "w", encoding="utf-8") as f:
    f.write("# ra dec rank latin_name|greek_name\n")
    for c in J("constellations.json")["features"]:
        lon, lat = c["geometry"]["coordinates"]
        pr = c["properties"]
        f.write(f"{ra(lon):.2f} {lat:.2f} {pr['rank']} {pr['name']}|{GREEK.get(pr['name'], pr.get('el') or pr['name'])}\n")

def dist(a, b):
    return math.hypot((a[0] - b[0]) * math.cos(math.radians(a[1])), a[1] - b[1])

pts = 0
with open(os.path.join(out, "milkyway.txt"), "w", encoding="utf-8") as f:
    f.write("# level then one ring per line: ra dec ra dec ...  (level 1 faintest, 5 brightest)\n")
    for feat in J("mw.json")["features"]:
        level = int(feat["id"][2:])
        for poly in feat["geometry"]["coordinates"]:
            for ring in poly:
                keep = [ring[0]]
                for p in ring[1:]:
                    if dist(p, keep[-1]) >= 0.6: keep.append(p)
                if len(keep) < 4: continue
                pts += len(keep)
                f.write(f"{level} " + " ".join(f"{ra(p[0]):.2f} {p[1]:.2f}" for p in keep) + "\n")
print("milky way points", pts)
