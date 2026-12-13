"""Verify the final logs independently against the previously published objects run."""
from collections import Counter
import hashlib
from pathlib import Path
import subprocess as sp
import sys
out=Path(sys.argv[1]).resolve()
log=Path(sys.argv[2]).read_text().splitlines()
def pinned(name):
    return sp.check_output(['git','show',name],text=True).splitlines()
prior=pinned('2675b546bf7adf214790f4b9a28825449129a23d:reports/objects/logs/regression.txt')
lines=[s for s in log if not s.startswith('Results ')]
# This cleanup preserves the complete production file set on both sides.
previous={p for p in sp.check_output(["git","-c","core.quotePath=false","ls-tree","-r","--name-only",
         "b49d2428043eb855955278a5c38c9e544e73c000","--","src"],text=True).splitlines() if p.endswith(".java")}
now={p.as_posix() for p in Path("src").rglob("*.java")}
if len(previous)!=1697 or now!=previous:
    raise AssertionError(("Check source files", len(previous), len(now), sorted(previous ^ now)[:10]))
for side in ("before","after"):
    marker=f"{side} 1697 sources compiled"
    if lines.count(marker)!=1 or prior.count(marker)!=1:
        raise AssertionError(marker)
print("PASS 1697 production source paths unchanged and both regression source counts verified")
# RankingTest includes today's date in Asia/Seoul, GMT-12 and GMT.
# Validate the complete output against both builds from this run. Keep
# every other historical hash, count and pass/fail line pinned.
ranking=[s for s in prior if s.startswith("MATCH RankingTest.log ")]
assert len(ranking)==1
before=(out/'before/run/RankingTest.log').read_bytes()
after=(out/'after/run/RankingTest.log').read_bytes()
assert before==after and b'frames=75 sha256=' in after
current="MATCH RankingTest.log "+hashlib.sha256(after).hexdigest()
print('PASS ranking matched both builds for the run date',current)
print('Archived date',ranking[0])
prior[prior.index(ranking[0])]=current
if Counter(lines)!=Counter(prior):
    raise AssertionError('Check differences with the previous regression log')
runs=[s for s in lines if s.startswith(('PASS before ','PASS after '))]
if len(runs)!=64 or len(set(runs))!=64: raise AssertionError('Expected 64 separate JVM checks')
print('PASS all 64 test names and results, 12 same-run comparisons and auxiliary results verified')
expected=pinned('dcd2e9dd6fe4a266eef66103364c4fe075c76d46:reports/features/previous.sha256')
for s in expected:
    name,sha=s.split()
    data=(out/'after/run'/(name+'.log')).read_bytes()
    if hashlib.sha256(data).hexdigest()!=sha: raise AssertionError(name)
    print('MATCH',name,sha)
if len(expected)!=14: raise AssertionError('Expected 14 pinned hashes')
print('PASS all 14 hashes verified directly')
