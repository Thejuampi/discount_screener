"""One offline verdict. The workflow builds into a new directory for this SHA."""
import time
START = time.monotonic()
import hashlib
import json
import os
from pathlib import Path
import signal
import subprocess
import sys

FIXTURE = Path(__file__).with_name("rank.json")
EXPECTED = [(1, "HIGH", 38, "Act", 10, 25, 60), (2, "LOW", 22, "Watch", 15, 20, 25)]
FIELDS = ("rank", "symbol", "composite_score", "decision", "price", "target", "gap_pct")


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def suite(exe, sha256):
    # Reserve 150 ms within 2 s for interpreter entry, cancellation and exit.
    deadline = START + 1.85
    def left():
        remain = deadline - time.monotonic()
        if remain <= 0:
            raise TimeoutError("global CLI deadline")
        return remain

    def invoke(model, *extra):
        left()
        cmd = [exe, "rank-snapshot", FIXTURE, "--model", model,
               "--semantics", "tauri", "--json", *extra]
        child = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                 stdin=subprocess.DEVNULL, start_new_session=os.name == "posix")
        try:
            out, err = child.communicate(timeout=left())
            left()
            return child.returncode, out, err
        finally:
            if child.poll() is None:
                if os.name == "posix":
                    try:
                        os.killpg(child.pid, signal.SIGKILL)
                    except ProcessLookupError:
                        pass
                else:
                    child.kill()  # rank-snapshot is a leaf process
                child.wait(timeout=0.06)

    require(hashlib.sha256(Path(exe).read_bytes()).hexdigest() == sha256, "binary mismatch")
    for args, count in [((), 2), (("--top", "1"), 1)]:
        rc, out, err = invoke("v3", *args)
        require(rc == 0, f"rank failed {rc}: {err[:200]!r}")
        rows = json.loads(out)
        got = [tuple(row[k] for k in FIELDS) for row in rows]
        require(len(got) == count and got == EXPECTED[:count], f"wrong ranking {got!r}")
    rc, out, err = invoke("bad-model")
    require(rc == 1 and not out and b"unknown model 'bad-model'" in err, "invalid model accepted or wrong error")
    left()


def main():
    try:
        if os.name == "posix":
            def expired(*_):
                raise TimeoutError("global deadline")
            signal.signal(signal.SIGALRM, expired)
            signal.setitimer(signal.ITIMER_REAL, max(0.000001, START + 1.88 - time.monotonic()))
        suite(*sys.argv[1:])
    except (TimeoutError, subprocess.TimeoutExpired):
        print("FAIL global CLI deadline", file=sys.stderr)
        return 124
    except Exception as e:
        print("FAIL", e, file=sys.stderr)
        return 1
    finally:
        if os.name == "posix":
            signal.setitimer(signal.ITIMER_REAL, 0)
    print("PASS rank, top, invalid model")
    return 0


if __name__ == "__main__":
    code = main()
    print(f"suite wall={time.monotonic()-START:.6f}s")
    sys.exit(code)
