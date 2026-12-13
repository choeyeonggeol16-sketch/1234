"""Verify both independent clean builds used for the current version."""
from pathlib import Path
import hashlib
import sys

def manifest(root):
    entries = {p.relative_to(root).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest()
               for p in sorted(root.rglob('*.class'))}
    if not entries:
        raise RuntimeError('No classes found at ' + str(root))
    return entries

def after(results):
    return manifest(Path(results).resolve()/'after'/'production')

left, right = map(after, sys.argv[1:3])
diff = sorted(k for k in left.keys() | right.keys() if left.get(k) != right.get(k))
if diff:
    raise AssertionError((len(diff), diff[:10]))
digest = hashlib.sha256(''.join(f'{v}  {k}\n' for k, v in left.items()).encode()).hexdigest()
print('PASS comparison vs regression', len(left), 'identical class files, SHA-256 manifest', digest)
