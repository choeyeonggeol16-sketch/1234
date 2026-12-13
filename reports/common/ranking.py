"""Repeat the 75-frame H2 ranking probe on c01474d and the final tree within the same calendar day."""
import hashlib
import os
from pathlib import Path
import subprocess as sp
import sys
import tempfile

here=Path(__file__).resolve().parent
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
out,reg=(Path(v).resolve() for v in sys.argv[1:3])
fixture=reg/'after'
with tempfile.TemporaryDirectory(prefix='rank-day-') as t:
    td=Path(t)
    def probe(ver,shift):
        work=td/(ver+str(shift))
        work.mkdir()
        source=(out if ver=='before' else Path.cwd())/'src'
        cp=os.pathsep.join(map(str,[work,fixture/'ranking',fixture/'memory',out/ver/'production',here/'lib'/'*',source]))
        if shift:
            # Only the test zone is changed. This replays the GMT-12 calendar
            # day from the archived run when the rerun falls between 12 and 13 UTC.
            code=(fixture/'tests/ranking/RankingTest.java').read_text()
            assert code.count('GMT-12:00')==1
            test=work/'RankingTest.java'
            test.write_text(code.replace('GMT-12:00','GMT-13:00'))
            sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21',
                    '-encoding','UTF-8','-proc:none','-sourcepath','','-cp',cp,'-d',work,test],check=True,timeout=90)
        data=sp.check_output([jdk/'java','--enable-preview','-Xmx768m','-ea','-Dfixed=true',
                              '-XX:TieredStopAtLevel=1','-Dtest.src='+str(source),
                              '-Djava.util.prefs.userRoot='+str(work/'prefs'),'-cp',cp,'RankingTest'],
                             cwd=work,timeout=120)
        assert b'frames=75 ' in data
        print('GMT-13 calendar probe' if shift else 'original test',ver,hashlib.sha256(data).hexdigest())
        return data
    for shift in (False,True):
        assert probe('before',shift)==probe('after',shift)
print('PASS 75 frames under original and shifted test zones, both source versions')
