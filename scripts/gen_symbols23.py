#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Draw the built-in pixel icon pack (format v2) with the 23x23 drawings by Syed Sarib.

SUN and MOON_STAR are the pixels of "sun" and "moon-star" from "Sarib pixel art
icons" by Syed Sarib, CC BY 4.0; only their darkest edge colours are a little
lighter. CLOUD is the silhouette of "cloud-rain" from the same set. Everything
else is drawn here in the palette and with the shading rule of the set: one dark
outline, one light edge at the top left, one shade edge at the bottom right.

Usage:
    python3 scripts/gen_symbols23.py            write the pack
    python3 scripts/gen_symbols23.py --check    fail if the pack differs
"""

from __future__ import annotations

import argparse
import io
import json
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "app/src/main/assets/iconpack-syed"

# The darkest gold and orange of the set (874808, 874802, 872c02) reach only 2.4 to
# 2.96 against the black widget outline, the readability gate asks for 3.0.
PALETTE = {
    "#": "77839c", "o": "fbfaf7", "w": "ffffff", "l": "f7f5ec", "c": "c4dad5",  # cloud
    "n": "8b4b0a", "m": "cf8306", "y": "ebbc18", "k": "ffecb5",  # gold
    "N": "8b4b04", "M": "cf860c", "Y": "eabf11", "K": "feeeba",  # moon
    "r": "a23a06", "q": "c7550c", "p": "f8820c", "x": "fec28a",  # sun rays
    "a": "0a5881", "b": "0f8abe", "B": "0bbaf0", "s": "2eeff6",  # water
    "i": "1c6381", "j": "499cba", "J": "75cadf", "I": "bdf2ed",  # ice, wind
    "g": "555b64", "h": "848c97", "H": "aeb8c2", "G": "d9e2e5",  # fog, metal
    "d": "71010b", "e": "bd0b1a", "f": "fe3131", "F": "ff966d",  # red
}
# outline, light edge, body, shade edge
WHITE, GREY, GOLD, MOON, BLUE = "#olc", "gGHh", "nkym", "NKYM", "asBb"

CONDITIONS = ("CLEAR", "PARTLY_CLOUDY", "CLOUDY", "FOG", "DRIZZLE", "RAIN", "HEAVY_RAIN",
              "SNOW", "SLEET", "HAIL", "THUNDER", "WIND", "UNKNOWN")


class Grid:
    def __init__(self, size: int) -> None:
        self.size = size
        self.px: dict[tuple[int, int], str] = {}

    def put(self, x: int, y: int, rows: str) -> "Grid":
        """Pastes drawn pixels; '.' stays as it is."""
        for dy, row in enumerate(rows.split()):
            for dx, char in enumerate(row):
                if char != ".":
                    self.px[x + dx, y + dy] = char
        return self

    def puts(self, rows: str, *places: tuple[int, int]) -> "Grid":
        for x, y in places:
            self.put(x, y, rows)
        return self

    def shape(self, x: int, y: int, mask: str, material: str) -> "Grid":
        """Draws a silhouette with the shading rule of the set."""
        rows = mask.split()
        cells = {(dx, dy) for dy, row in enumerate(rows) for dx, c in enumerate(row) if c == "X"}
        edge = {(a, b) for a, b in cells
                if not {(a - 1, b), (a + 1, b), (a, b - 1), (a, b + 1)} <= cells}
        outline, light, body, shade = material
        for a, b in cells:
            if (a, b) in edge:
                char = outline
            elif (a + 1, b) in edge or (a, b + 1) in edge:
                char = shade
            elif (a - 1, b) in edge or (a, b - 1) in edge:
                char = light
            else:
                char = body
            self.px[x + a, y + b] = char
        return self

    def image(self) -> Image.Image:
        image = Image.new("RGBA", (self.size, self.size))
        for (x, y), char in self.px.items():
            if not (0 <= x < self.size and 0 <= y < self.size):
                raise ValueError(f"pixel {x},{y} outside {self.size}")
            value = PALETTE[char]
            image.putpixel((x, y), tuple(int(value[i:i + 2], 16) for i in (0, 2, 4)) + (255,))
        return image


# ---- 23x23 weather, used from factor 2 on -----------------------------------

SUN = """
..........rrrr.........
..........rxpr.........
...r......rpqr....r....
..rpr.....rrrr...rpr...
..rppr..........rxqr...
...rpr...nnnnn..rpr....
....r..nnkkkkknn.r.....
......nkkwyyyykyn......
......nkwyyyyyymn......
.....nkywyyyyyyymn.....
rrrr.nkyyyyyyyyymn..rrr
rxpr.nkyyyyyyyyymn..rpr
rpqr.nkyyyyyyyyymn..rpr
rrrr.nkyyyyyyyyymn..rrr
......nkyyyyyyymn......
......nymyyyyymmn......
....r..nnmmmmmnn.r.....
...rpr...nnnnn..rpr....
..rxqr..........rppr...
..rpr............rpr...
...r......rrrr....r....
..........rppr.........
..........rrrr.........
"""
MOON_STAR = """
.......................
..................NMN..
.........MM.......MYN..
.......MMKYN....NMMYNMN
.....MMKKMN.....MYYYYYN
....MKKYYMN.....NNNYNNN
....MKYYYMN.......MYN..
...MKYYYYMN.......NNN..
...MKYYYYMN............
..MKYYYYYYYN...........
..MKYYYYYYYYN..........
..MKYYYYYYYYYN.....M...
..MKYYYYYYYYYYNMMMMYN..
..MYYYYYYYYYYYKKKKKMN..
...NKYYYYYYYYYYYYYMN...
...MYYYYYYYYYYYYYYMN...
....NKYYYYYYYYYYYMN....
....MYMYYYYYYYYYMMN....
.....NNYMYYYYYMMNN.....
.......NNYMMMMNN.......
.........NNNNN.........
.......................
.......................
"""
GUST = """
.........XXXXX.........
........XXXXXXX........
........XXXXXXXX.......
........XXX.XXXX.......
............XXXX..XXXX.
.XXXXXXXXXXXXXXX.XXXXXX
XXXXXXXXXXXXXXX..XXXXXX
.XXXXXXXXXXXXX...XX.XXX
....................XXX
....XXXXXXXXXXXXXXXXXXX
...XXXXXXXXXXXXXXXXXXX.
....XXXXXXXXXXXXXXXXX..
.......................
.XXXXXXXXXXXXX.........
XXXXXXXXXXXXXXX........
.XXXXXXXXXXXXXXX.......
............XXXX.......
........XXX.XXXX.......
........XXXXXXXX.......
........XXXXXXX........
.........XXXXX.........
"""
CLOUD = """
........XXXXX.......
......XXXXXXXXX.....
.....XXXXXXXXXXX....
.....XXXXXXXXXXX....
....XXXXXXXXXXXXX...
..XXXXXXXXXXXXXXX...
XXXXXXXXXXXXXXXXXX..
XXXXXXXXXXXXXXXXXXX.
XXXXXXXXXXXXXXXXXXXX
XXXXXXXXXXXXXXXXXXXX
XXXXXXXXXXXXXXXXXXXX
XXXXXXXXXXXXXXXXXXXX
.XXXXXXXXXXXXXXXXXX.
"""
SMALL_CLOUD = """
......XXXX.......
....XXXXXXXX.....
...XXXXXXXXXX....
..XXXXXXXXXXX....
.XXXXXXXXXXXXXX..
XXXXXXXXXXXXXXXX.
XXXXXXXXXXXXXXXXX
XXXXXXXXXXXXXXXXX
XXXXXXXXXXXXXXXXX
.XXXXXXXXXXXXXXX.
"""
DISC = """
....XXXXX....
..XXXXXXXXX..
.XXXXXXXXXXX.
.XXXXXXXXXXX.
XXXXXXXXXXXXX
XXXXXXXXXXXXX
XXXXXXXXXXXXX
XXXXXXXXXXXXX
XXXXXXXXXXXXX
.XXXXXXXXXXX.
.XXXXXXXXXXX.
..XXXXXXXXX..
....XXXXX....
"""
CRESCENT = """
.....XXXX......
...XXXXX.......
..XXXXX........
.XXXXXX........
.XXXXXX........
XXXXXXX........
XXXXXXXX.......
XXXXXXXXX.....X
XXXXXXXXXXXXXXX
XXXXXXXXXXXXXXX
.XXXXXXXXXXXXX.
.XXXXXXXXXXXXX.
..XXXXXXXXXXX..
...XXXXXXXXX...
.....XXXXX.....
"""
BOLT = """
....XXXXXX
...XXXXXX.
..XXXXXX..
.XXXXXX...
XXXXXXXXX.
XXXXXXXX..
...XXXXX..
..XXXXX...
..XXXX....
.XXXX.....
.XXX......
.XX.......
"""
# Below the cloud, not on it: with the icon colour "like text" all pixels get one colour.
# Orange stands out from the blue drops and shows on light and on dark without an outline.
QUESTION = """
.pppppp.
ppqqqqpq
pq....pq
.....ppq
...ppqq.
...pq...
........
...pp...
...pq...
"""

# The widget outline is 1 to 1.5 cells wide at 23x23: gaps of 5 cells stay open.
DROP = ".s bB"
MIST = ".s sB bB"
BIG_DROP = "...s... ..sB... ..sBb.. .sBBBb. .sBBBb. .BBBbb. ..bbb.."
RAY_V = "rrrr rxpr rpqr rrrr"
RAY_D1 = ".rr. rxpr .rqr ..r."  # top left
RAY_D2 = ".rr. rxpr rqr. .r.."  # top right
STREAK = "..sB ..BB .sBb .BB. sBb. BB.."
LONG = "..sB ..BB .sBb .BB. .BB. sBb. BB.. bb.."
FLAKE = "...I... .I.I.I. ..III.. IIIwIII ..III.. .I.I.I. ...I..."
BALL = "..###.. .#wwo#. #wwool# #woolc# #oolcc# .#lcc#. ..###.."
SMALL_BALL = ".###. #wol# #olc# #lcc# .###."


def large(name: str, night: bool) -> Grid:
    g = Grid(23)
    if name == "CLEAR":
        return g.put(0, 0, MOON_STAR if night else SUN)
    if name == "PARTLY_CLOUDY":
        if night:
            g.shape(6, 1, CRESCENT, MOON).put(18, 2, ".MM. MKYM MYYM .MM.")
        else:
            g.shape(7, 4, DISC, GOLD)
            g.puts(RAY_V, (12, 0)).puts("rrrr rxpr rpqr rrrr", (19, 9))
            g.put(5, 2, RAY_D1).put(18, 2, RAY_D2).put(18, 16, "rr. rpr .rr")
        return g.shape(0, 12, SMALL_CLOUD, WHITE)
    if name == "CLOUDY":
        return g.shape(6, 3, SMALL_CLOUD, GREY).shape(0, 7, CLOUD, WHITE)
    if name == "FOG":
        g.shape(1, 0, CLOUD, WHITE)
        for x, y, width in ((0, 11, 19), (4, 15, 19), (1, 19, 18)):
            g.put(x, y, f"{'h' * width} H{'G' * (width - 2)}H {'h' * width}")
        return g
    if name == "WIND":
        return g.shape(0, 1, GUST, "iIJJ")
    if name == "UNKNOWN":
        return g.shape(1, 0, CLOUD, WHITE).put(7, 14, QUESTION)
    dark = name in ("HEAVY_RAIN", "THUNDER", "HAIL")
    g.shape(1, 0, CLOUD, GREY if dark else WHITE)
    if name == "DRIZZLE":
        g.puts(MIST, (3, 14), (10, 16), (17, 14))
    elif name == "RAIN":
        g.puts(STREAK, (3, 14), (9, 14), (15, 14)).puts(DROP, (7, 21), (13, 21))
    elif name == "HEAVY_RAIN":
        g.puts(LONG, (1, 14), (5, 15), (9, 14), (13, 15), (17, 14))
    elif name == "SNOW":
        g.puts(FLAKE, (2, 14), (13, 16))
    elif name == "SLEET":
        g.put(2, 16, BIG_DROP).put(13, 14, FLAKE)
    elif name == "HAIL":
        g.put(3, 16, BALL).put(15, 14, SMALL_BALL)
    elif name == "THUNDER":
        g.shape(6, 11, BOLT, GOLD)
    return g


# ---- 16x16 weather, used below factor 2 and by provider contract v1 ---------

# At factor 1 the widget outline is 3 cells wide and closes every gap up to 6 cells.
# There only colour, size and the outer shape tell icons apart, so parts are few and solid.
FLAKE16 = "I.I.I .III. IIwII .III. I.I.I"
DROP16 = "..s.. .sBB. sBBBb sBBBb .BBb."
BALL16 = ".ww. wwol wolc .lc."
CLOUD16 = """
.....XXXX......
....XXXXXX.....
...XXXXXXXXX...
.XXXXXXXXXXXX..
XXXXXXXXXXXXXX.
XXXXXXXXXXXXXXX
XXXXXXXXXXXXXXX
XXXXXXXXXXXXXXX
.XXXXXXXXXXXXX.
"""
SMALL_CLOUD16 = """
....XXX.....
..XXXXXX....
.XXXXXXXXX..
XXXXXXXXXXX.
XXXXXXXXXXXX
XXXXXXXXXXXX
.XXXXXXXXXX.
"""
SUN16 = """
................
.......rr.......
...r...pp...r...
..rp.nnnnnn.pr..
....nkkkkyyn....
...nkkkyyyyyn...
...nkkyyyyyyn...
.rpnkyyyyyyynpr.
.rpnkyyyyyymnpr.
...nyyyyyyymn...
...nyyyyyymmn...
....nyyymmmn....
..rp.nnnnnn.pr..
...r...pp...r...
.......rr.......
................
"""
SUNRISE16 = """
................
.......rr.......
...r...pp..r....
..rp.nnnnn.pr...
....nkkkyyn.....
...nkkyyyyyn....
...nkyyyyyyn....
...nkyyyyymnpr..
...nkyyyyymnpr..
....nyyymmn.....
.....nnnnn......
"""
MOON16 = """
.....NN......M..
...NNKN.....MYM.
..NKKYN......M..
..NKYYN.........
.NKYYYN.........
.NKYYYYN........
.NKYYYYYN.......
.NKYYYYYYN......
.NKYYYYYYYNNNN..
.NYYYYYYYYYYMN..
..NYYYYYYYYYMN..
..NYYYYYYYYMN...
...NMYYYYMMN....
....NNMMMNN.....
......NNN.......
"""
WIND16 = """
.......iii......
......iIJJi.....
..ii..i..Ji.....
.iIJi...iJi..ii.
iJJJJJJJJji.iIJi
.iiiiiiiii..i.Ji
...iiiiiiiiiiiJi
..iIIIIJJJJJJJji
...iiiiiiiiiiii.
iiiiiiii........
IJJJJJJji.......
iiiiiiiJji......
......iJji......
.......ii.......
"""
BOLT16 = """
..XXXXX
.XXXXX.
XXXXXX.
.XXXX..
.XXX...
.XX....
.X.....
"""


def small(name: str, night: bool) -> Grid:
    g = Grid(16)
    if name == "CLEAR":
        return g.put(0, 0, MOON16 if night else SUN16)
    if name == "PARTLY_CLOUDY":
        if night:
            g.put(3, 0, "...NNN...... ..NKYN...M.. .NKYN...MYM. .NKYN....M.. NKYYN....... NKYYYN...... "
                  "NKYYYYNNNN.. NYYYYYYYYMN. .NYYYYYYMN.. ..NYYYYMN... ...NNNNN....")
        else:
            g.put(0, 0, SUNRISE16)
        return g.shape(0, 8, SMALL_CLOUD16, WHITE)
    if name == "CLOUDY":
        return g.shape(4, 2, SMALL_CLOUD16, GREY).shape(0, 5, CLOUD16, WHITE)
    if name == "FOG":
        g.shape(0, 0, CLOUD16, WHITE)
        for x, y, width in ((0, 8, 13), (3, 11, 13), (1, 14, 12)):
            g.put(x, y, "G" * width + " " + "g" * width)
        return g
    if name == "WIND":
        return g.put(0, 1, WIND16)
    if name == "UNKNOWN":
        return g.shape(0, 0, CLOUD16, WHITE).put(4, 10, ".pppp. pq..pq ...pq. ..pq.. ...... ..pq..")
    dark = name in ("HEAVY_RAIN", "THUNDER", "HAIL")
    g.shape(0, 0, CLOUD16, GREY if dark else WHITE)
    if name == "DRIZZLE":
        g.puts("s B", (2, 10), (7, 10), (12, 10))
    elif name == "RAIN":
        g.puts(".sB .Bb sB. Bb.", (1, 10), (6, 10), (11, 10)).puts("B b", (4, 14), (9, 14))
    elif name == "HEAVY_RAIN":
        g.puts(".B .B .B B. B. b.", (1, 10), (4, 10), (7, 10), (10, 10), (13, 10))
    elif name == "SNOW":
        g.puts(FLAKE16, (1, 10), (9, 11))
    elif name == "SLEET":
        g.put(1, 11, DROP16).put(10, 10, FLAKE16)
    elif name == "HAIL":
        g.puts(BALL16, (1, 11), (9, 10))
    elif name == "THUNDER":
        g.put(5, 7, "..nnnn. .nkyyn nkyyn.. nyyyyn nnyyn. .nyn.. .nyn.. .nn... .n....")
    return g


# ---- 8x8 metric --------------------------------------------------------------

METRICS = {
    "feels": "...GG... ...Gf.G. ...Ff... ...Ff.G. ...Ff... ..Ffff.. ..fffe.. ...ee...",
    "humidity": "....B... ...sB... ..sBBb.. ..sBBb.. .sBBBBb. .sBBBBb. .BBBBbb. ..BBbb..",
    "precip": "..lll... .lllll.. lllllll. ccccccc. ........ B..B..B. b..b..b. ........",
    "pressure": "..HHHH.. .H....H. H....f.H H...f..H H..f...H h......h .h....h. ..hhhh..",
    "uv": "...pp... .p.ky.p. ..kyyy.. pkyyyymp pyyyyymp ..yyym.. .p.mm.p. ...pp...",
    "wind_s": "...II... ..IJJj.. .IJJJJj. IJ.JJ.Jj ...JJ... ...JJ... ...JJ... ...jj...",
    "wind_sw": "...IIIIJ .....JJJ ....JJJJ ...JJJ.J ..JJJ..j .JJJ.... JJJ..... jj......",
}


def metric(name: str) -> Image.Image:
    if name not in METRICS:
        turns = {"wind_w": ("wind_s", 3), "wind_n": ("wind_s", 2), "wind_e": ("wind_s", 1),
                 "wind_nw": ("wind_sw", 3), "wind_ne": ("wind_sw", 2), "wind_se": ("wind_sw", 1)}
        source, quarter = turns[name]
        return metric(source).rotate(90 * quarter)
    return Grid(8).put(0, 0, METRICS[name]).image()


METRIC_NAMES = ("feels", "humidity", "precip", "pressure", "uv", "wind_n", "wind_ne", "wind_e",
                "wind_se", "wind_s", "wind_sw", "wind_w", "wind_nw")

# ---- files -------------------------------------------------------------------

README = """\
# Pixel icons, based on Syed Sarib

Based on "Sarib pixel art icons", pixel set (c) Syed Sarib,
https://syedsarib.com/libraries/pixel-icons, licensed under
Creative Commons Attribution 4.0 International (CC BY 4.0),
https://creativecommons.org/licenses/by/4.0/.
Credit asked for by the author: "Pixel icons by Syed Sarib (syedsarib.com)".

Changes: sun and moon with star have slightly lighter dark edges at 23x23. The cloud silhouette, the colours and the shading come from the set.
All other weather icons, all 16x16 versions and all 8x8 metric icons were drawn
for bitweather.

The shapes of the set trace Lucide icons (https://lucide.dev), ISC License; the
moon traces Lucide's Feather-derived moon icon under the MIT License; see
LICENSE for all notices. The author does not endorse bitweather. The icons come
without warranties, see section 5 of the licence.
"""
LICENCE = """\
Pixel icons by Syed Sarib (syedsarib.com)
Pixel set (c) Syed Sarib, https://syedsarib.com/libraries/pixel-icons
Licensed under Creative Commons Attribution 4.0 International (CC BY 4.0):
https://creativecommons.org/licenses/by/4.0/
Full text: https://creativecommons.org/licenses/by/4.0/legalcode
Changed for bitweather, see README.md. The changes are under the same licence.

Shapes trace Lucide icons (https://lucide.dev):

ISC License

Copyright (c) 2026 Lucide Icons and Contributors

Permission to use, copy, modify, and/or distribute this software for any
purpose with or without fee is hereby granted, provided that the above
copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES
WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR
ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES
WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN
ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF
OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.

The moon shape traces Lucide's moon icon, which Lucide lists as derived from
the Feather project under the MIT License:

The MIT License (MIT) (for the icons listed above)

Copyright (c) 2013-present Cole Bemis

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
"""
PACK = {
    "format": "bitweather-iconpack",
    "version": 2,
    "name": "Pixel icons, based on Syed Sarib",
    "author": "upbox-org, based on art by Syed Sarib",
    "license": "CC-BY-4.0",
    "largeWeatherSize": 23,
}


def png(image: Image.Image) -> bytes:
    buffer = io.BytesIO()
    image.save(buffer, "PNG", optimize=True)
    return buffer.getvalue()


def pack_files() -> dict[str, bytes]:
    files = {
        "pack.json": (json.dumps(PACK, indent=2) + "\n").encode(),
        "README.md": README.encode(),
        "LICENSE": LICENCE.encode(),
    }
    for name in CONDITIONS:
        for variant in ("day", "night"):
            night = variant == "night"
            files[f"weather/{name}_{variant}.png"] = png(small(name, night).image())
            files[f"weather-large/{name}_{variant}.png"] = png(large(name, night).image())
    for name in METRIC_NAMES:
        files[f"metric/{name}.png"] = png(metric(name))
    return files


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--out", type=Path, default=OUT)
    args = parser.parse_args()
    files = pack_files()
    if args.check:
        found = {p.relative_to(args.out).as_posix(): p.read_bytes()
                 for p in args.out.rglob("*") if p.is_file()}
        wrong = sorted(k for k in files.keys() | found.keys() if files.get(k) != found.get(k))
        print("\n".join(f"FAIL: {path} differs from the generator" for path in wrong) or
              f"PASS: {len(files)} files match the generator")
        return 1 if wrong else 0
    for path, data in files.items():
        target = args.out / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
    print(f"wrote {len(files)} files to {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
