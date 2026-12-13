"""Validate the saved logs or a single check.py all run and tabulate paired measurements."""
from pathlib import Path
from collections import defaultdict
from statistics import median
import re,sys

path=Path(sys.argv[1])
modes='create event creature pages load items storage ai buff'.split()
blocks=defaultdict(list)
def collect(text):
    matches=list(re.finditer(r'(?m)^== (before|after) ([\w.]+) ==$',text))
    for pos,m in enumerate(matches):
        side,full=m.groups()
        name=full.split('.')[-1]
        body=text[m.end():matches[pos+1].start() if pos+1<len(matches) else len(text)]
        rows=[s for s in body.splitlines() if s and not s.startswith('PASS completed ')]
        assert any(s.startswith('PASS ') for s in rows) and not any('FAIL ' in s for s in rows)
        blocks[(side,name)].append(rows)
if path.is_dir():
    for mode in modes:
        text=(path/(mode+'.txt')).read_text()
        assert text.strip().endswith('PASS completed '+mode)
        collect(text)
else:
    text=path.read_text()
    assert text.strip().endswith('PASS completed all')
    collect(text)
expect={'ItemCreateCheck':1, 'EventDataCheck':1, 'CreatureDataCheck':1, 'PageLifetimeCheck':1,
        'ItemLoadCheck':3, 'ItemMemoryCheck':3, 'InventorySaveCheck':1, 'DecisionCheck':1, 'BuffSaveCheck':1}
sides=['before','after']
assert {(s,k):n for s in sides for k,n in expect.items()}=={k:len(v) for k,v in blocks.items()}
print('PASS 26 isolated JVMs for 9 checks')
for name in ['ItemLoadCheck','ItemCreateCheck','InventorySaveCheck','DecisionCheck']:
    assert len({tuple(b) for s in sides for b in blocks[s,name]})==1
    print('MATCH',name)
def lines(side,name,key):
    found=[r for b in blocks[side,name] for r in b if r.startswith(key)]
    assert found,key
    return found
for name,key in [('CreatureDataCheck','DIGEST '),('CreatureDataCheck','LAYOUT '),('ItemMemoryCheck','CHECK ')]:
    assert lines('before',name,key)==lines('after',name,key)
    print('MATCH',name,key.strip())
print('mode before_B/batch after_B/batch saved_B/item percent_saved')
results=defaultdict(list)
for side in sides:
    for row in lines(side,'ItemMemoryCheck','ALLOC '):
        kv=dict(w.split('=',1) for w in row.split()[1:])
        assert kv['items']=='128' and kv['batches']=='2000'
        results[side,kv['mode']].append(float(kv['B/batch']))
assert len(results)==12
for mode in 'EMPTY BASIC PLAIN MIXED EXTENDED FRESH'.split():
    pairs=[results[s,mode] for s in sides]
    assert all(len(group)==3 for group in pairs)
    old,new=map(median,pairs)
    print(mode,old,new,(old-new)/128,round((1-new/old)*100,2))
print('PASS 3 pairs of 6 allocation cases, medians')
for side in sides:
    print(side,*lines(side,'CreatureDataCheck','LAYOUT '))
    for actor in ['CCreature','CNPC','CMonster','User']:
        print(side,*lines(side,'CreatureDataCheck','SIZE '+actor+' '))
    print(side,*lines(side,'CreatureDataCheck','PARALLEL '))
    for r in lines(side,'PageLifetimeCheck','RETAINED '):print(side,r)
    for r in lines(side,'EventDataCheck','RESULT drain '):print(side,r)
