"""Verify an upgrade using the two local APKs and their matching build artifacts."""
import base64
import hashlib
import subprocess
import sys
import zipfile
import zlib


def inputs(prefix, run, original, candidate):
    # With alignment preserved and v1 disabled apksigner only replaces the ZIP tail.
    offset = zipfile.ZipFile(original).start_dir
    digest = hashlib.sha256()
    with open(original, 'rb') as src, open(candidate, 'rb') as signed:
        while src.tell() < offset:
            block = src.read(min(1024 * 1024, offset - src.tell()))
            if not block or block != signed.read(len(block)):
                sys.exit("APK content before signing block changed")
            digest.update(block)
        tail = signed.read()
    digest.update(tail)
    return ['-f', prefix + 'run=' + run, '-f', prefix + 'digest=' + digest.hexdigest(),
            '-f', prefix + 'trailer=' + base64.b64encode(zlib.compress(tail)).decode()]


if __name__ == '__main__':
    previous, old_build, old_apk, current, build, apk = sys.argv[1:]
    subprocess.run(['gh', 'workflow', 'run', 'delivery.yml', '--ref', 'main',
                    *inputs('old_', previous, old_build, old_apk),
                    *inputs('', current, build, apk)], check=True)
