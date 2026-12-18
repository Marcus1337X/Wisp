"""Send only the public signed ZIP trailer to the manual first-install workflow."""
import base64
import hashlib
import subprocess
import sys
import zipfile

run, original, candidate = sys.argv[1:]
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
subprocess.run(['gh', 'workflow', 'run', 'delivery.yml', '--ref', 'main',
                '-f', 'run=' + run, '-f', 'digest=' + digest.hexdigest(),
                '-f', 'trailer=' + base64.b64encode(tail).decode()], check=True)
