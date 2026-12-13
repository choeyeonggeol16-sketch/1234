"""Check stored observations and summarize the independent broadcast JVM pairs."""
from collections import defaultdict
from pathlib import Path
import re,statistics,sys

logs=Path(sys.argv[1])
def read(name):
    return (logs/(name+'.txt')).read_text()

totals={'ai':2,'storage':6,'buff':2,'neighbor':1,'broadcast':6,'world':4,'index':4}
for mode,num in totals.items():
    data=read(mode)
    assert data.count('== ')==num and data.strip().endswith('PASS completed '+mode),mode
print('PASS isolated checks across',sum(totals.values()),'JVMs')
table=defaultdict(lambda:defaultdict(list))
sends={}
for line in read('broadcast').splitlines():
    if line.startswith('== '):
        version=line.split()[1]
    if line.startswith('ALLOC '):
        route,n,deliveries,rounds,amount=(field.split('=')[1] for field in line.split()[1:])
        key=(int(n),route)
        assert sends.setdefault(key,(deliveries,rounds))==(deliveries,rounds)
        table[key][version].append(float(amount))
assert len(table)==21
print('viewers route sends rounds before_B/op after_B/op percent_reduction')
for (n,route),pair in sorted(table.items()):
    assert set(pair)=={'before','after'} and all(len(v)==3 for v in pair.values())
    old,new=[statistics.median(pair[side]) for side in ('before','after')]
    print(n,route,*sends[n,route],old,new,round(100*(1-new/old),4))
print('PASS 21 paired broadcast conditions, matching delivery and iteration counts, medians over 3 runs')
for ver in ['before','after']:
    cases=re.findall(r'== '+ver+r' InventorySaveCheck \w+ ==\n(.*?)PASS isolated CacheD workers drained '+ver,read('storage'),re.S)
    assert len(cases)==3 and len(set(cases))==1
    print('PASS consistent inventory observations in 3 runs',ver)
for name in ('NeighborWorldCheck','PlayerIndexCheck','NpcDeleteReentry'):
    src=read('world' if name=='NeighborWorldCheck' else 'index')
    blocks=defaultdict(list)
    for ver,suffix,body in re.findall(r'== (before|after) [\w.]*'+name+r'([^\n]*?) ==\n(.*?)(?=\n== |\nPASS completed)',src,re.S):
        blocks[ver].append((suffix,body))
    assert blocks['before']==blocks['after'] and len(blocks['after'])==(2 if name=='NeighborWorldCheck' else 1)
    print('PASS identical output',name)
