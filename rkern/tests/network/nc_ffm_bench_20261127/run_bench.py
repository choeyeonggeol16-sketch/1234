"""Run a paired Java Selector / FFM shared-worker request/response benchmark."""
import argparse
import csv
import json
import os
import platform
from pathlib import Path
from queue import Empty, Queue
import subprocess
import threading
import time

HERE = Path(__file__).resolve().parent
METRICS = ("samples", "measured_clients", "requests_per_s", "per_client_per_s", "p50_us",
           "p95_us", "p99_us", "p999_us", "max_us", "cpu_ns_per_request")
CPU_METRICS = ("cpu_wall_ms", "server_cpu_ms", "driver_cpu_ms", "server_cpu_cores", "driver_cpu_cores",
               "host_logical_cpus")
FIELDS = ["connections", "window", "rep", "attempt", "implementation", "order", "status", "paired",
          *METRICS, *CPU_METRICS, "accepted", "closed", "frames", "error"]


class Process:
    def __init__(self, command, path):
        self.log = path.open("w", encoding="utf-8")
        self.proc = subprocess.Popen(command, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                     stderr=self.log, text=True, encoding="utf-8", errors="replace")
        self.lines = Queue()
        def read_lines():
            for line in self.proc.stdout:
                self.lines.put(line.rstrip())
            self.lines.put(None)
        self.reader = threading.Thread(target=read_lines, daemon=True)
        self.reader.start()

    def line(self, timeout):
        try:
            line = self.lines.get(timeout=timeout)
        except Empty as exc:
            raise TimeoutError("process output timed out") from exc
        if line is None:
            raise RuntimeError(f"process closed its output, exit={self.proc.poll()}; see process log")
        self.log.write(line + "\n")
        self.log.flush()
        return line

    def close(self):
        try:
            if self.proc.poll() is None:
                self.proc.kill()
            self.proc.wait(timeout=8)
            self.reader.join(timeout=2)
        finally:
            self.log.close()


def record_cpu(row, parts, measure_ms, samples, required):
    if len(parts) != 4 or parts[0] != "CPU":
        raise ValueError(f"invalid CPU result: {parts}")
    wall, server, driver = map(int, parts[1:])
    if server < 0 or driver < 0:
        if required:
            raise ValueError("server or driver process did not expose CPU time")
        return
    wall_ms = wall / 1e6
    if samples < 1 or wall <= 0 or abs(wall_ms - measure_ms) > max(100, measure_ms * 0.05):
        raise ValueError(f"misaligned CPU sample: {wall_ms:.3f}ms for {measure_ms}ms and {samples} replies")
    row.update(cpu_wall_ms=f"{wall_ms:.3f}", server_cpu_ms=f"{server / 1e6:.3f}",
               driver_cpu_ms=f"{driver / 1e6:.3f}", server_cpu_cores=f"{server / wall:.4f}",
               driver_cpu_cores=f"{driver / wall:.4f}", host_logical_cpus=os.cpu_count(),
               cpu_ns_per_request=f"{server / samples:.3f}")


def run_case(a, row):
    name = row["implementation"]
    n = row["connections"]
    path = a.output / f"{n}-{row['rep']}-{row['attempt']}-{row['order']}-{name}"
    cmd = [a.java, "--enable-preview", "--enable-native-access=ALL-UNNAMED", "-Xms96m", "-Xmx384m",
           "-XX:ActiveProcessorCount=2", "-cp", str(a.classes)]
    server = Process([*cmd, name, "258", str(n), "2"], path.with_suffix(".server.log"))
    client = None
    try:
        ready = server.line(20).split()
        if len(ready) != 2 or ready[0] != "READY" or not 0 < int(ready[1]) <= 65535:
            raise ValueError(f"invalid readiness {ready}")
        # The driver accepts the historical ticks/s argument on every platform.
        ticks = os.sysconf("SC_CLK_TCK") if hasattr(os,"sysconf") else 100
        client = Process([*cmd, "TransportDriver", ready[1], str(n), str(a.warmup), str(a.measure),
                          "256", str(a.window), str(server.proc.pid), str(ticks)], path.with_suffix(".client.log"))
        marker = client.line(60 + a.warmup / 1000)
        if marker != f"MEASURING {n}":
            raise ValueError(f"invalid measurement start {marker}")
        result = client.line(40 + a.measure / 1000).split()
        if len(result) != 1 + len(METRICS) or result[0] != "RESULT":
            raise ValueError(f"invalid result {result}")
        row.update(dict(zip(METRICS, result[1:])))
        record_cpu(row, client.line(5).split(), a.measure, int(row["samples"]), a.require_cpu)
        if client.proc.wait(timeout=10):
            raise RuntimeError("client failed, see log")
        if int(row["measured_clients"]) != n or int(row["samples"]) <= 0:
            raise ValueError(f"only {row['measured_clients']}/{n} peers completed "
                             f"{row['samples']} measured replies")
        server.proc.stdin.write("STOP\n")
        server.proc.stdin.flush()
        report = server.line(20).split()
        if report[0] != "CLOSED" or server.proc.wait(timeout=10):
            raise RuntimeError("unclean shutdown")
        counters = dict(v.split("=",1) for v in report[1:] if "=" in v)
        for key in ("accepted", "closed", "frames"):
            row[key] = int(counters[key])
        if row["accepted"] != n or row["closed"] != n or row["frames"] < int(row["samples"]):
            raise ValueError(f"connection or frame accounting {counters}")
        row["status"] = "ok"
    except (OSError, ValueError, KeyError, RuntimeError, TimeoutError, subprocess.SubprocessError) as exc:
        row["status"], row["error"] = "failed", str(exc)
    finally:
        if client is not None:
            client.close()
        server.close()


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--output", type=Path, required=True)
    ap.add_argument("--classes", type=Path, default=HERE / "classes")
    ap.add_argument("--java", default="java")
    ap.add_argument("--connections", nargs="+", type=int, default=[1024, 5000])
    ap.add_argument("--reps", type=int, default=3)
    ap.add_argument("--warmup", type=int, default=3500)
    ap.add_argument("--measure", type=int, default=5500)
    ap.add_argument("--window", type=int, choices=range(1, 33), default=8)
    ap.add_argument("--require-cpu", action="store_true")
    ap.add_argument("--backends", nargs="+",
                    choices=["SelectorCore","SharedSelectorCore","WinIocpCore","WinIocpEx32Core","NcFfmCore"])
    ap.add_argument("--shared-selector", action="store_true",
                    help="compare the shared-worker Selector fixture with the native FFM fixture")
    a = ap.parse_args()
    windows = platform.system() == "Windows"
    native = "WinIocpCore" if windows else "NcFfmCore"
    selector = "SharedSelectorCore" if a.shared_selector else "SelectorCore"
    implementations = a.backends or [selector, native]
    a.output.mkdir(parents=True, exist_ok=False)
    details = dict(platform=platform.platform(), cpu=platform.machine(), host_logical_cpus=os.cpu_count(),
                   shared_workers=2, window=a.window,
                   bytes=258, warmup_ms=a.warmup, measure_ms=a.measure, repetitions=a.reps,
                   reference="Open_LU4_L2OFF abbb2e5f",
                   selector_revision=os.getenv("RKERN_SELECTOR_REVISION", "d6edf7a6"),
                   implementations=implementations, jdk=subprocess.run([a.java,"-version"],capture_output=True,text=True).stderr.strip())
    quota = Path("/sys/fs/cgroup/cpu.max")
    if quota.is_file():
        details["cpu_quota"] = quota.read_text().strip()
    (a.output / "environment.json").write_text(json.dumps(details, indent=2),encoding="utf-8")
    any_incomplete = False
    with (a.output / "results.csv").open("w",newline="",encoding="utf-8") as out:
        writer = csv.DictWriter(out, FIELDS)
        writer.writeheader()
        for rep in range(1, a.reps+1):
            sizes = list(enumerate(a.connections))
            if rep % 2 == 0:
                sizes.reverse()
            for index, n in sizes:
                for attempt in (1,2):
                    pending = []
                    first = (rep + index + attempt - 2) % len(implementations)
                    names = implementations[first:] + implementations[:first]
                    for order, name in enumerate(names,1):
                        row = dict(rep=rep, attempt=attempt, order=order, connections=n, window=a.window,
                                   implementation=name)
                        run_case(a,row)
                        pending.append(row)
                        if row["status"] == "ok":
                            print(f"{n} {rep} {attempt} {name} ok rps={row['requests_per_s']} "
                                  f"p99_us={row['p99_us']} cpu_ns_per_request={row['cpu_ns_per_request']} "
                                  f"server_cpu_cores={row.get('server_cpu_cores', 'NA')} "
                                  f"driver_cpu_cores={row.get('driver_cpu_cores', 'NA')} "
                                  f"logical_cpus={row.get('host_logical_cpus', 'NA')}", flush=True)
                        else:
                            print(n, rep, attempt, name, row["status"], row["error"], flush=True)
                    good = all(r["status"]=="ok" for r in pending)
                    for r in pending:
                        writer.writerow(dict(r,paired=int(good)))
                    out.flush()
                    if good:
                        break
                else:
                    any_incomplete = True
    if any_incomplete:
        raise SystemExit("Incomplete pairs; see results and logs")


if __name__ == "__main__":
    main()
