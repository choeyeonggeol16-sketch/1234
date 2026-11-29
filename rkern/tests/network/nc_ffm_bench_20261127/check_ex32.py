"""Run simultaneous client cohorts and stop the Ex32 server with live sockets."""
import re
from pathlib import Path
from tempfile import TemporaryDirectory

from run_bench import HERE, Process


def main():
    java = ["java", "--enable-preview", "--enable-native-access=ALL-UNNAMED",
            "-XX:ActiveProcessorCount=2", "-cp", str(HERE / "classes")]
    with TemporaryDirectory() as directory:
        server_log = Path(directory) / "server.log"
        client_log = Path(directory) / "client.log"
        server = Process([*java, "WinIocpEx32Core", "258", "64", "2"], server_log)
        client = None
        try:
            ready = server.line(15).split()
            assert len(ready) == 2 and ready[0] == "READY", ready
            client = Process([*java, "CoreFrameCheck", ready[1], "--concurrent"], client_log)
            assert client.line(90) == "LIVE 64"
            server.proc.stdin.write("STOP\n")
            server.proc.stdin.flush()
            result = server.line(25)
            assert result == "CLOSED accepted=576 closed=576 frames=8256", result
            assert server.proc.wait(timeout=5) == 0
            client.proc.stdin.write("\n")
            client.proc.stdin.flush()
            client_result = client.line(10)
            assert client_result.startswith("PASS "), client_result
            assert client.proc.wait(timeout=5) == 0
            workers = re.findall(r"WinIOCP-Completion-(\d+) read=(\d+) write=(\d+) batches=(\d+)"
                                 r" multiEntryBatches=(\d+) maxBatch=(\d+)", server_log.read_text(encoding="utf-8"))
            assert {row[0] for row in workers} == {"0", "1"}, workers
            assert all(int(row[1]) > 0 and int(row[2]) > 0 and 1 <= int(row[5]) <= 32 for row in workers), workers
            assert any(int(row[4]) > 0 for row in workers), workers
        finally:
            if client is not None:
                client.close()
                print(client_log.read_text(encoding="utf-8"))
            server.close()
            print(server_log.read_text(encoding="utf-8"))


if __name__ == "__main__":
    main()
