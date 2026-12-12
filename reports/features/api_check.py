"""Check public members in retained top-level Java files after applying the name map."""
from pathlib import Path
import re
import subprocess as sp
def compare_api(here,out,source,javap):
    rows=[s.split('\t') for s in (here/'types.tsv').read_text().splitlines()[1:]]
    table={pkg+'.'+a:pkg+'.'+b for pkg,a,b in rows}
    old,current=source.values()
    def files(path):
        return {'.'.join(f.relative_to(path).with_suffix('').parts) for f in path.rglob('*.java')}
    before=files(old)
    after=files(current)
    removed=set((here/'merged.tsv').read_text().splitlines()[1:])
    expected={line.split('\t')[0] for line in removed}
    missing={name for name in before if table.get(name,name) not in after}
    assert missing==expected,(missing-expected,expected-missing)
    covered=before-missing
    def public(version,names):
        cp=out/version/'production'
        result=set()
        for i in range(0,len(names),300):
            args=[javap,'-J-Duser.language=en','-public','-classpath',str(cp),*names[i:i+300]]
            data=sp.check_output(args,text=True,timeout=120)
            for line in data.splitlines():
                if line.endswith('{'):
                    owner=re.search(r'\b(?:class|interface|enum|record)\s+([\w.$]+)',line)[1]
                if line.startswith('  public '):
                    if version=='before':
                        line=re.sub(r'\bl1j(?:\.\w+)+',lambda m:table.get(m[0],m[0]),line)
                        line=line.replace(' getL1Type(', ' getObjectTypeMask(')
                        if owner.endswith('.L1Type'):line=line.replace(' L1TYPE_',' ')
                    result.add((table.get(owner,owner) if version=='before' else owner,line))
        return result
    a=public('before',sorted(covered))
    b=public('after',sorted(table.get(name,name) for name in covered))
    if a-b:raise AssertionError(sorted(a-b)[:15])
    print('PASS',len(covered),'retained files,',len(a),'public members after name mapping,',len(expected),'merged files')
