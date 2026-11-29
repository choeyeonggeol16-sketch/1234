"""Paired open-loop tests complementing the closed-loop saturation measurements."""
import argparse
import csv
import platform
from run_bench import CPU_METRICS, HERE, Process, record_cpu
from pathlib import Path

METRICS = ("requests", "active_clients", "completed_rps", "schedule_p99_us", "rtt_p99_us", "sender_lag_p99_us",
           "valid_completed", "completed_in_window", "dropped", "peak_pending", "peak_waiting",
           "pending_at_end", "unscheduled_at_end", "drain_ms", "drained_rps")
FIELDS = ["rep", "attempt", "order", "backend", "generator", "clients", "rate", "warmup_ms", "measure_ms",
          "status", "paired", *METRICS, "cpu_ns_per_request", *CPU_METRICS, "accepted", "closed", "frames", "error"]


def trial(args, row):
    backend = row["backend"]
    clients = row["clients"]
    label = args.output / f"{row['rep']}-{row['attempt']}-{row['order']}-{backend}"
    command = ["java", "--enable-preview", "--enable-native-access=ALL-UNNAMED",
               "-Xms96m", "-Xmx384m", "-XX:ActiveProcessorCount=2", "-cp", str(HERE / "classes")]
    server = Process([*command, backend, "258", str(clients), "2"], label.with_suffix(".server.log"))
    driver = None
    try:
        ready = server.line(20).split()
        if len(ready) != 2 or ready[0] != "READY":
            raise ValueError(f"no server port: {ready}")
        driver_command = [*command, row["generator"], ready[1], str(clients), str(row["warmup_ms"]),
                          str(row["measure_ms"]), str(row["rate"])]
        if args.cpu:
            driver_command.append(str(server.proc.pid))
        driver = Process(driver_command, label.with_suffix(".client.log"))
        result = driver.line(120).split()
        if not result or result[0] != "RESULT" or len(result) != len(METRICS)+1 or driver.proc.wait(timeout=10):
            raise ValueError(f"invalid driver result {result}")
        row.update(zip(METRICS, result[1:1+len(METRICS)]))
        expected = row["rate"] * row["measure_ms"] // 1000
        if int(row["requests"]) != expected or int(row["active_clients"]) != clients:
            raise ValueError(f"measured {row['requests']}/{expected} requests for {row['active_clients']}/{clients} clients")
        if int(row["valid_completed"]) != expected or int(row["dropped"]) != 0:
            raise ValueError("scheduled requests were lost or not fully validated")
        if args.cpu:
            completed = int(row["completed_in_window"])
            if completed * 100 < expected * 99:
                raise ValueError(f"only {completed}/{expected} replies completed within the CPU measurement")
            record_cpu(row, driver.line(5).split(), row["measure_ms"], completed, required=True)
        server.proc.stdin.write("STOP\n")
        server.proc.stdin.flush()
        reply = server.line(25).split()
        if reply[0] != "CLOSED" or server.proc.wait(timeout=10):
            raise ValueError("unclean server shutdown")
        counters = dict(item.split("=",1) for item in reply[1:] if "=" in item)
        for k in ("accepted","closed","frames"):
            row[k] = int(counters[k])
        if row["accepted"] != clients or row["closed"] != clients or row["frames"] < expected:
            raise ValueError(f"resource or frame accounting {counters}")
        row["status"] = "ok"
    except Exception as err:
        row["status"], row["error"] = "failed", str(err)
    finally:
        if driver is not None:
            driver.close()
        server.close()


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--output",required=True,type=Path)
    ap.add_argument("--rate",type=int,default=80000)
    ap.add_argument("--clients",type=int,default=5000)
    ap.add_argument("--reps",type=int,default=3)
    ap.add_argument("--cpu",action="store_true",help="require aligned server and driver CPU measurements")
    ap.add_argument("--driver",choices=["PacedDriver","BatchedPacedDriver"],default="PacedDriver")
    ap.add_argument("--backends",nargs="+",
                    choices=["SelectorCore","SharedSelectorCore","WinIocpCore","WinIocpEx32Core","NcFfmCore"])
    args=ap.parse_args()
    if args.rate <= 0 or args.rate % 16 != 0:
        ap.error("rate must be positive and divisible by 16")
    if args.clients < 1 or args.reps < 1:
        ap.error("clients and reps must be positive")

    args.output.mkdir(exist_ok=False,parents=True)
    native = "WinIocpCore" if platform.system() == "Windows" else "NcFfmCore"
    implementations = args.backends or ["SharedSelectorCore",native]
    with (args.output / "results.csv").open("w",newline="",encoding="utf-8") as stream:
        writer=csv.DictWriter(stream, FIELDS)
        writer.writeheader()
        for rep in range(1,args.reps+1):
            for attempt in (1,2):
                pair=[]
                first = (rep + attempt - 2) % len(implementations)
                backends = implementations[first:] + implementations[:first]
                for order,backend in enumerate(backends,1):
                    row=dict(rep=rep,attempt=attempt,order=order,backend=backend,clients=args.clients,
                             generator=args.driver,rate=args.rate,warmup_ms=2500,measure_ms=5000)
                    trial(args,row)
                    pair.append(row)
                    if row["status"] == "ok":
                        print(f"{rep} {attempt} {backend} ok completed_rps={row['completed_rps']} "
                              f"rtt_p99_us={row['rtt_p99_us']} schedule_p99_us={row['schedule_p99_us']} "
                              f"cpu_ns_per_request={row.get('cpu_ns_per_request', 'NA')} "
                              f"server_cpu_cores={row.get('server_cpu_cores', 'NA')} "
                              f"driver_cpu_cores={row.get('driver_cpu_cores', 'NA')} "
                              f"logical_cpus={row.get('host_logical_cpus', 'NA')} dropped={row['dropped']}",
                              flush=True)
                    else:
                        print(rep,attempt,backend,row["status"],row["error"],flush=True)
                good=all(r["status"]=="ok" for r in pair)
                for row in pair:
                    writer.writerow(dict(row,paired=int(good)))
                stream.flush()
                if good:
                    break
            else:
                raise SystemExit("failed paced pair; see client/server logs")
if __name__ == "__main__":
    main()
