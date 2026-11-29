#!/usr/bin/env python3
"""Paired A/B measurements with the same bounded encrypted endpoint."""
import argparse
from contextlib import contextmanager
import json
import os
from pathlib import Path
import platform
from queue import Empty, Queue
import shutil
import socket
import subprocess
import sys
import tempfile
from threading import Event, Thread
import time

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'jproring_cio_integration_20261120'))
from run_game_ab import classpath, compile_java

# connections, active peers, pipeline window, reply bytes, offered requests/sec
PROFILES = {
    'w1-1024': (1024, 1024, 1, 256, 0),
    'w8-1024': (1024, 1024, 8, 256, 0),
    'w8-rate-1024': (1024, 1024, 8, 256, 60000),
    'w8-pressure-1024': (1024, 1024, 8, 4096, 0),
    'mixed-5000': (5000, 1000, 1, 64, 16000),
    'churn-5000': (5000, 1000, 1, 64, 16000),
    'active-5000': (5000, 5000, 1, 256, 0),
    'large-4096': (1024, 1024, 8, 4096, 0),
    'challenge-10000': (10000, 1000, 1, 64, 16000),
    'smoke': (32, 32, 8, 256, 0),
}
VARIANTS = ('fixed', 'leader-follower')
FIXED_SCHEDULING_VARIANTS = ('fixed', 'fixed-read-priority', 'fixed-empty-mailbox', 'fixed-both')
SCHEDULING_STATS = ('read_overtakes', 'empty_command_locks_skipped', 'empty_close_locks_skipped')
STATS = ('selects', 'claims', 'reads', 'writes', 'wakeups', 'interest_changes',
         'read_overlapping_write', 'leader_lock_contended', 'peer_resets', 'zero_writes')
DISPATCHER_STATS = ('follower_jobs', 'leader_jobs', 'jobs_while_polling', 'follower_signals',
                    'continuation_jobs', 'cleanup_jobs', 'follower_wait_ns', 'posted_wait_ns', 'posted_samples')
POSTED = ('follower_jobs', 'jobs_while_polling', 'continuation_jobs', 'cleanup_jobs', 'leader_jobs')
TIMINGS = ('ready_queue_p99_ns', 'posted_queue_p99_ns', 'max_poll_gap_ns',
           'election_wait_ns', 'leader_role_ns')
BATCH_STATS = ('batches', 'items_claimed', 'max_batch', 'budget_yields', 'ready_jobs')


class Lines:
    def __init__(self, process):
        self.process = process
        self.lines = Queue()
        self.reader = Thread(target=self.read, daemon=True)
        self.reader.start()

    def read(self):
        for line in self.process.stdout:
            self.lines.put(line.decode('utf-8', errors='replace').strip())
        self.lines.put(None)

    def expect(self, prefix, timeout=10):
        try:
            line = self.lines.get(timeout=timeout)
        except Empty as error:
            raise RuntimeError(f'timed out waiting for {prefix}') from error
        if line is None or not line.startswith(prefix):
            raise RuntimeError(f'expected {prefix}, got {line!r}, process={self.process.poll()}')
        return line

    def send(self, line=''):
        self.process.stdin.write(line.encode('utf-8') + b'\n')
        self.process.stdin.flush()


@contextmanager
def launch(command, runtime, log):
    with subprocess.Popen(command, cwd=runtime, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=log,
                          bufsize=0) as process:
        try:
            yield Lines(process)
        finally:
            if process.poll() is None:
                process.kill()
            process.wait(timeout=10)


def compile_fixtures(cp, classes, reuse):
    compile_java(cp, classes, reuse)
    javac = shutil.which('javac')
    compiler = [javac] if javac else ['java', '--module', 'jdk.compiler/com.sun.tools.javac.Main']
    subprocess.run([*compiler, '-source', '21', '-target', '21', '--enable-preview', '-encoding', 'UTF-8', '-cp', cp,
                    '-d', str(classes), *map(str, sorted(HERE.glob('*.java')))], check=True)


def pool(server):
    server.send('POOL')
    return tuple(map(int, server.expect('POOL ').split()[1:]))


def cpu_sample(server):
    server.send('SAMPLE')
    return tuple(map(int, server.expect('SAMPLE ').split()[1:]))


def rss_bytes(pid):
    status = Path(f'/proc/{pid}/status')
    if status.exists():
        return next(int(line.split()[1]) * 1024 for line in status.read_text().splitlines()
                    if line.startswith('VmRSS:'))
    if os.name == 'nt':
        try:
            query = subprocess.run(
                ['powershell.exe', '-NoProfile', '-Command', f'(Get-Process -Id {pid}).WorkingSet64'],
                capture_output=True, text=True, timeout=8)
        except subprocess.TimeoutExpired:
            return None  # Optional telemetry must not discard a completed comparison.
        if query.returncode == 0 and query.stdout.strip().isdigit():
            return int(query.stdout.strip())
    return None


@contextmanager
def reconnect_load(port, duration_ms, enabled):
    if not enabled:
        yield None
        return
    rate = 100
    offered = duration_ms * rate // 1000
    counts = dict(offered=offered, completed=0, errors=0)
    stop = Event()

    def churn():
        start = time.monotonic()
        end = start + duration_ms / 1000
        for sequence in range(offered):
            if stop.wait(max(0, start + sequence / rate - time.monotonic())) or time.monotonic() >= end:
                break
            try:
                with socket.create_connection(('127.0.0.1', int(port)), timeout=0.75) as peer, peer.makefile('rb') as data:
                    header = data.read(2)
                    size = int.from_bytes(header, 'little')
                    if not 3 <= size <= 256 or len(data.read(size - 2)) != size - 2:
                        raise OSError('incomplete reconnect handshake')
                counts['completed'] += 1
            except OSError:
                counts['errors'] += 1

    worker = Thread(target=churn, daemon=True)
    worker.start()
    try:
        yield counts
    finally:
        stop.set()
        worker.join(timeout=3)
        if worker.is_alive():
            raise RuntimeError('reconnect generator did not stop')


def scheduling_flags(variant, audit):
    return [
        f'-Drkern.bench.selectorPrioritizeReads={str(variant in ("fixed-read-priority", "fixed-both")).lower()}',
        f'-Drkern.bench.selectorSkipEmptyMailbox={str(variant in ("fixed-empty-mailbox", "fixed-both")).lower()}',
        f'-Drkern.bench.selectorSchedulingAudit={str(audit).lower()}',
    ]


def measure(cp, runtime, args, trial, variant):
    clients, active, window, payload, rate = PROFILES[args.profile]
    base = ['java', '--enable-preview', f'-XX:ActiveProcessorCount={args.cpus}', '-Xms128m', '-Xmx512m',
            '-XX:MaxDirectMemorySize=768m', '-cp', cp]
    stem = f'{args.profile}-{trial}-{variant}'
    fixed_audit = args.compare_fixed_scheduling and args.audit
    fixed_flags = scheduling_flags(variant, fixed_audit) if args.compare_fixed_scheduling else []
    send_buffer = 4096 if args.profile == 'w8-pressure-1024' else 0
    server_command = [*base, f'-Drkern.bench.libmanAudit={str(args.audit).lower()}',
                      *fixed_flags,
                      '-Xlog:gc,safepoint:file=gc.log', 'LibmanBenchmark', variant, str(clients), str(args.owners),
                      str(payload), str(window), str(send_buffer)]
    server_log = args.output / (stem + '.server.log')
    client_log = args.output / (stem + '.client.log')
    with server_log.open('w') as err, client_log.open('w') as client_err, launch(server_command, runtime, err) as server:
        port = server.expect('READY ', 25).split()[1]
        client_command = [*base, '-Drkern.bench.holdConnections=true', 'GameSendBenchmark',
                          'client-rate' if rate else 'client', port, str(clients), str(window), str(payload),
                          str(args.warmup_ms), str(args.measure_ms), str(active),
                          *([str(rate), str(window)] if rate else ['0'])]
        with launch(client_command, runtime, client_err) as client:
            client.expect('READY', 48)
            start_pool = pool(server)
            if start_pool[:2] != (clients, clients):
                raise RuntimeError(f'expected {clients} live sockets and leases, got {start_pool}')
            client.send()
            client.expect('MEASURE', args.warmup_ms / 1000 + 10)
            before = cpu_sample(server)
            with reconnect_load(port, args.measure_ms, args.profile == 'churn-5000') as reconnects:
                client.expect('END', args.measure_ms / 1000 + 12)
                after = cpu_sample(server)
            end_pool = pool(server)
            if reconnects is not None:
                deadline = time.monotonic() + 3
                while end_pool[:2] != (clients, clients) and time.monotonic() < deadline:
                    time.sleep(0.02)
                    end_pool = pool(server)
                if reconnects['completed'] == 0:
                    raise RuntimeError(f'no reconnects completed: {reconnects}')
            if end_pool[:2] != (clients, clients):
                raise RuntimeError(f'expected {clients} live sockets through the CPU sample, got {end_pool}')
            rss = rss_bytes(server.process.pid)
            client.send()
            offers = None
            if rate:
                fields = dict(s.split('=', 1) for s in client.expect('RATE_RESULT ', 15).split()[1:])
                offers = {k: float(v) if '.' in v else int(v) for k, v in fields.items()}
                if (offers['io_errors'] or offers['incomplete'] or offers['attempted'] != offers['completed']
                        or offers['responded'] != active or offers['offered'] !=
                        offers['attempted'] + offers['missed_window'] + offers['missed_schedule']):
                    raise RuntimeError(f'invalid fixed-rate accounting: {offers}')
            row = client.expect('RESULT ', 18).split()[1:]
            if client.process.wait(timeout=12):
                raise RuntimeError('client stopped with a nonzero exit status')
        deadline = time.monotonic() + 8
        while pool(server)[:2] != (0, 0):
            if time.monotonic() >= deadline:
                raise RuntimeError('connection or lease outlived its peer')
            time.sleep(0.025)
        server.send('STOP')
        if server.expect('DRAINED ', 10) != 'DRAINED 0 0':
            raise RuntimeError('server did not drain')
        workers = {}
        dispatcher = {}
        timings = {}
        batch_stats = {}
        fixed_scheduling = {}
        if fixed_audit:
            counts = server.expect('FIXED_SCHEDULING ').split()[1:]
            fixed_scheduling = dict(zip(SCHEDULING_STATS, map(int, counts), strict=True))
        if variant.startswith('leader-follower'):
            for _ in range(args.owners):
                _, name, *counts = server.expect('WORKER ').split()
                workers[name] = dict(zip(STATS, map(int, counts), strict=True))
            if len(workers) != args.owners or any(not w['reads'] or not w['writes'] or not w['selects']
                                                for w in workers.values()):
                raise RuntimeError(f'selector roles did not rotate: {workers}')
            if args.audit and not any(w['read_overlapping_write'] for w in workers.values()):
                raise RuntimeError(f'no read proceeded during a different worker write: {workers}')
        is_batch = variant.startswith('leader-follower-batch-')
        if variant == 'leader-follower-dispatch' or is_batch:
            for _ in range(args.owners):
                _, name, *counts = server.expect('DISPATCHER ').split()
                dispatcher[name] = dict(zip(DISPATCHER_STATS, map(int, counts), strict=True))
            if len(dispatcher) != args.owners:
                raise RuntimeError(f'incomplete dispatcher worker stats: {dispatcher}')
        if args.audit and workers:
            for _ in range(args.owners):
                _, name, *values = server.expect('TIMINGS ').split()
                timings[name] = dict(zip(TIMINGS, map(int, values), strict=True))
            if set(timings) != set(workers):
                raise RuntimeError(f'incomplete worker timing stats: {timings}')
        if is_batch:
            batch_limit = int(variant.rsplit('-', 1)[1])
            for _ in range(args.owners):
                _, name, *values = server.expect('BATCH ').split()
                batch_stats[name] = dict(zip(BATCH_STATS, map(int, values), strict=True))
            if set(batch_stats) != set(workers) or not all(
                    0 < w['max_batch'] <= batch_limit and w['ready_jobs'] > 0 for w in batch_stats.values()):
                raise RuntimeError(f'wrong batch size or missing ready work: {batch_stats}')
        if server.process.wait(timeout=12):
            raise RuntimeError('server stopped with a nonzero exit status')

    shutil.copyfile(runtime / 'gc.log', args.output / (stem + '.gc.log'))
    provider = next((line.split()[-1] for line in server_log.read_text(errors='replace').splitlines()
                     if line.startswith('SELECTOR_PROVIDER ')), None)
    if not provider or os.name == 'nt' and 'WEPoll' not in provider:
        raise RuntimeError(f'unexpected Selector provider: {provider}')
    samples = int(row[0])
    rps, p50, p95, p99, p999 = map(float, row[1:])
    cpu, allocation, callbacks, read_done, write_done, *posted_values = [
        y - x for x, y in zip(before, after, strict=True)]
    posted = dict(zip(POSTED, posted_values, strict=True))
    if (args.audit and reconnects is not None and variant == 'leader-follower-dispatch'
            and (posted['jobs_while_polling'] <= 0 or posted['cleanup_jobs'] <= 0)):
        raise RuntimeError(f'posted work did not run while the leader polled in the measured window: {posted}')
    return dict(profile=args.profile, variant=variant, trial=trial, clients=clients, active=active,
                owners=args.owners, cpus=args.cpus, audit=args.audit, offered_rps=rate, window=window, payload=payload,
                provider=provider, responses=samples, rps=rps, p50_us=p50, p95_us=p95, p99_us=p99, p999_us=p999,
                server_cpu_us_per_response=cpu / samples / 1000, server_allocation_per_response=allocation / samples,
                server_rss_bytes=rss, direct_bytes=end_pool[2], heap_bytes=end_pool[3], callbacks=callbacks,
                read_completions=read_done, write_completions=write_done, offers=offers, workers=workers,
                reconnects=reconnects, dispatcher=dispatcher, measured_posted_work=posted, timings=timings,
                batch_stats=batch_stats, fixed_scheduling=fixed_scheduling,
                drained_sockets=0, drained_leases=0)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--deps', type=Path, default=Path(tempfile.gettempdir()) / 'rkern-game-ab-deps')
    parser.add_argument('--classes', type=Path, help='reuse precompiled production classes')
    parser.add_argument('--profile', choices=PROFILES, default='mixed-5000')
    parser.add_argument('--pairs', type=int, default=5)
    parser.add_argument('--trial-start', type=int, default=1)
    parser.add_argument('--warmup-ms', type=int, default=5000)
    parser.add_argument('--measure-ms', type=int, default=10000)
    parser.add_argument('--owners', type=int, default=2)
    parser.add_argument('--cpus', type=int, default=2)
    parser.add_argument('--audit', action='store_true')
    parser.add_argument('--compare-wakeups', action='store_true')
    parser.add_argument('--compare-dispatcher', action='store_true')
    parser.add_argument('--compare-batches', action='store_true')
    parser.add_argument('--compare-fixed-scheduling', action='store_true')
    parser.add_argument('--verify-only', action='store_true')
    args = parser.parse_args()
    if min(args.pairs, args.trial_start, args.warmup_ms, args.measure_ms, args.owners, args.cpus) < 1:
        parser.error('counts and intervals must be positive')
    if args.compare_fixed_scheduling and (args.compare_wakeups or args.compare_dispatcher or args.compare_batches):
        parser.error('fixed scheduling and Libman comparisons must run separately')
    args.output = args.output.resolve()
    args.output.mkdir(parents=True, exist_ok=True)
    revision = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=HERE, text=True).strip()
    env = {key: value for key, value in vars(args).items() if key not in ('output', 'deps', 'classes')}
    env.update(revision=revision, platform=platform.platform(), logical_cpus=os.cpu_count(),
               java=subprocess.run(['java', '-version'], capture_output=True, text=True, check=True).stderr)
    (args.output / 'environment.json').write_text(json.dumps(env, indent=2) + '\n')
    print('ENV', json.dumps(env), flush=True)
    variants = VARIANTS
    if args.compare_wakeups or args.compare_dispatcher or args.compare_batches:
        variants = (*variants, 'leader-follower-wake-on-wait')
    if args.compare_dispatcher or args.compare_batches:
        variants = (*variants, 'leader-follower-dispatch')
    if args.compare_batches:
        variants = (*variants, *(f'leader-follower-batch-{size}' for size in (1, 4, 8, 16)))
    if args.compare_fixed_scheduling:
        variants = FIXED_SCHEDULING_VARIANTS
    with tempfile.TemporaryDirectory(prefix='rkern-libman-') as directory:
        work = Path(directory)
        classes = args.classes.resolve() if args.classes else work / 'classes'
        classes.mkdir(exist_ok=True)
        cp = classpath(classes, args.deps.resolve())
        compile_fixtures(cp, classes, args.classes is not None)
        if args.verify_only:
            if args.compare_fixed_scheduling:
                for variant in variants:
                    java = ['java', '--enable-preview', '-XX:ActiveProcessorCount=4',
                            *scheduling_flags(variant, True), '-cp', cp]
                    subprocess.run([*java, 'SelectorFixedSchedulingTest'], cwd=work, timeout=60, check=True)
                    subprocess.run([*java, 'LibmanRegression', variant], cwd=work, timeout=110, check=True)
                    subprocess.run([*java, 'SelectorTransportTest'], cwd=work, timeout=60, check=True)
                return 0
            return subprocess.run(['java', '--enable-preview', '-XX:ActiveProcessorCount=4',
                                   '-Drkern.bench.libmanAudit=true', '-cp', cp, 'LibmanRegression', *variants],
                                  cwd=work, timeout=100).returncode
        failures = 0
        with (args.output / 'results.jsonl').open('w') as out:
            for trial in range(args.trial_start, args.trial_start + args.pairs):
                if len(variants) == 2:
                    order = variants if trial % 2 else variants[::-1]
                else:
                    offset = (trial - 1) % len(variants)
                    order = variants[offset:] + variants[:offset]
                for variant in order:
                    with tempfile.TemporaryDirectory(dir=work) as runtime:
                        try:
                            row = measure(cp, Path(runtime), args, trial, variant)
                        except (OSError, RuntimeError, subprocess.SubprocessError) as error:
                            row = dict(profile=args.profile, variant=variant, trial=trial, error=str(error))
                            failures += 1
                            stem = f'{args.profile}-{trial}-{variant}'
                            for side in ('client', 'server'):
                                log = args.output / (stem + f'.{side}.log')
                                if log.exists():
                                    print(*log.read_text(errors='replace').splitlines()[-8:], sep='\n', flush=True)
                    data = json.dumps(row, allow_nan=False)
                    out.write(data + '\n')
                    out.flush()
                    print('RESULT', data, flush=True)
        return int(bool(failures))


if __name__ == '__main__':
    raise SystemExit(main())
