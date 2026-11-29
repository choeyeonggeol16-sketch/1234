#!/usr/bin/env python3
"""Run the real game listener and cipher client in separate JDK 21 processes."""
import argparse
import csv
import json
import os
import platform
from pathlib import Path
from queue import Empty, Queue
import re
import shutil
import subprocess
import tempfile
import threading
import time
import urllib.request

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
DEPS = (
    'com/zaxxer/HikariCP/5.1.0', 'org/slf4j/slf4j-api/2.0.13',
    'org/jctools/jctools-core/4.0.5', 'javolution/javolution/5.5.1',
    'net/sf/trove4j/trove4j/3.0.3', 'org/agrona/agrona/1.23.1',
    'it/unimi/dsi/fastutil/8.5.15', 'javax/xml/bind/jaxb-api/2.3.1',
    'javax/activation/javax.activation-api/1.2.0', 'com/github/ben-manes/caffeine/caffeine/3.1.8',
)
MODES = dict(off=(False, False), commit=(True, False), append=(False, True), both=(True, True))
WORK = dict(single=(1, 1, 2, 32, 'ordinary'), burst=(16, 16, 2, 256, 'mixed'),
            spread=(128, 1, 2, 64, 'bytes'), large=(16, 8, 2, 4096, 'ordinary'),
            gather=(16, 32, 2, 4096, 'ordinary'),
            cache64=(16, 16, 2, 64, 'cached'), cache256=(16, 16, 2, 256, 'cached'),
            load1024=(1024, 8, 2, 256, 'mixed'), mix5000=(5000, 1, 2, 64, 'mixed'))
FIELDS = ('workload', 'trial', 'mode', 'clients', 'active_clients', 'pace_ms', 'window', 'owners', 'payload', 'kind',
          'requests', 'requests_per_s', 'p50_us', 'p95_us', 'p99_us', 'p999_us', 'server_cpu_ns_per_op',
          'server_alloc_bytes_per_op', 'commit_hits', 'byte_append_hits', 'send_rejections',
          'raw_writes', 'raw_gather_writes', 'raw_write_segments',
          'direct_packet_tails', 'adjacent_copied_bytes', 'compacted_copied_bytes', 'write_burst_copied_bytes', 'variant')
RESOURCES = ('elapsed_ms', 'phase', 'sockets', 'leases', 'direct_bytes', 'direct_cap_bytes',
             'borrows', 'returns', 'heap_used_bytes', 'rss_kib', 'peak_rss_kib', 'file_descriptors')


def classpath(classes, deps):
    deps.mkdir(parents=True, exist_ok=True)
    jars = []
    for coordinate in DEPS:
        _, artifact, version = coordinate.rsplit('/', 2)
        name = f'{artifact}-{version}.jar'
        path = deps / name
        if not path.exists():
            url = f'https://repo.maven.apache.org/maven2/{coordinate}/{name}'
            with urllib.request.urlopen(url, timeout=20) as stream:
                path.write_bytes(stream.read())
        jars.append(str(path))
    return os.pathsep.join((str(classes), *jars, str(ROOT / 'src')))


def compile_java(cp, classes, reuse, source_root=ROOT, *, bounded_replies=False):
    compiler = [shutil.which('javac')] if shutil.which('javac') else [
        'java', '--module', 'jdk.compiler/com.sun.tools.javac.Main']
    with tempfile.TemporaryDirectory(prefix='rkern-bench-fixtures-') as temp:
        benchmark = HERE / 'GameSendBenchmark.java'
        # The same benchmark must also compile against historical pre-rename revisions.
        packet_map = 'l1j/server/server/model/network/packet/UserPacketCallbackMap'
        has_new_map = ((source_root / 'src' / (packet_map + '.java')).exists() if not reuse
                       else (classes / (packet_map + '.class')).exists())
        if not has_new_map:
            legacy = Path(temp) / benchmark.name
            legacy.write_text(benchmark.read_text(encoding='utf-8')
                              .replace('UserPacketCallbackMap', 'CPacketHandler')
                              .replace('gPacketTableFromClient', 'HANDLERS'), encoding='utf-8')
            benchmark = legacy
        fixtures = [(HERE.parent / 'jproring_selector_transport_20261120/SelectorTransportTest.java'), benchmark]
        if bounded_replies:
            fixtures.append(HERE / 'BoundedGameReply.java')
        sources = fixtures if reuse else [*sorted((source_root / 'src').rglob('*.java')), *fixtures]
        arguments = Path(temp) / 'sources.txt'
        arguments.write_text(''.join(f'"{path.as_posix()}"\n' for path in sources), encoding='utf-8')
        subprocess.run([*compiler, '-encoding', 'UTF-8', '-source', '21', '-target', '21', '--enable-preview',
                        '-cp', cp, '-d', str(classes), '@' + str(arguments)], check=True)


class ProcessOutput:
    def __init__(self, process):
        self.process = process
        self.lines = Queue()
        self.reader = threading.Thread(target=self.read_lines, daemon=True)
        self.reader.start()

    def read_lines(self):
        try:
            for raw in self.process.stdout:
                self.lines.put(raw.decode('utf-8', errors='replace').strip())
        finally:
            self.lines.put('')

    def read(self, timeout):
        try:
            return self.lines.get(timeout=timeout)
        except Empty:
            return None

    def expect(self, prefix, timeout=15):
        return self.require(prefix, self.read(timeout))

    def require(self, prefix, result):
        if result is None or not result.startswith(prefix):
            raise RuntimeError(f'expected {prefix!r}, received {result!r}, status {self.process.poll()}')
        return result


def send(process, command):
    process.stdin.write(command.encode() + b'\n')
    process.stdin.flush()


def sample_resources(server, server_output, writer, started, phase):
    send(server, 'POOL')
    pool = list(map(int, server_output.expect('POOL ').split()[1:]))
    proc = Path('/proc') / str(server.pid)
    rss, descriptors = {}, 'NA'
    if (proc / 'status').is_file():
        with (proc / 'status').open(encoding='ascii') as status:
            rss = {field.split(':', 1)[0]: int(field.split()[1]) for field in status
                   if field.startswith(('VmRSS:', 'VmHWM:'))}
        descriptors = len(os.listdir(proc / 'fd'))
    writer.writerow([round((time.monotonic() - started) * 1000), phase, *pool,
                     rss.get('VmRSS', 'NA'), rss.get('VmHWM', 'NA'), descriptors])
    return pool


def wait_for_end(client_output, server, server_output, writer, started, measure_ms, clients):
    if writer is None:
        return client_output.expect('END', measure_ms / 1000 + 10)
    deadline = time.monotonic() + measure_ms / 1000 + 10
    while True:
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            raise RuntimeError('measurement did not end')
        result = client_output.read(min(2, remaining))
        if result is not None:
            return client_output.require('END', result)
        sockets, *_ = sample_resources(server, server_output, writer, started, 'steady')
        if sockets != clients:
            raise RuntimeError(f'expected {clients} live sockets, sampled {sockets}')


def measure(cp, location, args, trial, load, mode, logs, *, iocp=False, single_dequeue=False, shared_iocp=False,
            packet_worker_mode=None, profile_stages=False, coalesce_turn_write=False, variant='current'):
    clients, window, owners, payload, kind = WORK[load]
    if args.compare_selector_owners:
        owners = 4 if variant == 'selector-4-owners' else 2
    active = clients // 5 if load == 'mix5000' else clients
    pace_ms = 40 if load == 'mix5000' and not args.fixed_rate else 0
    commit, append = MODES[mode]
    vm = ['java', '--enable-preview', '-Xms128m', '-Xmx512m']
    base = [*vm, '-XX:ActiveProcessorCount=2', '-cp', cp]
    server_name = f'{load}-{trial}-{mode}'
    server_flags = [f'-Drkern.network.javaDirectPacketCommit={str(commit).lower()}',
                    f'-Drkern.network.javaDirectByteAppend={str(append).lower()}',
                    f'-Drkern.network.sharedPacketWorkers={str(bool(packet_worker_mode)).lower()}']
    if packet_worker_mode is not None:
        server_flags.append('-Drkern.bench.packetWorkerStats=true')
    if profile_stages:
        server_flags.append('-Drkern.bench.selectorStages=true')
        if args.audit_selector_waits:
            server_flags.append('-Drkern.bench.selectorWaitAudit=true')
        if args.profile_selector_owners:
            server_flags.append('-Drkern.bench.selectorOwnerReadTimings=true')
    if coalesce_turn_write:
        server_flags.append('-Drkern.bench.selectorCoalesceTurnWrite=true')
    if variant == 'selector-read-first':
        server_flags.append('-Drkern.bench.selectorReadFirst=true')
    if args.compare_bounded_replies:
        server_flags.append('-Drkern.bench.selectorWriteCalls=true')
        if variant == 'selector-bounded-reply':
            server_flags.append('-Drkern.bench.boundedReply=true')
    measure_stages = profile_stages or args.compare_bounded_replies
    if iocp:
        server_flags.extend(('--enable-native-access=ALL-UNNAMED', '-Drkern.network.ffmIocp=true'))
    if single_dequeue:
        server_flags.append('-Drkern.network.ffmIocpSingle=true')
    if shared_iocp:
        server_flags.append('-Drkern.network.ffmIocpShared=true')
    if args.jfr:
        server_flags.append('-Xlog:jfr+startup=off')
        server_flags.append(f'-XX:StartFlightRecording=filename={logs / (server_name + ".jfr")},settings=profile,dumponexit=true')
    if args.profile_writes:
        server_flags.append('-Drkern.network.measureWrites=true')
    server_cpus = 4 if args.compare_selector_owners else 2
    server_base = [*vm, f'-XX:ActiveProcessorCount={server_cpus}', '-cp', cp]
    server_command = [*server_base, '-Xlog:gc,safepoint:file=server-gc.log',
                      *server_flags, 'GameSendBenchmark', 'server', str(clients), str(owners), str(payload), kind]
    with tempfile.TemporaryDirectory(dir=location) as runtime, \
            (logs / (server_name + '-server.log')).open('w') as server_log, \
            (logs / (server_name + '-client.log')).open('w') as client_log, \
            (logs / (server_name + '-resources.csv')).open('w', newline='') as resources_file, \
            subprocess.Popen(server_command, cwd=runtime, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                             stderr=server_log, bufsize=0) as server:
        server_output = ProcessOutput(server)
        try:
            started = time.monotonic()
            resources = csv.writer(resources_file, lineterminator='\n') if args.sample_resources else None
            if resources is not None:
                resources.writerow(RESOURCES)
            port = server_output.expect('READY ').split()[1]
            if resources is not None:
                sample_resources(server, server_output, resources, started, 'idle')
            client_command = [*base, '-Drkern.bench.holdConnections=true', 'GameSendBenchmark', 'client', port,
                              str(clients), str(window),
                              str(payload), str(args.warmup_ms), str(args.measure_ms), str(active), str(pace_ms)]
            if args.fixed_rate:
                client_command = [*base, 'GameSendBenchmark', 'client-rate', port, str(clients), str(window),
                                  str(payload), str(args.warmup_ms), str(args.measure_ms), str(active),
                                  str(args.fixed_rate), str(args.fixed_burst)]
            with subprocess.Popen(client_command, cwd=runtime, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                  stderr=client_log, bufsize=0) as client:
                client_output = ProcessOutput(client)
                try:
                    try:
                        client_output.expect('READY', 3 if clients <= 16 else 40)
                    except RuntimeError:
                        send(server, 'DIAG')
                        print(server_name, server_output.expect('DIAG ', 2), flush=True)
                        raise
                    if resources is not None:
                        sockets, *_ = sample_resources(server, server_output, resources, started, 'connected')
                        if sockets != clients:
                            raise RuntimeError(f'expected {clients} live sockets, sampled {sockets}')
                    send(client, '')
                    client_output.expect('MEASURE', args.warmup_ms / 1000 + 10)
                    send(server, 'SAMPLE_BEGIN' if measure_stages else 'SAMPLE')
                    before = list(map(int, server_output.expect('SAMPLE ').split()[1:]))
                    wait_for_end(client_output, server, server_output, resources, started, args.measure_ms, clients)
                    send(server, 'SAMPLE_END' if measure_stages else 'SAMPLE')
                    after = list(map(int, server_output.expect('SAMPLE ').split()[1:]))
                    if resources is not None:
                        sockets, *_ = sample_resources(server, server_output, resources, started, 'end')
                        if sockets != clients:
                            raise RuntimeError(f'expected {clients} live sockets at measurement end, sampled {sockets}')
                    send(client, '')
                    if args.fixed_rate:
                        line = client_output.expect('RATE_RESULT ', 12)
                        counts = dict(pair.split('=', 1) for pair in line.split()[1:])
                        if (int(counts['io_errors']) or int(counts['incomplete'])
                                or int(counts['offered']) != sum(int(counts[name]) for name in
                                                                ('attempted', 'missed_window', 'missed_schedule'))):
                            raise RuntimeError(f'invalid fixed-rate results: {line}')
                        print(server_name, variant, line, flush=True)
                    metrics = client_output.expect('RESULT ').split()[1:]
                    if client.wait(timeout=5) != 0:
                        raise RuntimeError('client failed')
                finally:
                    if client.poll() is None:
                        client.kill()
            if resources is not None:
                deadline = time.monotonic() + 5
                while True:
                    pool = sample_resources(server, server_output, resources, started, 'drained')
                    if pool[0] == pool[1] == 0 and (pool[4] == pool[5] == -1 or pool[4] >= 0 and pool[4] == pool[5]):
                        break
                    if time.monotonic() >= deadline:
                        raise RuntimeError('pool or connections retained after clients closed')
                    time.sleep(.05)
            send(server, 'STOP')
            print(server_name, server_output.expect('DRAINED '), flush=True)
            if server.wait(timeout=8) != 0:
                raise RuntimeError('server shutdown failed')
            if iocp or packet_worker_mode is not None or measure_stages:
                log = (logs / (server_name + '-server.log')).read_text(errors='replace')
            if profile_stages:
                stage_rows = re.findall(r'^SELECTOR_STAGE (\w+) ((?:\d+ ){5}\d+)$', log, re.MULTILINE)
                expected_stages = {'READ_READY_WAIT', 'PACKET_HANDLER', 'WRITE_ARMED_WAIT'}
                if len(stage_rows) != len(expected_stages) or {stage for stage, _ in stage_rows} != expected_stages:
                    raise RuntimeError(f'missing Selector stage timings: {stage_rows}')
                for stage, fields in stage_rows:
                    count, *times = map(int, fields.split())
                    if count == 0 or times != sorted(times):
                        raise RuntimeError(f'invalid Selector stage timings: {stage} {fields}')
                    suffix = (variant,) if args.profile_read_first or args.profile_selector_owners else ()
                    print(server_name, 'SELECTOR_STAGE', stage, fields, *suffix, flush=True)
                if args.profile_read_first:
                    group = re.search(r'^SELECTOR_READ_GROUPS (\d+) (\d+) (\d+)$', log, re.MULTILINE)
                    if not group:
                        raise RuntimeError('missing Selector read-group counts')
                    groups, reads, writes = map(int, group.groups())
                    if not groups <= reads <= groups * 4 or writes > reads:
                        raise RuntimeError(f'invalid Selector read-group counts: {group.group(0)}')
                    if (variant == 'selector-read-first') != (groups > 0 and writes > 0):
                        raise RuntimeError(f'unexpected Selector read-group counts for {variant}: {group.group(0)}')
                    print(server_name, variant, group.group(0), flush=True)
                if args.audit_selector_waits:
                    waits = [tuple(map(int, row.split())) for row in
                             re.findall(r'^SELECTOR_READ_WAIT ((?:\d+ ){11}\d+)$', log, re.MULTILINE)]
                    expected_bands = {(owner, lower) for owner in range(owners)
                                      for lower in (0, 25_000, 250_000, 5_000_000)}
                    ready_count = int(dict(stage_rows)['READ_READY_WAIT'].split()[0])
                    if (len(waits) != len(expected_bands) or {row[:2] for row in waits} != expected_bands
                            or sum(row[2] for row in waits) != ready_count
                            or any(row[3] != sum(row[4:8]) or row[2] < row[8] for row in waits)):
                        raise RuntimeError(f'invalid Selector owner read-wait audit: {waits}')
                    for row in waits:
                        print(server_name, 'SELECTOR_READ_WAIT', *row, flush=True)
                if args.profile_selector_owners:
                    rows = re.findall(r'^SELECTOR_OWNER_READ (CIOThread-\d+) ((?:\d+ ){3}\d+)$',
                                      log, re.MULTILINE)
                    ready_count = int(dict(stage_rows)['READ_READY_WAIT'].split()[0])
                    if len(rows) != owners or len(dict(rows)) != owners:
                        raise RuntimeError(f'wrong number of sampled Selector owners: {rows}')
                    if sum(int(fields.split()[0]) for _, fields in rows) != ready_count:
                        raise RuntimeError(f'owner sample counts do not match the read histogram: {rows}')
                    for name, fields in sorted(rows):
                        count, *times = map(int, fields.split())
                        if count == 0 or times != sorted(times):
                            raise RuntimeError(f'invalid Selector owner timing: {name} {fields}')
                        print(server_name, variant, 'SELECTOR_OWNER_READ', name, fields, flush=True)
            if args.compare_bounded_replies:
                counts = re.search(r'^SELECTOR_SEND_COUNTS (\d+) (\d+) (\d+) (\d+) (\d+)$', log, re.MULTILINE)
                if not counts:
                    raise RuntimeError('missing Selector send counts')
                writes, gathers, zeros, outgoing, tails = map(int, counts.groups())
                if writes <= zeros or writes < gathers or outgoing == 0:
                    raise RuntimeError(f'invalid Selector send counts: {counts.group(0)}')
                print(server_name, variant, counts.group(0), flush=True)
            if iocp:
                api = 'GetQueuedCompletionStatus' if single_dequeue else 'GetQueuedCompletionStatusEx'
                port_mode = 'shared IOCP' if shared_iocp else 'IOCP'
                if f'Windows FFM {port_mode} active on {owners} CIO owners ({api})' not in log:
                    raise RuntimeError(f'the actual listener did not start on {port_mode} with {api}')
                ports = sorted(tuple(map(int, row)) for row in re.findall(
                    rf'FFM IOCP {api} worker=(\d+) calls=(\d+) operationCalls=(\d+) packets=(\d+) forwarded=(\d+)',
                    log))
                if ([index for index, *_ in ports] != list(range(owners))
                        or any(not 0 < op_calls <= calls or not op_calls <= packets or not 0 <= forwarded <= packets
                               for _, calls, op_calls, packets, forwarded in ports)):
                    raise RuntimeError(f'invalid IOCP port counters for {api}: {ports}')
                if single_dequeue and any(op_calls != packets for _, _, op_calls, packets, _ in ports):
                    raise RuntimeError(f'more than one native completion returned by {api}: {ports}')
                if shared_iocp != any(forwarded for _, _, _, _, forwarded in ports):
                    raise RuntimeError(f'unexpected cross-owner completion count for {port_mode}: {ports}')
                print(server_name, port_mode, api, 'workers (id, calls, operation calls, packets, forwarded)',
                      ports, flush=True)
            if packet_worker_mode is not None:
                workers = sorted((name, [int(count) for count in counts.split(',')])
                                 for name, counts in re.findall(r'RKern packet worker=(\S+) shardCalls=\[([\d, ]+)\]', log))
                prefix = 'CIO-PacketWorker-' if packet_worker_mode else 'CIOThread-'
                if (len(workers) != owners
                        or any(not name.startswith(prefix) or len(counts) != owners or not sum(counts)
                               for name, counts in workers)
                        or any(not any(counts[shard] for _, counts in workers) for shard in range(owners))):
                    raise RuntimeError(f'wrong physical packet workers or live logical shards: {workers}')
                spans_shards = any(sum(count > 0 for count in counts) > 1 for _, counts in workers)
                if packet_worker_mode != spans_shards:
                    raise RuntimeError(f'unexpected packet-worker sharing: {workers}')
                print(server_name, f'PACKET_WORKERS shared={str(packet_worker_mode).lower()}', workers, flush=True)
            cpu, allocation, committed, appended, rejects, *writes = (second - first for first, second in zip(before, after))
            samples = int(metrics[0])
            return [load, trial, mode, clients, active, pace_ms, window, owners, payload, kind, *metrics,
                    round(cpu / samples, 2), round(allocation / samples, 2) if before[1] >= 0 else 'NA',
                    committed, appended, rejects, *writes]
        except (OSError, RuntimeError, subprocess.SubprocessError):
            if server.poll() is None:
                try:
                    send(server, 'DIAG')
                    print(server_name, server_output.expect('DIAG ', 2), flush=True)
                except (OSError, RuntimeError):
                    pass
            raise
        finally:
            if server.poll() is None:
                server.kill()
                server.wait()
            gc_log = Path(runtime) / 'server-gc.log'
            if gc_log.is_file():
                shutil.copyfile(gc_log, logs / (server_name + '-gc.log'))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--baseline-root', type=Path, help='compile a second checkout for paired comparisons')
    comparison = parser.add_mutually_exclusive_group()
    comparison.add_argument('--compare-iocp', action='store_true',
                            help='run the current classes on Selector and FFM IOCP Ex32')
    comparison.add_argument('--compare-iocp-api', action='store_true',
                            help='compare Selector and fixed-owner FFM IOCP with single/batched dequeue')
    comparison.add_argument('--compare-iocp-all', action='store_true',
                            help='compare Selector, fixed GQCS, fixed Ex32 and shared Ex32')
    comparison.add_argument('--compare-shared-iocp-game', action='store_true',
                            help='compare shared Ex32 with fixed or shared game packet workers')
    comparison.add_argument('--compare-shared-iocp-controls', action='store_true',
                            help='compare both shared Ex32 game-worker modes with Selector and fixed GQCS')
    comparison.add_argument('--compare-selector-stages', action='store_true',
                            help='run paired Selector trials with stage sampling off and on')
    comparison.add_argument('--compare-selector-turn-write', action='store_true',
                            help='compare the Selector with and without same-turn write scheduling')
    comparison.add_argument('--compare-selector-read-first', action='store_true',
                            help='compare immediate writes and short read-first groups')
    comparison.add_argument('--compare-bounded-replies', action='store_true',
                            help='compare identical replies with and without a direct-tail size bound')
    comparison.add_argument('--compare-selector-owners', action='store_true',
                            help='compare two and four Selector owners on the same four-CPU JVM')
    parser.add_argument('--classes', type=Path, help='reuse a previously compiled full source tree')
    parser.add_argument('--deps', type=Path, default=Path(tempfile.gettempdir()) / 'rkern-game-ab-deps')
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--workload', action='append', choices=WORK)
    parser.add_argument('--mode', action='append', choices=MODES)
    parser.add_argument('--trials', type=int, default=5)
    parser.add_argument('--trial-start', type=int, default=1, help='first trial number for a runner block')
    parser.add_argument('--warmup-ms', type=int, default=30000)
    parser.add_argument('--measure-ms', type=int, default=30000)
    parser.add_argument('--jfr', action='store_true')
    parser.add_argument('--profile-writes', action='store_true')
    parser.add_argument('--sample-resources', action='store_true')
    parser.add_argument('--audit-selector-waits', action='store_true',
                        help='attribute sampled read waits to Selector owner phases')
    parser.add_argument('--profile-read-first', action='store_true',
                        help='sample both read-first comparison variants')
    parser.add_argument('--profile-selector-owners', action='store_true',
                        help='sample the read-ready waits of each Selector owner')
    parser.add_argument('--fixed-rate', type=int, default=0, help='schedule this many requests per second')
    parser.add_argument('--fixed-burst', type=int, default=1, help='frames per scheduled client write')
    args = parser.parse_args()
    if min(args.trials, args.trial_start, args.warmup_ms, args.measure_ms) < 1:
        parser.error('counts and intervals must be positive')
    game_worker_comparison = args.compare_shared_iocp_game or args.compare_shared_iocp_controls
    iocp_comparison = args.compare_iocp or args.compare_iocp_api or args.compare_iocp_all or game_worker_comparison
    if iocp_comparison and (os.name != 'nt' or args.baseline_root):
        parser.error('an IOCP comparison requires Windows and a single source revision')
    if (args.compare_selector_stages or args.compare_selector_turn_write or args.compare_selector_read_first
            or args.compare_bounded_replies or args.compare_selector_owners) and args.baseline_root:
        parser.error('the Selector experiment compares a single source revision')
    if args.audit_selector_waits and not args.compare_selector_stages:
        parser.error('--audit-selector-waits requires --compare-selector-stages')
    if args.profile_read_first and not args.compare_selector_read_first:
        parser.error('--profile-read-first requires --compare-selector-read-first')
    if args.profile_selector_owners and not args.compare_selector_owners:
        parser.error('--profile-selector-owners requires --compare-selector-owners')
    if args.compare_selector_owners and (os.cpu_count() or 0) < 4:
        parser.error('the Selector owner comparison requires at least four CPUs')
    if args.fixed_rate and not (args.compare_selector_turn_write or args.compare_selector_read_first
                                or args.compare_bounded_replies or args.compare_selector_owners):
        parser.error('--fixed-rate requires a Selector A/B comparison')
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    logs = output / 'logs'
    logs.mkdir(exist_ok=True)
    workloads = args.workload or ['single', 'burst']
    if (args.fixed_rate < 0 or args.fixed_burst < 1
            or args.fixed_rate and (args.fixed_rate % args.fixed_burst
                                    or any(args.fixed_burst > WORK[load][1] for load in workloads))):
        parser.error('fixed burst must divide the rate and fit every requested workload window')
    quota = Path('/sys/fs/cgroup/cpu.max')
    environment = dict(revision=subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True, cwd=HERE).strip(),
                       kernel=platform.release(), logical_cpus=os.cpu_count(),
                       affinity=sorted(os.sched_getaffinity(0)) if hasattr(os, 'sched_getaffinity') else None,
                       jdk=subprocess.run(['java', '-version'], text=True, capture_output=True).stderr.splitlines()[0],
                       workloads=workloads, trials=args.trials, trial_start=args.trial_start, warmup_ms=args.warmup_ms,
                       measure_ms=args.measure_ms, jfr=args.jfr, write_profile=args.profile_writes,
                       fixed_rate=args.fixed_rate, fixed_burst=args.fixed_burst,
                       server_jvm_cpus=4 if args.compare_selector_owners else 2, client_jvm_cpus=2,
                       resource_samples=args.sample_resources,
                       cpu_quota=quota.read_text().strip() if quota.exists() else None)
    failures = []
    with tempfile.TemporaryDirectory(prefix='rkern-game-ab-') as temporary:
        work = Path(temporary)
        classes = args.classes.resolve() if args.classes else work / 'classes'
        classes.mkdir(exist_ok=True)
        cp = classpath(classes, args.deps.resolve())
        compile_java(cp, classes, args.classes, bounded_replies=args.compare_bounded_replies)
        socket_class = classes / 'l1j/server/server/model/network/core/connection/CUserSocket.class'
        server_class = (classes / 'l1j/server/Server.class').read_bytes()
        if args.profile_writes and b'networkWriteSnapshot' not in server_class:
            parser.error('--profile-writes requires network write diagnostics in the server classes')
        if args.sample_resources and b'networkPoolSnapshot' not in server_class:
            parser.error('--sample-resources requires network pool diagnostics in the server classes')
        candidates_available = b'rkern.network.javaDirectPacketCommit' in socket_class.read_bytes()
        targets = {'current': cp}
        if args.compare_iocp:
            targets = {'selector': cp, 'ffm-iocp': cp}
        if args.compare_iocp_api or args.compare_iocp_all:
            targets = {'selector': cp, 'ffm-iocp-gqcs': cp, 'ffm-iocp': cp}
        if args.compare_iocp_all:
            targets['ffm-iocp-shared'] = cp
        if game_worker_comparison:
            targets = {'ffm-iocp-shared': cp, 'ffm-iocp-shared-game': cp}
        if args.compare_shared_iocp_controls:
            targets = {'selector': cp, 'ffm-iocp-gqcs': cp, **targets}
        if args.compare_selector_stages:
            targets = {'selector': cp, 'selector-stages': cp}
        if args.compare_selector_turn_write:
            targets = {'selector': cp, 'selector-turn-write': cp}
        if args.compare_selector_read_first:
            targets = {'selector': cp, 'selector-read-first': cp}
        if args.compare_bounded_replies:
            targets = {'selector': cp, 'selector-bounded-reply': cp}
        if args.compare_selector_owners:
            targets = {'selector-2-owners': cp, 'selector-4-owners': cp}
        if args.baseline_root:
            baseline_root = args.baseline_root.resolve()
            baseline_classes = work / 'baseline'
            baseline_classes.mkdir()
            baseline_cp = classpath(baseline_classes, args.deps.resolve())
            compile_java(baseline_cp, baseline_classes, False, baseline_root / 'rkern')
            targets['baseline'] = baseline_cp
            environment['baseline_revision'] = subprocess.check_output(
                ['git', 'rev-parse', 'HEAD'], text=True, cwd=baseline_root).strip()
        modes = args.mode or (list(MODES) if candidates_available else ['off'])
        if not candidates_available and any(mode != 'off' for mode in modes):
            parser.error('candidate modes are available at benchmark baseline 02b0d4e')
        environment.update(modes=modes, variants=list(targets), candidates_available=candidates_available)
        (output / 'environment.json').write_text(json.dumps(environment, indent=2) + '\n')
        with (output / 'results.csv').open('w', newline='') as file:
            writer = csv.writer(file, lineterminator="\n")
            writer.writerow(FIELDS)
            for load in workloads:
                cases = [(variant, mode) for variant in targets for mode in modes]
                for i in range(args.trial_start - 1, args.trial_start - 1 + args.trials):
                    offset = i % len(cases)
                    for variant, mode in cases[offset:] + cases[:offset]:
                        trial_logs = logs / variant
                        trial_logs.mkdir(exist_ok=True)
                        try:
                            row = measure(targets[variant], work, args, i + 1, load, mode, trial_logs,
                                          iocp=variant.startswith('ffm-iocp'),
                                          single_dequeue=variant == 'ffm-iocp-gqcs',
                                          shared_iocp=variant.startswith('ffm-iocp-shared'),
                                          packet_worker_mode=(variant == 'ffm-iocp-shared-game')
                                          if game_worker_comparison or args.compare_selector_owners else None,
                                          profile_stages=(variant == 'selector-stages' or args.profile_read_first
                                                          or args.profile_selector_owners),
                                          coalesce_turn_write=variant == 'selector-turn-write', variant=variant)
                        except (OSError, RuntimeError, subprocess.SubprocessError) as error:
                            failures.append(dict(workload=load, trial=i + 1, mode=mode, variant=variant, error=str(error)))
                            print('FAILED', variant, load, i + 1, mode, error, flush=True)
                        else:
                            writer.writerow([*row, variant])
                            file.flush()
                            print('PASS', variant, *row, flush=True)
    (output / 'failures.json').write_text(json.dumps(failures, indent=2) + '\n')
    return bool(failures)


if __name__ == '__main__':
    raise SystemExit(main())
