"""Run the pinned instance suite's 64 JVM regression and auxiliary tests."""
from pathlib import Path
import os
import sys
import subprocess as sp
import tempfile

here=Path(__file__).resolve().parent
revision='26dcad35dde1e3c520386079733a65c7082bb8c2'
with tempfile.TemporaryDirectory(prefix='rkern-encounters-regression-') as folder:
    root=Path(folder)
    with (root/'checks.tar').open('wb') as output:
        sp.run(['git','archive',revision,'reports/instances'],stdout=output,check=True)
    sp.run(['tar','xf',root/'checks.tar','-C',root],check=True)
    checks=root/'reports/instances'
    (checks/'lib').symlink_to(here/'lib',target_is_directory=True)
    env=os.environ.copy()
    # Functional regression only. Allocation tests run separately with normal tiered compilation.
    env['JAVA_TOOL_OPTIONS']=(env.get('JAVA_TOOL_OPTIONS','')+' -XX:TieredStopAtLevel=1').strip()
    sp.run([sys.executable,'-Bu',checks/'regression.py'],env=env,check=True)
