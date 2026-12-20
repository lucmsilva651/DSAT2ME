# DSAT2ME

A J2ME viewer for GOES-19 imagery from DSAT/CPTEC-INPE, built for weak
old phones such as the LG C199 (320x240 canvas, ~300 KB Java heap),
running over Wi-Fi or in an emulator.

> **Disclaimer:** DSAT2ME is an experiment and a proof of concept. It
> is **not** meant to be accurate, and it is **not** a source of
> information in any way. The imagery is reprojected with an
> approximate calibration, timestamps can lag, and products can be
> stale or wrong. Do not use it for weather decisions, safety, or
> anything that matters. For real data, use the official DSAT:
> https://www.cptec.inpe.br/dsat/

## How it works

Old phones cannot talk to CPTEC directly: their TLS is refused by the
server (Alert 2,70 protocol_version) and raw sockets are denied. So
DSAT2ME always goes through a small local HTTP proxy
(`proxy/dsat2me-proxy.py`) running on a PC on the same network. There
is no direct-connection mode.

The proxy fetches DSAT full-disk product tiles over HTTPS from
`https://s{0-3}.cptec.inpe.br/goes/goes16/web_tiles/{YYYYMMDD}/{product}/{HHMM}/{z}/{x}/{y}.png`
(5424x5424 raster, observed 2026-12-20), reprojects them pixel by
pixel into the app's lon/lat tile grid using the geostationary
scan-angle projection, and serves plain HTTP locally. Reprojection
needs Pillow on the PC: `pip install pillow`.

Requests to CPTEC identify the client. The app sends
`DSAT2ME/<version> (J2ME; MIDP-2.0; +https://github.com/lucmsilva651/DSAT2ME)`
and the proxy sends its machine, public IP and approximate country:
`DSAT2ME-proxy/0.1.0 (<platform>; host=<hostname>; ip=<public ip>; country=<CC>; +https://github.com/lucmsilva651/DSAT2ME)`.
Set `DSAT2ME_NO_IDENTIFY=1` on the proxy to send a plain User-Agent.

Imagery by CPTEC/INPE, personal non-commercial use. DSAT products
cannot be used commercially or reproduced without CPTEC/INPE
authorization.

## Products

The menu opens a product picker: DSAT full-disk products
(True-Color + IR by default, CH13 IR, CH02 VIS, Natural Color,
Airmass, Night Microphysics, Ash, Dust, SO2, Fire Temperature, Day
Convection), all reprojected by the proxy.

## Language

The UI is in Portuguese by default. On first run a language picker
(in English) offers Portugues or English, saved on the phone; it can
be changed anytime in the menu under Idioma / Language. UI text has
no accents because the bitmap font has no accented glyphs yet.

## Controls

- Arrow keys: pan
- `#`: zoom in, `*`: zoom out (zoom 2-8)
- `0`: home (zoom 8, one pan step right of the midpoint between
  Piquete and Cachoeira Paulista, where CPTEC is located, marked on
  the map as in the original DSAT)
- `5`: refresh to the most recent timestamp
- `9`: about page
- Left softkey: menu (zoom +/-, home, refresh, product, proxy IP,
  language, about). In menus, left softkey selects.
- Right softkey: exit, with confirmation. In menus, right softkey
  goes back; in the main menu it asks to exit.

Menus are fullscreen with slide animations, softkey guides at the
bottom, text wrapping relative to the screen width, and a
pixel-perfect bitmap font (Dogica Pixel, see FONT-LICENSE.md). Tiles
load asynchronously one by one, the UI never blocks on the network,
and anything not being viewed (tiles, menus, animations) is unloaded
immediately. The layout is multires, optimized for 320x240.

## Variants

`toolkit/build-variants.sh` produces `dist/dsat2me.jar` with detailed
boundary outlines (South America countries, Brazilian states, Vale do
Paraiba municipalities, from IBGE mesh), plus `dist/dsat2me-lite.jar`
with compressed outlines for phones with small JAR or heap limits,
same features otherwise.

## Running

1. On a PC on the same Wi-Fi as the phone:
   `pip install pillow`, then `python3 proxy/dsat2me-proxy.py`.
   It prints the proxy address to build with.
2. Build the app with that address embedded in the JAR manifest:
   `cmake -S . -B build-cmake -DDSAT2ME_BASE_URL=http://YOUR-LAN-IP:8080/tiles/`
   then `cmake --build build-cmake`. Or use `./build.sh` with
   `DSAT2ME_BASE_URL` set in the environment.
3. Install `dist/dsat2me.jar` on the phone. If no proxy address is
   embedded, or it stops answering, the app asks for the proxy IP
   and remembers it.

## Building

Debian/Ubuntu dependencies: `openjdk-17-jdk-headless proguard cmake
python3`. `toolkit/install-debian.sh` installs everything and clones
the reference emulator, KEmulator
(https://github.com/shinovon/KEmulator).

The build compiles against minimal MIDP stubs, runs ProGuard for
shrink/optimize/preverify only (no obfuscation, this is open source),
inserts the manifest into the JAR, and runs `toolkit/check-cldc.py`,
which fails the build if the JAR references APIs outside old
CLDC/MIDP (StringBuilder, Double, Float, Math, ArrayList, HashMap,
DataInputStream, class literals). The app itself uses fixed-point
integer math only: the LG C199 JVM hangs executing `double`.

## Project layout

- `src/com/lucmsilva/dsat2me/` - the MIDlet (map, menus, bitmap font,
  cities, outlines, language)
- `res/` - font atlases, DSAT logo, icon, boundary outlines
  (`outlines.bin`, `outlines-lite.bin`)
- `proxy/dsat2me-proxy.py` - local HTTP proxy with reprojection
- `toolkit/` - build helpers, MIDP stubs, outline/font generators,
  Debian installer
- `CMakeLists.txt`, `build.sh` - builds
- `version.txt` - single source of the version, also used in the
  User-Agent and the manifest

## Credits

- Imagery: DSAT / CPTEC-INPE (Brazil)
- Boundaries: IBGE mesh
- Font: Dogica Pixel by R. Mocci (https://rmocci.itch.io/dogica),
  see FONT-LICENSE.md
- Author: Lucas Gabriel (lucmsilva)
- UI styling: Muse AI

## License

2026 Lucas Gabriel (lucmsilva) - Licensed under [BSD 3-Clause License](LICENSE).
Again: experiment and proof of concept only, not accurate, not an
information source.
