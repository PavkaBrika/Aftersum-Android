"""Bump the Android release version in app/build.gradle."""
import re
import sys
from pathlib import Path


def bump(source, level):
    name = re.compile(r'(?m)^(\s*versionName\s+")([0-9]+\.[0-9]+\.[0-9]+)("$)')
    code = re.compile(r'(?m)^(\s*versionCode\s+)([0-9]+)$')
    if len(name.findall(source)) != 1 or len(code.findall(source)) != 1:
        raise ValueError("Expected one literal versionName and versionCode")
    parts = list(map(int, name.search(source)[2].split(".")))
    index = ("major", "minor", "patch").index(level)
    parts[index] += 1
    parts[index + 1:] = [0] * (2 - index)
    version = ".".join(map(str, parts))
    number = int(code.search(source)[2]) + 1
    if number > 2100000000:
        raise ValueError("versionCode exceeds the Google Play limit")
    updated = name.sub(lambda m: m[1] + version + m[3], source)
    return code.sub(lambda m: m[1] + str(number), updated), version


if __name__ == "__main__":
    path = Path(sys.argv[1])
    updated, version = bump(path.read_text(), sys.argv[2])
    path.write_text(updated)
    print(version)
