"""Run after-only checks against the output directory printed by verify.py."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile

here = Path(__file__).resolve().parent
# Captured from separate runs on 835c198560bbcedb681ca3e7f127d9cc10a437c4.
# PotionCheck and Smaller use full stdout. TileTest uses only the PASS lines.
checks = {
    'potions': ('l1j.server.server.model.item.function.PotionCheck',
                'de9654c86c488163099262a63fbc4bf0272c620cbaa306cdb31f3f02d95baa3e'),
    'smaller': ('Smaller',
                '361c12fccd27dfb7ff82498663aa8ea46f2863fee1fea2333cd613775b5abcd3'),
    'tile': ('TileTest',
             '83293716b9d4021868e43591cec139e53be13917730ffbbf74a65f9b85c0739d'),
}
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('results', type=Path, help='verify.py Results directory')
parser.add_argument('check', choices=['all', *checks], default='all', nargs='?')
parser.add_argument('--lib', type=Path, default=here.parent / 'lib', help='report dependency directory')
args = parser.parse_args()
after = args.results.resolve() / 'after'
src = Path.cwd() / 'src'
lib = args.lib.resolve()
for folder in [after / 'production', after / 'memory', src, lib]:
    if not folder.is_dir():
        parser.error(f'Missing directory {folder}. Run from the checkout root after verify.py.')
jdk = Path(os.environ['JAVA_HOME']) / 'bin' if os.getenv('JAVA_HOME') else Path()
cp = os.pathsep.join(str(p) for p in [after / 'memory', after / 'production', lib / '*', src])

for name, (main, expected) in checks.items():
    if args.check not in ('all', name):
        continue
    # Each test uses its own output and JVM so its packet doubles cannot affect another test.
    with tempfile.TemporaryDirectory(prefix='feature-extra-') as tmp:
        sources = sorted((here / name).glob('*.java'))
        subprocess.run([jdk / 'javac', '--enable-preview', '--release', '21', '-proc:none',
                        '-sourcepath', '', '-encoding', 'UTF-8', '-cp', cp, '-d', tmp, *sources],
                       cwd=tmp, check=True, timeout=90)
        result = subprocess.run([jdk / 'java', '--enable-preview', '-ea', '-Xmx768m',
                                 '-cp', tmp + os.pathsep + cp, main], cwd=tmp,
                                check=True, timeout=60, stdout=subprocess.PIPE)
        output = result.stdout.replace(b'\r\n', b'\n')
        if name == 'tile':
            output = b''.join(line for line in output.splitlines(True) if line.startswith(b'PASS '))
        digest = hashlib.sha256(output).hexdigest()
        if digest != expected:
            raise SystemExit(f'{name} differs from 835c198. Expected {expected}, got {digest}\n'
                             + output.decode('utf-8', errors='replace'))
        print(f'{name} | {output.decode().splitlines()[-1]} | 835c198 SHA-256 {digest}', flush=True)
