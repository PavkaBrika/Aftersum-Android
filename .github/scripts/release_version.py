"""Bump the Android release version in app/build.gradle."""
import re
import sys
from pathlib import Path


VERSION_NAME = re.compile(r'(?m)^(\s*versionName\s+")([0-9]+\.[0-9]+\.[0-9]+)("$)')
VERSION_CODE = re.compile(r'(?m)^(\s*versionCode\s+)([0-9]+)$')


def read_version(source):
    names = list(VERSION_NAME.finditer(source))
    codes = list(VERSION_CODE.finditer(source))
    if len(names) != 1 or len(codes) != 1:
        raise ValueError("Expected one literal versionName and versionCode")
    return names[0][2], int(codes[0][2])


def bump(source, level):
    current_version, current_number = read_version(source)
    parts = list(map(int, current_version.split(".")))
    index = ("major", "minor", "patch").index(level)
    parts[index] += 1
    parts[index + 1:] = [0] * (2 - index)
    version = ".".join(map(str, parts))
    number = current_number + 1
    if number > 2100000000:
        raise ValueError("versionCode exceeds the Google Play limit")
    updated = VERSION_NAME.sub(lambda m: m[1] + version + m[3], source)
    return VERSION_CODE.sub(lambda m: m[1] + str(number), updated), version


if __name__ == "__main__":
    if sys.argv[1:] == ["--read"]:
        print(*read_version(sys.stdin.read()))
    else:
        path = Path(sys.argv[1])
        updated, version = bump(path.read_text(), sys.argv[2])
        path.write_text(updated)
        print(version)
