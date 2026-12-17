#!/usr/bin/env python3
"""Adds files to an existing zip (APK) at its root, like `zip -q -j <archive> <files...>`.

Used by build.sh instead of the `zip` command, which is not installed everywhere.
Entries are deflated (as zip does by default); an entry with the same name is replaced.
Usage: zip_add.py <archive.apk> <file> [<file>...]
"""
import os
import shutil
import sys
import tempfile
import zipfile


def main(argv):
    if len(argv) < 3:
        sys.exit("usage: zip_add.py <archive> <file> [<file>...]")
    archive, files = argv[1], argv[2:]
    names = {os.path.basename(f) for f in files}
    with zipfile.ZipFile(archive) as z:
        clash = any(n in names for n in z.namelist())
    if clash:  # rewrite without the old entries, as zip -j would replace them
        fd, tmp = tempfile.mkstemp(suffix=".zip", dir=os.path.dirname(os.path.abspath(archive)))
        os.close(fd)
        with zipfile.ZipFile(archive) as src, zipfile.ZipFile(tmp, "w") as dst:
            for info in src.infolist():
                if info.filename not in names:
                    dst.writestr(info, src.read(info.filename))
        shutil.move(tmp, archive)
    with zipfile.ZipFile(archive, "a", compression=zipfile.ZIP_DEFLATED) as z:
        for f in files:
            z.write(f, arcname=os.path.basename(f))


if __name__ == "__main__":
    main(sys.argv)
