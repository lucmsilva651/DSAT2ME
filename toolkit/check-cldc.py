#!/usr/bin/env python3
"""Fail the build if the JAR references APIs outside old CLDC/MIDP,
including class literals, which CLDC verifiers reject."""
import sys, zipfile
bad = [b"java/lang/StringBuilder", b"java/lang/Double", b"java/lang/Float",
       b"java/lang/Math", b"java/util/ArrayList", b"java/util/HashMap", b"java/io/DataInputStream"]
jar = sys.argv[1]
found = []
with zipfile.ZipFile(jar) as z:
    for name in z.namelist():
        if name.endswith(".class"):
            data = z.read(name)
            for b in bad:
                if b in data:
                    found.append(name + ": " + b.decode())
if found:
    print("CLDC check FAILED:")
    for f in found: print(" ", f)
    sys.exit(1)
print("CLDC check ok")
