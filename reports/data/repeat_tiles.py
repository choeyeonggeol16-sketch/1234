"""Replay the tile test in alternating JVM order, one process at a time."""
from pathlib import Path
import os
import re
import statistics
import subprocess as sp
import sys
import tempfile

jdk = Path(os.environ["JAVA_HOME"])/'bin' if os.getenv('JAVA_HOME') else Path()
steady = '--batch' in sys.argv
if steady:
    sys.argv.remove('--batch')
base = Path(sys.argv[1]).resolve()
lib = Path(__file__).resolve().parent/'lib'
if len(sys.argv)>2:
    lib = Path(sys.argv[2]).resolve()
main = 'l1j.server.server.model.character.TileOccupancy.TileCapacity'
samples = {}
for v in ['before','after','after','before']*3:
    wd = base/v
    classes = [wd/'checks',wd/'fixture',wd/'production',lib/'*',
               (base if v == 'before' else Path.cwd())/'src']
    cmd = [jdk/'java','--enable-preview','-ea','-Xmx768m','-javaagent:'+str(wd/'TileCapacity/size.jar'),
           '-cp',os.pathsep.join(map(str,classes)),main]
    if steady:
        cmd[1:1] = ['-Xbatch']
    with tempfile.TemporaryDirectory(prefix='rkern-tiles-') as folder:
        output = sp.check_output(cmd,cwd=folder,text=True,timeout=120)
    if not output.endswith('PASS\n'):
        raise AssertionError(output)
    for name,value in re.findall(r'^((?:PC|NPC) side=\d+ active=\d+) .* nsPerCycle=([\d.]+)$',output,re.M):
        samples.setdefault(name,{'before':[],'after':[]})[v].append(float(value))
if len(samples) != 6:
    raise AssertionError(samples)
for key,series in samples.items():
    a,b = series.values()
    if len(a) != 6 or len(b) != 6:
        raise AssertionError(series)
    print(key,'before=',a,'after=',b)
    print('  median ns per cycle',round(statistics.median(a),2),'->',round(statistics.median(b),2))
