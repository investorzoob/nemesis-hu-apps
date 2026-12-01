#!/usr/bin/env python3
"""Add the NEMESIS app package to a shortcut package's depends=, so NEMESIS installs
(or looks for) the app before the menu tile that points at it.
  add_app_dependency.py <*-nemesis-package.zip> <app package id>
Only the wrapper's NEMESIS.data changes; the signed HMG-API mod inside is untouched."""
import os, sys, zipfile
p, app = sys.argv[1], sys.argv[2]
zin = zipfile.ZipFile(p)
items = [(i, zin.read(i.filename)) for i in zin.infolist()]
zin.close()
out = zipfile.ZipFile(p + ".new", "w", zipfile.ZIP_DEFLATED)
for i, data in items:
    if i.filename == "NEMESIS.data":
        t = data.decode()
        new = t.replace('depends="hmgapi@>=1.0"', 'depends="hmgapi@>=1.0,%s"' % app)
        if new == t:
            sys.exit("unexpected depends= line in NEMESIS.data")
        data = new.encode()
    out.writestr(i, data)
out.close()
os.replace(p + ".new", p)
