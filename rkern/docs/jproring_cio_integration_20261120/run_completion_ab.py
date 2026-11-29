#!/usr/bin/env python3
"""Compare WRITE completion and PacketIngress changes through the real game listener."""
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
import tempfile
from threading import Event, Thread
import time

from run_game_ab import HERE, classpath, compile_java

# Clients, active, window, body bytes, scheduled rate, handler kind.
PROFILES = {
    'smoke': (32, 32, 1, 64, 0, 'mixed'),
    'w1': (1024, 1024, 1, 256, 0, 'mixed'),
    'w8': (1024, 1024, 8, 256, 0, 'mixed'),
    'mixed': (5000, 1000, 1, 64, 16000, 'mixed'),
    'churn': (5000, 1000, 1, 64, 16000, 'mixed'),
    'foreign': (1024, 1024, 1, 64, 12000, 'external-send'),
    'ingress': (1024, 1024, 1, 64, 16000, 'mixed'),
    'slow': (1024, 1024, 8, 4096, 0, 'mixed'),
    'soak': (5000, 1000, 1, 64, 16000, 'mixed'),
}
COUNTERS = ('write_completions', 'write_direct', 'write_tickets', 'write_not_idle', 'write_recheck_miss',
            'write_not_full', 'ingress_passes', 'ingress_empty_polls_skipped', 'ingress_empty_checks_skipped',
            'ingress_admitted', 'ingress_ran', 'external_admitted', 'external_refused', 'external_ran')


class ProcessOutput:
    def __init__(self, process):
        self.process = process
        self.lines = Queue()
        Thread(target=self.read, daemon=True).start()

    def read(self):
        try:
            for raw in self.process.stdout:
                self.lines.put(raw.decode('utf-8', errors='replace').strip())
        finally:
            self.lines.put(None)

    def expect(self, prefix, timeout=12):
        try:
            result = self.lines.get(timeout=timeout)
        except Empty as error:
            raise RuntimeError(f'timed out waiting for {prefix!r}') from error
        if result is None or not result.startswith(prefix):
            raise RuntimeError(f'expected {prefix!r}, got {result!r}, exit={self.process.poll()}')
        return result

    def send(self, value=''):
        self.process.stdin.write(value.encode() + b'\n')
        self.process.stdin.flush()

    def snapshot(self, command):
        self.send(command)
        return list(map(int, self.expect(command + ' ').split()[1:]))


@contextmanager
def launch(command, directory, log):
    with subprocess.Popen(command, cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=log,
                          bufsize=0) as process:
        try:
            yield ProcessOutput(process)
        finally:
            if process.poll() is None:
                process.kill()
            process.wait(timeout=10)


@contextmanager
def reconnects(port, duration_ms, enabled):
    if not enabled:
        yield None
        return
    rate = 100
    stats = dict(offered=duration_ms * rate // 1000, completed=0, errors=0)
    stop = Event()

    def churn():
        start = time.monotonic()
        for i in range(stats['offered']):
            if stop.wait(max(0, start + i / rate - time.monotonic())):
                break
            try:
                with socket.create_connection(('127.0.0.1', int(port)), timeout=0.8) as peer, peer.makefile('rb') as buf:
                    header = buf.read(2)
                    size = int.from_bytes(header, 'little')
                    if len(header) != 2 or size < 3 or size > 256 or len(buf.read(size - 2)) != size - 2:
                        raise OSError('incomplete handshake')
                stats['completed'] += 1
            except OSError:
                stats['errors'] += 1

    worker = Thread(target=churn, daemon=True)
    worker.start()
    try:
        yield stats
    finally:
        stop.set()
        worker.join(timeout=3)
    if worker.is_alive() or stats['completed'] == 0 or stats['errors']:
        raise RuntimeError(f'invalid reconnects: {stats}')


def flags(variant, audit):
    return [
        f'-Drkern.bench.writeCompletionDirect={str("W" in variant).lower()}',
        f'-Drkern.bench.emptyPacketIngress={str("Q" in variant).lower()}',
        f'-Drkern.bench.completionIngressAudit={str(audit).lower()}',
    ]


def rss(pid):
    path = Path(f'/proc/{pid}/status')
    if path.exists():
        return next(int(l.split()[1]) * 1024 for l in path.read_text().splitlines() if l.startswith('VmRSS:'))
    if os.name == 'nt':
        try:
            s = subprocess.run(['powershell.exe', '-NoProfile', '-Command', f'(Get-Process -Id {pid}).WorkingSet64'],
                               capture_output=True, text=True, timeout=6).stdout.strip()
            return int(s) if s.isdigit() else None
        except subprocess.TimeoutExpired:
            return None
    return None


def measure(cp, runtime, args, trial, variant):
    clients, active, window, payload, rate, kind = PROFILES[args.profile]
    base = ['java', '--enable-preview', '-XX:ActiveProcessorCount=2', '-Xms128m', '-Xmx512m', '-cp', cp]
    audited = flags(variant, args.audit)
    stem = f'{args.profile}-{trial}-{variant}'
    server_log = args.output / f'{stem}-server.log'
    client_log = args.output / f'{stem}-client.log'
    server_args = [*base, *audited, f'-Drkern.bench.connectionHeadroom={32 if args.profile == "churn" else 2}',
                   f'-Drkern.bench.packetIngressBatch={8 if args.profile == "ingress" else 0}',
                   f'-Drkern.network.measureWrites={str(args.audit).lower()}', '-Xlog:gc,safepoint:file=gc.log',
                   'GameSendBenchmark', 'server', str(clients), '2', str(payload), kind]
    with server_log.open('w') as err, client_log.open('w') as client_err, launch(server_args, runtime, err) as server:
        port = server.expect('READY ', 35).split()[1]
        client_args = [*base, '-Drkern.bench.holdConnections=true',
                       f'-Drkern.bench.slowPeerMillis={8 if args.profile == "slow" else 0}',
                       'GameSendBenchmark', 'client-rate' if rate else 'client', port, str(clients), str(window),
                       str(payload), str(args.warmup_ms), str(args.measure_ms), str(active),
                       *([str(rate), '1'] if rate else ['0'])]
        with launch(client_args, runtime, client_err) as client:
            client.expect('READY', 48)
            client.send()
            client.expect('MEASURE', args.warmup_ms / 1000 + 12)
            audit_before = server.snapshot('COUNTS') if args.audit else []
            before = server.snapshot('SAMPLE')
            with reconnects(port, args.measure_ms, args.profile == 'churn') as churn:
                client.expect('END', args.measure_ms / 1000 + 12)
                after = server.snapshot('SAMPLE')
            audit_after = server.snapshot('COUNTS') if args.audit else []
            memory = rss(server.process.pid)
            client.send()
            offers = None
            if rate:
                fields = dict(token.split('=', 1) for token in client.expect('RATE_RESULT ', 16).split()[1:])
                offers = {k: float(v) if '.' in v else int(v) for k, v in fields.items()}
                if (offers['io_errors'] or offers['incomplete'] or offers['attempted'] != offers['completed']
                        or offers['responded'] != active or offers['offered'] !=
                        offers['attempted'] + offers['missed_window'] + offers['missed_schedule']):
                    raise RuntimeError(f'invalid offers: {offers}')
            result = client.expect('RESULT ', 20).split()[1:]
            if client.process.wait(timeout=12):
                raise RuntimeError('client failed')
        server.send('STOP')
        drained = server.expect('DRAINED ', 12)
        if 'receive slots=0 send slots=0 shared source slots=0' not in drained or server.process.wait(timeout=12):
            raise RuntimeError(f'server did not drain: {drained}')
    shutil.copyfile(runtime / 'gc.log', args.output / f'{stem}-gc.log')
    provider = next((l.split()[-1] for l in server_log.read_text(errors='replace').splitlines()
                     if l.startswith('SELECTOR_PROVIDER ')), None)
    if not provider or (os.name == 'nt' and 'WEPoll' not in provider):
        raise RuntimeError(f'unexpected Selector provider {provider}')
    responses = int(result[0])
    rps, p50, p95, p99, p999 = map(float, result[1:])
    cpu, alloc, _, _, send_rejects, writes, gathers, segments, *_ = [y - x for x, y in zip(before, after, strict=True)]
    if send_rejects or responses == 0:
        raise RuntimeError('SEND rejected or missing replies')
    counters = dict(zip(COUNTERS, (y - x for x, y in zip(audit_before, audit_after, strict=True)),
                        strict=True)) if args.audit else {}
    return dict(profile=args.profile, variant=variant, trial=trial, provider=provider, clients=clients, active=active,
                window=window, offered_rate=rate, responses=responses, rps=rps, p50_us=p50, p95_us=p95, p99_us=p99,
                p999_us=p999, cpu_us_per_response=cpu / responses / 1000, allocation_bytes_per_response=alloc / responses,
                rss_bytes=memory, writes=writes, gathers=gathers, write_segments=segments, offers=offers, reconnects=churn,
                audit=args.audit, counters=counters, send_rejects=send_rejects, drained=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--profile', choices=PROFILES, default='smoke')
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--deps', type=Path, default=Path(tempfile.gettempdir()) / 'rkern-game-ab-deps')
    parser.add_argument('--classes', type=Path)
    parser.add_argument('--trials', type=int, default=1)
    parser.add_argument('--trial-start', type=int, default=1)
    parser.add_argument('--warmup-ms', type=int, default=5000)
    parser.add_argument('--measure-ms', type=int)
    parser.add_argument('--audit', action='store_true')
    parser.add_argument('--verify-only', action='store_true')
    parser.add_argument('--variants', default='A,W,Q')
    args = parser.parse_args()
    args.measure_ms = args.measure_ms or (60000 if args.profile == 'soak' else 10000)
    variants = args.variants.split(',')
    if not set(variants) <= {'A', 'W', 'Q', 'WQ'} or len(set(variants)) != len(variants):
        parser.error('variants must be unique A, W, Q or WQ entries')
    args.output = args.output.resolve()
    args.output.mkdir(parents=True, exist_ok=True)
    env = {k: v for k, v in vars(args).items() if k not in ('output', 'deps', 'classes')}
    env.update(platform=platform.platform(), logical_cpus=os.cpu_count(), jvm_cpus=2, owners=2,
               java=subprocess.run(['java','-version'], capture_output=True, text=True, check=True).stderr,
               revision=subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=HERE, text=True).strip())
    (args.output / 'environment.json').write_text(json.dumps(env, indent=2) + '\n')
    print('ENV', json.dumps(env), flush=True)
    with tempfile.TemporaryDirectory(prefix='rkern-completion-ab-') as directory:
        root = Path(directory)
        classes = args.classes.resolve() if args.classes else root / 'classes'
        classes.mkdir(exist_ok=True)
        cp = classpath(classes, args.deps.resolve())
        compile_java(cp, classes, args.classes is not None)
        if args.verify_only:
            compiler = [shutil.which('javac')] if shutil.which('javac') else [
                'java', '--module', 'jdk.compiler/com.sun.tools.javac.Main']
            subprocess.run([*compiler, '-source', '21', '-target', '21', '--enable-preview', '-encoding', 'UTF-8',
                            '-cp', cp, '-d', str(classes), *map(str, (HERE / 'SelectorCioIntegrationTest.java',
                                                                    HERE / 'PacketIngressRegression.java'))], check=True)
            for variant in variants:
                java = ['java', '--enable-preview', '-XX:ActiveProcessorCount=2', '-XX:MaxDirectMemorySize=96m',
                        *flags(variant, True), '-cp', cp]
                for fixture in ('SelectorCioIntegrationTest', 'PacketIngressRegression'):
                    with tempfile.TemporaryDirectory(dir=root) as runtime:
                        subprocess.run([*java, '-Drkern.test.listenerRestarts=3', '-Drkern.test.resetReconnects=128',
                                        fixture, variant], cwd=runtime, timeout=120, check=True)
            return 0
        failures = 0
        with (args.output / 'results.jsonl').open('w') as out:
            for trial in range(args.trial_start, args.trial_start + args.trials):
                offset = (trial - 1) % len(variants)
                order = variants[offset:] + variants[:offset]
                for variant in order:
                    with tempfile.TemporaryDirectory(dir=root) as runtime:
                        try:
                            row = measure(cp, Path(runtime), args, trial, variant)
                        except (OSError, RuntimeError, subprocess.SubprocessError) as error:
                            failures += 1
                            row = dict(profile=args.profile, variant=variant, trial=trial, error=str(error))
                            for side in ('client', 'server'):
                                log = args.output / f'{args.profile}-{trial}-{variant}-{side}.log'
                                if log.exists():
                                    print(*log.read_text(errors='replace').splitlines()[-10:], sep='\n', flush=True)
                        line = json.dumps(row, allow_nan=False)
                        out.write(line + '\n')
                        out.flush()
                        print('RESULT', line, flush=True)
        return int(bool(failures))


if __name__ == '__main__':
    raise SystemExit(main())
