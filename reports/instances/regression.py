"""Run the earlier RKern feature and memory checks on the current source."""
from pathlib import Path
from adapt import adapt
import os
import subprocess as sp
import sys
import tempfile

revision='dcd2e9dd6fe4a266eef66103364c4fe075c76d46'
here=Path(__file__).resolve().parent

if not os.getenv('DISPLAY'):
    raise SystemExit('Start with xvfb-run -a on a Linux machine without DISPLAY.')
with tempfile.TemporaryDirectory(prefix='rkern-test-history-') as d:
    folder=Path(d)
    tar=folder/'checks.tar'
    with tar.open('wb') as output:
        sp.run(['git','archive',revision,'reports/features'],stdout=output,check=True)
    sp.run(['tar','xf',tar,'-C',folder],check=True)
    suite=folder/'reports/features'
    adapt(suite)
    (suite/'lib').symlink_to(here/'lib',target_is_directory=True)
    command=[sys.executable,'-Bu',suite/'verify.py']
    results=None
    with sp.Popen(command,stdout=sp.PIPE,text=True) as proc:
        for line in proc.stdout:
            print(line,end='',flush=True)
            if line.startswith('Results '):
                results=Path(line.strip().split(' ',1)[1])
    if proc.returncode or results is None:
        raise SystemExit(proc.returncode or 1)
    sp.run([sys.executable,'-Bu',suite/'extra/run.py',results],check=True)
