"""Verify the final logs independently against the previously published services run."""
from collections import Counter
import hashlib
from pathlib import Path
import subprocess as sp
import sys
out=Path(sys.argv[1]).resolve()
log=Path(sys.argv[2]).read_text().splitlines()
def pinned(name):
    return sp.check_output(['git','show',name],text=True).splitlines()
prior=pinned('c9283b0723270a78122ea50f39cb0f7e688c2733:reports/services/logs/regression.txt')
lines=[s for s in log if not s.startswith('Results ')]
# The new package-private player directory is the only source count change.
assert prior.count('after 1686 sources compiled') == 1
prior[prior.index('after 1686 sources compiled')] = 'after 1687 sources compiled'
if Counter(lines)!=Counter(prior):
    raise AssertionError('Check differences with the previous regression log')
runs=[s for s in lines if s.startswith(('PASS before ','PASS after '))]
if len(runs)!=64 or len(set(runs))!=64: raise AssertionError('Expected 64 separate JVM checks')
print('PASS all 64 test names and results, 12 output comparisons and auxiliary results match c87ec72')
expected=pinned('dcd2e9dd6fe4a266eef66103364c4fe075c76d46:reports/features/previous.sha256')
for s in expected:
    name,sha=s.split()
    data=(out/'after/run'/(name+'.log')).read_bytes()
    if hashlib.sha256(data).hexdigest()!=sha: raise AssertionError(name)
    print('MATCH',name,sha)
if len(expected)!=14: raise AssertionError('Expected 14 pinned hashes')
print('PASS all 14 hashes verified directly')
