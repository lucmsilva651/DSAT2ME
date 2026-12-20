#!/usr/bin/env python3
"""Insert the manifest into the JAR (deflated). No JAD: the proxy
address travels in the JAR manifest itself."""
import os
import shutil
import sys
import zipfile

root = sys.argv[1] if len(sys.argv) > 1 else "."
jar = os.path.join(root, "dist", "dsat2me.jar")
tmp = os.path.join(root, "dist", "tmp.jar")
manifest = os.path.join(root, "build", "manifest.mf")

with zipfile.ZipFile(jar) as zin, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as zout:
    zout.write(manifest, "META-INF/MANIFEST.MF")
    for item in zin.infolist():
        if item.filename != "META-INF/MANIFEST.MF":
            zout.writestr(item, zin.read(item.filename))
shutil.move(tmp, jar)
print("OK: dist/dsat2me.jar (%d bytes)" % os.path.getsize(jar))
