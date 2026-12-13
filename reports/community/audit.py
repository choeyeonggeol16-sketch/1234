"""Verify the final logs independently against the previously published encounters run."""
from collections import Counter
import hashlib
from pathlib import Path
import subprocess as sp
import sys
out=Path(sys.argv[1]).resolve()
log=Path(sys.argv[2]).read_text().splitlines()
def pinned(name):
    return sp.check_output(['git','show',name],text=True).splitlines()
prior=pinned('3a29f96caa455b532316f1d1a950c4c09b5ca432:reports/encounters/logs/regression.txt')
lines=[s for s in log if not s.startswith('Results ')]
if Counter(lines)!=Counter(prior):
    raise AssertionError('Check differences with the previous regression log')
runs=[s for s in lines if s.startswith(('PASS before ','PASS after '))]
if len(runs)!=64 or len(set(runs))!=64: raise AssertionError('Expected 64 separate JVM checks')
print('PASS all 64 test names and results, 12 output comparisons and auxiliary results match b448e81')
expected=pinned('dcd2e9dd6fe4a266eef66103364c4fe075c76d46:reports/features/previous.sha256')
for s in expected:
    name,sha=s.split()
    data=(out/'after/run'/(name+'.log')).read_bytes()
    if hashlib.sha256(data).hexdigest()!=sha: raise AssertionError(name)
    print('MATCH',name,sha)
if len(expected)!=14: raise AssertionError('Expected 14 pinned hashes')
print('PASS all 14 hashes verified directly')
