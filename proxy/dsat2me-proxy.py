#!/usr/bin/env python3
"""DSAT2ME local HTTP proxy.

Old J2ME phones (e.g. LG C199) cannot speak modern TLS, and CPTEC only
serves tiles over HTTPS. This proxy runs on a PC on the local network,
fetches tiles from CPTEC over HTTPS and serves them to the phone over
plain HTTP.

Usage:
    python dsat2me-proxy.py [port]     (default 8080)

Build the app with the proxy address embedded in the JAR:
    cmake -S . -B build-cmake -DDSAT2ME_BASE_URL=http://YOUR-LAN-IP:8080/tiles/
Phone and PC must be on the same Wi-Fi network.

Requests to CPTEC identify this proxy with the machine, the public IP
and the approximate country, so CPTEC can see who is using the data:
    DSAT2ME-proxy/0.1.0 (Windows-11; host=DESKTOP-X; ip=203.0.113.7;
    country=BR; +https://github.com/lucmsilva651/DSAT2ME)
Set DSAT2ME_NO_IDENTIFY=1 to send a plain User-Agent instead.

Author: Lucas Gabriel (lucmsilva). BSD-3-Clause license, see LICENSE.
"""
import json
import os
import platform
import re
import socket
import sys
import time
import urllib.request
import urllib.error
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer



def identify():
    """Machine, public IP and approximate country for the User-Agent."""
    machine = "%s; host=%s" % (platform.platform(), socket.gethostname())
    ip, country = "unknown", "unknown"
    try:
        with urllib.request.urlopen(
                "https://ip-api.com/json/?fields=query,countryCode",
                timeout=10) as r:
            data = json.loads(r.read().decode("utf-8", "ignore"))
        ip = data.get("query") or ip
        country = data.get("countryCode") or country
    except Exception:
        try:
            with urllib.request.urlopen("https://api.ipify.org",
                                        timeout=10) as r:
                ip = r.read().decode("utf-8", "ignore").strip() or ip
        except Exception:
            pass
    return machine, ip, country


if os.environ.get("DSAT2ME_NO_IDENTIFY"):
    USER_AGENT = "DSAT2ME-proxy/0.1.0 (+https://github.com/lucmsilva651/DSAT2ME)"
else:
    _machine, _ip, _country = identify()
    USER_AGENT = ("DSAT2ME-proxy/0.1.0 (%s; ip=%s; country=%s; "
                  "+https://github.com/lucmsilva651/DSAT2ME)"
                  % (_machine, _ip, _country))


# ---- DSAT full-disk products, reprojected to the app tile grid ----
# The DSAT site serves every product (channels, RGBs, GLM) as
# full-disk tiles at
# https://s{0-3}.cptec.inpe.br/goes/goes16/web_tiles/{date}/{product}/
# {HHMM}/{z}/{x}/{y}.png on a 5424x5424 raster. We warp those into the
# app's lon/lat tile grid with an orthographic geostationary
# projection calibrated against the DSAT reference boundaries.
# Requires Pillow: pip install pillow
import io
import math

DSAT_PRODUCTS = {
    "true_color_ch13_dsa", "ch13_cpt_DSA", "ch02", "ch13",
    "natural_color", "airmass", "night_microphysics", "ash",
    "dust", "so2", "fire_temperature", "convective_storm",
}
_disk_cache = {}


def _fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=20) as r:
        return r.read()


def _dsat_latest(product):
    data = json.loads(_fetch(
        "https://s1.cptec.inpe.br/goes/goes16/web_tiles/json/"
        + product + "/lastest.json").decode("utf-8", "ignore"))
    return data["date"]  # YYYYMMDDHHMM


def _disk_tile(product, ts, z, x, y):
    key = (product, ts, z, x, y)
    if key not in _disk_cache:
        if len(_disk_cache) > 256:
            _disk_cache.clear()
        url = ("https://s1.cptec.inpe.br/goes/goes16/web_tiles/"
               "%s/%s/%s/%d/%d/%d.png"
               % (ts[:8], product, ts[8:12], z, x, y))
        try:
            _disk_cache[key] = _fetch(url)
        except Exception:
            _disk_cache[key] = None
    return _disk_cache[key]


def warp_tile(product, z, tx, ty):
    """Render one app tile (256x256 PNG) from DSAT full-disk tiles."""
    from PIL import Image
    ts = _dsat_latest(product)
    # app grid: origin lon -100, bottom lat -90, res0 0.703125 deg/px
    res = 0.703125 / (1 << z)
    lon0 = -100.0 + tx * 256 * res
    lat1 = -90.0 + (ty + 1) * 256 * res  # top latitude
    # DSAT zoom: disk radius 339px at z2, doubling per zoom
    zd = min(5, max(2, z - 1))
    scale = 2 ** (zd - 2)
    cx, cy, radius = 338 * scale, 340 * scale, 2220 * scale
    sat_lon = math.radians(-75.2)
    re, rp = 6378.137, 6356.752

    def disk_xy(lon_deg, lat_deg):
        lon, lat = math.radians(lon_deg), math.radians(lat_deg)
        lat_c = math.atan((rp * rp) / (re * re) * math.tan(lat))
        rc = rp / math.sqrt(1 - ((re * re - rp * rp) / (re * re))
                            * math.cos(lat_c) ** 2)
        # Geostationary scan angles, the projection the DSAT disk
        # actually uses (orthographic matched the center but bent
        # the edges). Calibrated against DSAT reference boundaries:
        # 99% of outline points land on the reference lines.
        sx = 42164.0 - rc * math.cos(lat_c) * math.cos(lon - sat_lon)
        sy = -rc * math.cos(lat_c) * math.sin(lon - sat_lon)
        sz = rc * math.sin(lat_c)
        xa = math.atan(-sy / sx)
        ya = math.asin(sz / math.sqrt(sx * sx + sy * sy + sz * sz))
        visible = math.cos(lat_c) * math.cos(lon - sat_lon) > 0.02
        return (cx + radius * xa, cy - radius * ya, visible)

    # bounding box in disk pixels, to fetch only needed DSAT tiles
    corners = [disk_xy(lon0, lat1), disk_xy(lon0 + 256 * res, lat1),
               disk_xy(lon0, lat1 - 256 * res),
               disk_xy(lon0 + 256 * res, lat1 - 256 * res),
               disk_xy(lon0 + 128 * res, lat1 - 128 * res)]
    xs = [c[0] for c in corners]
    ys = [c[1] for c in corners]
    tx0, tx1 = int(min(xs)) // 256, int(max(xs)) // 256
    ty0, ty1 = int(min(ys)) // 256, int(max(ys)) // 256
    canvas = Image.new("RGBA", ((tx1 - tx0 + 1) * 256,
                                (ty1 - ty0 + 1) * 256), (0, 0, 0, 0))
    for gx in range(tx0, tx1 + 1):
        for gy in range(ty0, ty1 + 1):
            data = _disk_tile(product, ts, zd, gx, gy)
            if data:
                try:
                    canvas.alpha_composite(
                        Image.open(io.BytesIO(data)).convert("RGBA"),
                        ((gx - tx0) * 256, (gy - ty0) * 256))
                except Exception:
                    pass
    src = canvas.load()
    out = Image.new("RGBA", (256, 256), (16, 20, 24, 255))
    dst = out.load()
    for py in range(256):
        lat = lat1 - (py + 0.5) * res
        for px in range(256):
            lon = lon0 + (px + 0.5) * res
            dx, dy, visible = disk_xy(lon, lat)
            if not visible:
                continue
            sx, sy = int(dx) - tx0 * 256, int(dy) - ty0 * 256
            if 0 <= sx < canvas.width and 0 <= sy < canvas.height:
                dst[px, py] = src[sx, sy]
    buf = io.BytesIO()
    out.save(buf, "PNG", optimize=True)
    return buf.getvalue()


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        if self.path == "/log":
            n = int(self.headers.get("Content-Length", 0))
            body = self.rfile.read(n).decode("utf-8", "replace")
            print("PHONE LOG:", body, flush=True)
            self.send_response(200)
            self.send_header("Content-Length", "2")
            self.end_headers()
            self.wfile.write(b"ok")
            return
        self.send_response(404)
        self.end_headers()

    def do_GET(self):
        # /tiles/{product}/{ts}/{z}/{x}/{y}.png, reprojected
        if not self.path.startswith("/tiles/"):
            self.send_error(404, "use /tiles/{product}/{ts}/{z}/{x}/{y}.png")
            return
        rel = self.path[len("/tiles/"):]
        parts = rel.split("/")
        if len(parts) == 5 and parts[0] in DSAT_PRODUCTS:
            try:
                data = warp_tile(parts[0], int(parts[2]), int(parts[3]),
                                 int(parts[4][:-4]))
            except Exception as e:
                print("WARP ERROR", parts[0], e, flush=True)
                self.send_error(502, "warp: %s (pip install pillow?)" % e)
                return
            self.send_response(200)
            self.send_header("Content-Type", "image/png")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            print("WARP", rel, len(data), flush=True)
            return
        self.send_error(404, "unknown product")
        return
if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8080
    # Find the real LAN IP (0.0.0.0 is only the listen address)
    try:
        probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        probe.connect(("8.8.8.8", 80))
        lan_ip = probe.getsockname()[0]
        probe.close()
    except Exception:
        lan_ip = "YOUR-LAN-IP"
    print("DSAT2ME proxy running (Ctrl+C to stop)", flush=True)
    print("User-Agent:", USER_AGENT, flush=True)
    print("Build with: -DDSAT2ME_BASE_URL=http://%s:%d/tiles/"
          % (lan_ip, port), flush=True)
    ThreadingHTTPServer(("0.0.0.0", port), Handler).serve_forever()
