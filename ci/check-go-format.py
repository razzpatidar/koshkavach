#!/usr/bin/env python3
"""Fail on gofmt drift in tracked/nonignored Go sources; run at repository root."""
import os
from pathlib import Path
import subprocess
import sys


def main():
    listed = subprocess.run(['git', 'ls-files', '-z', '--cached', '--others',
                             '--exclude-standard', '--', '*.go'],
                            stdout=subprocess.PIPE, check=True)
    paths = sorted({os.fsdecode(raw) for raw in listed.stdout.split(b'\0') if raw})
    paths = [p for p in paths if not {'vendor', 'testdata'} & set(Path(p).parts[:-1])]
    if not paths:
        print('No Go source files selected; check scope.', file=sys.stderr)
        return 1
    failed = False
    for path in paths:
        # Prefix with ./ so paths beginning with '-' cannot be parsed as flags.
        result = subprocess.run(['gofmt', '-l', './' + path], stdout=subprocess.PIPE)
        if result.stdout:
            sys.stdout.buffer.write(result.stdout)
        failed |= bool(result.returncode or result.stdout)
    return int(failed)


if __name__ == '__main__':
    sys.exit(main())
