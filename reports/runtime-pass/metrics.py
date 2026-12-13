"""Recompute measurement deltas. Counts are local to each probe, not total server memory."""
from pathlib import Path
import re,sys
text=Path(sys.argv[1]).read_text()
if not text.rstrip().endswith('PASS all 7 scenario groups, behavior and order'):
    raise ValueError('incomplete probe run')
data={'before':{},'after':{}}
for line in text.splitlines():
    if line.startswith('== '):
        target=data[line.split()[1]]
        continue
    def put(k,value):
        if target.setdefault(k,value)!=value:raise ValueError(k)
    m=re.fullmatch(r'SIZE (\w+) bytes=(\d+) .*',line)
    if m:put('size '+m[1],int(m[2]))
    m=re.match(r'OBSERVATION (fresh|both) bytes=(\d+)',line)
    if m:put('pathfinder '+m[1],int(m[2]))
    m=re.match(r'ALLOC (owners=\d+ rows=\d+ keys=\d+) bytes=(\d+)',line)
    if m:put('capacity '+m[1],int(m[2]))
    m=re.match(r'ALLOC mode=(\S+) rounds=\d+ B/op=([\d.]+)',line)
    if m:put('wire '+m[1],int(float(m[2])))
    m=re.match(r'OBSERVATION (active=\d+ selected=\d+) bytesPerSnapshot=(\d+)',line)
    if m:put('effects '+m[1],int(m[2]))
    m=re.match(r'ALLOC median=(\d+)',line)
    if m:put('item reload median',int(m[1]))
    m=re.match(r'ALLOC knownCycles bytes=(\d+) rounds=(\d+)',line)
    if m:put('known cycle',int(m[1])//int(m[2]))
for side,v in data.items():
    v['size name + description indices']=v['size names']+v['size descriptions']
    if sum(1 for k in v if k.startswith('capacity '))!=21:raise ValueError(side)
left,right=data.values()
if left.keys()!=right.keys():raise AssertionError('probe set changed')
print('Probe\tBefore (bytes)\tAfter (bytes)\tSaved (bytes)\tSaved (%)')
for k,a in left.items():
    b=right[k]
    print(k,a,b,a-b,round(100*(a-b)/a,2) if a else '-',sep='\t')
