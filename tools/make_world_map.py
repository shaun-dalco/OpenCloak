"""Writes app/src/main/assets/world.txt, the country outlines that WorldMap.kt draws.

Usage: pip install shapely pycountry && python3 make_world_map.py countries-50m.json world.txt

The input is countries-50m.json from the npm package world-atlas 2.0.2 (Natural Earth, public domain).
Each output line is a country code followed by its rings. A ring is a list of numbers in tenths of a
map unit: the first point, then the step to each next point. The projection must match project() in
Countries.kt.
"""
import json
import sys
from math import floor, log, pi, radians, tan

import pycountry
import shapely
from shapely.geometry import Point, Polygon

WEST = -169  # The map's edge runs through the Bering Strait, so it doesn't cut any country in two.
SCALE = 1020 / 360
RADIUS = 1020 / (2 * pi)
TOP = 1.25 * RADIUS * log(tan(pi / 4 + 0.4 * radians(84)))
TOLERANCE = 0.6
MIN_AREA = 1.5
# Territories that the source lists without a country code.
UNCODED = {"N. Cyprus": "CY", "Somaliland": "SO", "Kosovo": "XK"}


def project(lon, lat):
    return (lon - WEST) * SCALE, TOP - 1.25 * RADIUS * log(tan(pi / 4 + 0.4 * radians(lat)))


topology = json.load(open(sys.argv[1]))
sx, sy = topology["transform"]["scale"]
tx, ty = topology["transform"]["translate"]
arcs = []
for arc in topology["arcs"]:
    x = y = 0
    points = []
    for dx, dy in arc:
        x, y = x + dx, y + dy
        points.append((x * sx + tx, y * sy + ty))
    arcs.append(points)


def ring(indexes):
    points = []
    for i in indexes:
        points += arcs[i] if i >= 0 else arcs[~i][::-1]
    # Follow rings across the 180th meridian instead of jumping to the other side of the world.
    whole = [points[0]]
    for lon, lat in points[1:]:
        whole.append((lon - 360 * round((lon - whole[-1][0]) / 360), lat))
    middle = sum(lon for lon, _ in whole) / len(whole)
    turn = 360 * floor((middle - WEST) / 360)
    return [project(lon - turn, lat) for lon, lat in whole]


shapes = {}
for item in topology["objects"]["countries"]["geometries"]:
    name = item["properties"]["name"]
    if name == "Antarctica" or not item.get("arcs"):
        continue
    country = pycountry.countries.get(numeric=item.get("id", ""))
    code = country.alpha_2 if country else UNCODED.get(name, "--")
    polygons = [item["arcs"]] if item["type"] == "Polygon" else item["arcs"]
    for p in polygons:
        shape = shapely.make_valid(Polygon(ring(p[0]), [ring(hole) for hole in p[1:]]))
        shapes.setdefault(code, []).append(shape)

# The source draws Crimea as part of Russia. The UN and most atlases place it in Ukraine.
crimea = Point(project(34.3, 45.3))
moved = [s for s in shapes["RU"] if s.contains(crimea)]
shapes["RU"] = [s for s in shapes["RU"] if s not in moved]
shapes["UA"] += moved

codes = sorted(shapes)
merged = [shapely.unary_union(shapes[c]).buffer(0) for c in codes]
simple = shapely.coverage_simplify(merged, TOLERANCE)

lines = []
for code, shape in zip(codes, simple):
    rings = []
    for part in getattr(shape, "geoms", [shape]):
        if part.is_empty or part.area < MIN_AREA:
            continue
        for r in [part.exterior, *part.interiors]:
            points = [(round(x * 10), round(y * 10)) for x, y in r.coords[:-1]]
            steps = [points[0]] + [(b[0] - a[0], b[1] - a[1]) for a, b in zip(points, points[1:])]
            rings.append(" ".join(f"{x} {y}" for x, y in steps))
    if rings:
        lines.append(f"{code}|" + "|".join(rings))
with open(sys.argv[2], "w") as out:
    out.write("\n".join(lines) + "\n")
print(len(lines), "countries; Crimea parts moved:", len(moved))
print("lowest point", max(s.bounds[3] for s in simple if not s.is_empty))
