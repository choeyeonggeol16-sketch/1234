"""Run the pinned instance suite's 64 JVM regression and auxiliary tests."""
from pathlib import Path
import os
import sys
import subprocess as sp
import tempfile

here=Path(__file__).resolve().parent
revision='26dcad35dde1e3c520386079733a65c7082bb8c2'
with tempfile.TemporaryDirectory(prefix='rkern-runtime-pass-regression-') as folder:
    root=Path(folder)
    with (root/'checks.tar').open('wb') as output:
        sp.run(['git','archive',revision,'reports/instances'],stdout=output,check=True)
    sp.run(['tar','xf',root/'checks.tar','-C',root],check=True)
    checks=root/'reports/instances'
    (checks/'lib').symlink_to(here/'lib',target_is_directory=True)
    # Update private reflection paths and historic declaration checks in temporary copies.
    api = checks/'adapt.py'
    adapter=here/'compatibility.py'
    (checks/'compatibility.py').write_bytes(adapter.read_bytes() if adapter.is_file() else
        sp.check_output(['git','show','2675b546bf7adf214790f4b9a28825449129a23d:reports/objects/compatibility.py']))
    with api.open('a') as f:
        f.write("\n    from compatibility import adapt_api,adapt_scratch\n    adapt_scratch(suite/'verify.py')\n    adapt_api(suite/'api_check.py')\n")
    env=os.environ.copy()
    # Functional regression only. Allocation tests run separately with normal tiered compilation.
    env['JAVA_TOOL_OPTIONS']=(env.get('JAVA_TOOL_OPTIONS','')+' -XX:TieredStopAtLevel=1').strip()
    if len(sys.argv)==1:
        sp.run([sys.executable,'-Bu',checks/'regression.py'],env=env,check=True)
    elif len(sys.argv)==3 and sys.argv[1]=='--resume-api':
        # Resume only the declaration check and the following auxiliary checks.
        # Requires the existing completed 64-JVM run, audited separately by audit.py.
        out=Path(sys.argv[2]).resolve()
        if not (out/'after/run/ManagerListTest.log').exists():raise ValueError(out)
        with (root/'tests.tar').open('wb') as output:
            sp.run(['git','archive','dcd2e9dd6fe4a266eef66103364c4fe075c76d46','reports/features'],stdout=output,check=True)
        sp.run(['tar','xf',root/'tests.tar','-C',root],check=True)
        suite=root/'reports/features'
        (suite/'lib').symlink_to(here/'lib',target_is_directory=True)
        sys.path[:0]=[str(checks),str(suite)]
        from adapt import adapt
        adapt(suite)
        from api_check import compare_api
        jdk=Path(env['JAVA_HOME'])/'bin' if env.get('JAVA_HOME') else Path()
        os.environ.update(env)
        compare_api(suite,out,{'before':out/'baseline/src','after':Path.cwd()/'src'},jdk/'javap')
        sp.run([sys.executable,'-Bu',suite/'extra/run.py',out],env=env,check=True)
    else:raise ValueError('Unexpected arguments')
