#!/usr/bin/env python3
"""Real project checks used by assurance/config.json; no shell expansion or ignored failures."""
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]

def run(*args):
    print('+ ' + ' '.join(args), flush=True)
    subprocess.run(args, cwd=ROOT, check=True)

def gradle(*tasks):
    # Keep the deployed target at JDK 25. Gradle also locates a configured JDK 25 toolchain.
    run('bash', './gradlew', *tasks, '--console=plain')

def main():
    action = sys.argv[1]
    if action == 'build':
        gradle('assuranceBundle', '--rerun-tasks')
    elif action == 'format':
        # Repository baseline has no ktlint configuration; enforce whitespace, not invented style rules.
        run('git', 'diff', '--check')
        files = [p for base in ('core/src', 'app/src', 'tools', 'tests')
                 for p in (ROOT / base).rglob('*') if p.suffix in ('.kt', '.js', '.cjs', '.py')]
        problems = []
        for path in files:
            text = path.read_text()
            if text and not text.endswith('\n'):
                problems.append(f'{path.relative_to(ROOT)}: missing final newline')
            for number, line in enumerate(text.splitlines(), 1):
                if line.rstrip() != line:
                    problems.append(f'{path.relative_to(ROOT)}:{number}: trailing whitespace')
        if problems:
            raise SystemExit('\n'.join(problems))
        if not files:
            raise SystemExit('No source files selected')
        print(f'Whitespace checked in {len(files)} source files; ktlint style rules are not configured.')
    elif action == 'static':
        gradle(':core:compileKotlin', ':app:compileKotlin')
        run('node', '--check', 'app/src/main/resources/web/app.js')
        run(sys.executable, '-m', 'compileall', '-q', 'tools', 'tests')
        print('Compiler warnings and JS/Python syntax checked; no Detekt/security scanner configured.')
    elif action == 'unit':
        gradle(':core:test', ':app:test')
        run('node', '--test', 'app/src/test/js/dashboard.test.cjs')
        run(sys.executable, '-m', 'unittest', 'discover', '-s', 'tests', '-v')
    elif action == 'integration':
        gradle(':app:test', '--tests', '*ApiTest', '--rerun-tasks')
        gradle(':app:localstackTest')
    elif action == 'fault':
        gradle(':app:faultTest')
    elif action == 'coverage':
        gradle(':core:test', ':app:test', ':core:jacocoTestReport', ':app:jacocoTestReport')
        print('JaCoCo branch reports generated. No branch threshold is established; human coverage review remains required.')
    else:
        raise SystemExit(f'Unknown check: {action}')

if __name__ == '__main__':
    main()
