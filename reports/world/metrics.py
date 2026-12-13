"""Print all three independent observations and their median for each case."""
from pathlib import Path
import re
from statistics import median
import sys

out=Path(sys.argv[1]).resolve()
def measure(ver,repeat):
    metrics={}
    for name in ('WorldLoadCheck','DedupWorldCheck','DenseWorldCheck'):
        lines=(out/ver/(name+repeat+'.txt')).read_text().splitlines()
        assert any(line.startswith('PASS ') for line in lines)
        for line in lines:
            if not line.startswith('OBSERVATION ') or 'cpuNsPerScan=' not in line:
                continue
            prefix=re.split(r' (?:cpuNsPerScan|bytesPerScan)=',line,1)[0].removeprefix('OBSERVATION ')
            for metric,value in re.findall(r'(cpuNsPerScan|bytesPerScan)=(\d+)',line):
                key=prefix+' '+metric
                assert key not in metrics
                metrics[key]=int(value)
    return metrics

samples={v:[measure(v,k) for k in ('','1','2')] for v in ('before','after')}
keys=samples['before'][0].keys()
assert len(keys)==37 and all(row.keys()==keys for sample in samples.values() for row in sample)
for key in keys:
    parts=[key]
    for ver,rows in samples.items():
        values=[row[key] for row in rows]
        parts.extend([ver+'='+','.join(map(str,values)),'median='+str(median(values))])
    print(*parts)
print('PASS',len(keys),'metrics with 3 samples per version')
