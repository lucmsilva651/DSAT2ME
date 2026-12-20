#!/usr/bin/env python3
"""Generate res/outlines.bin from GeoJSON boundary sources.

Usage: gen-outlines.py br-states.geojson sp-municipios.geojson south-america.geojson
Format: for each of 3 groups (states, municipalities, countries):
int32 ringCount, then per ring int32 pointCount + lon/lat int32 microdegrees.
Binary resource instead of Java arrays: static initializers hit the
64KB bytecode limit.
"""
import json, sys, math, struct

def simplify(pts, tol):
    if len(pts) < 3: return pts
    closed = pts[0] == pts[-1]
    if closed: pts = pts[:-1]
    keep = [False]*len(pts); keep[0]=keep[-1]=True
    stack=[(0,len(pts)-1)]
    while stack:
        a,b = stack.pop()
        ax,ay=pts[a]; bx,by=pts[b]
        dx,dy=bx-ax,by-ay; norm=math.hypot(dx,dy) or 1e-9
        worst,wi=tol,-1
        for i in range(a+1,b):
            px,py=pts[i]
            d=abs(dx*(py-ay)-dy*(px-ax))/norm
            if d>worst: worst,wi=d,i
        if wi>=0:
            keep[wi]=True; stack.append((a,wi)); stack.append((wi,b))
    out=[p for p,k in zip(pts,keep) if k]
    if closed and out: out.append(out[0])
    return out

def rings(geom):
    if geom['type']=='Polygon': return geom['coordinates']
    if geom['type']=='MultiPolygon':
        return [r for poly in geom['coordinates'] for r in poly]
    return []

def collect(path, tol, bbox=None):
    data=json.load(open(path)); out=[]
    for f in data['features']:
        for ring in rings(f['geometry']):
            if bbox:
                xs=[p[0] for p in ring]; ys=[p[1] for p in ring]
                if max(xs)<bbox[0] or min(xs)>bbox[1] or max(ys)<bbox[2] or min(ys)>bbox[3]:
                    continue
            s=simplify(ring,tol)
            if len(s)>=3: out.append(s)
    return out

states=collect(sys.argv[1],0.015)
muns=collect(sys.argv[2],0.0015,bbox=(-46.4,-44.3,-23.4,-22.0))
countries=collect(sys.argv[3],0.015) if len(sys.argv)>3 else []
for name,g in [('states',states),('municipalities',muns),('countries',countries)]:
    print(name,'rings',len(g),'points',sum(len(r) for r in g))

with open('res/outlines.bin','wb') as f:
    for group in (states,muns,countries):
        f.write(struct.pack('>i',len(group)))
        for ring in group:
            f.write(struct.pack('>i',len(ring)))
            for lon,lat in ring:
                f.write(struct.pack('>ii',int(round(lon*1e6)),int(round(lat*1e6))))
print('res/outlines.bin ok')
