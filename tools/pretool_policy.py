#!/usr/bin/env python3
"""Small defense-in-depth tool hook, NOT a security boundary or shell parser."""
import json
import re
import sys


def decision(event):
    name = event.get('tool_name', '')
    ti = event.get('tool_input', {})
    if not isinstance(ti, dict):
        return None
    command = ti.get('command', '')
    if isinstance(command, str) and name in ('Bash', 'PowerShell', 'exec_command'):
        patterns = [
            (r'(?i)\bgit\s+(?:-\S+\s+)*reset\s+--hard\b', 'Hard reset requires explicit human execution'),
            (r'(?i)\bgit\s+push\b[^\n]*\s--force\b', 'Forced push requires explicit human execution'),
            (r'(?i)\brm\s+-[a-zA-Z]*[rf][a-zA-Z]*\s+', 'Recursive forced deletion blocked in agent tools'),
            (r'(?i)\bDROP\s+(?:DATABASE|SCHEMA)\b', 'Database destruction requires explicit human execution'),
            (r'(?i)\bterraform\s+destroy\b', 'Infrastructure destruction requires explicit human execution'),
        ]
        for pat, explanation in patterns:
            if re.search(pat, command):
                return explanation
    target = ti.get('file_path') or ti.get('path')
    if name in ('Write', 'Edit', 'apply_patch') and isinstance(target, str):
        if target.replace('\\\\', '/').endswith('/docs/assurance/ID-SAS-001.md') or target == 'docs/assurance/ID-SAS-001.md':
            return 'Canonical source standard requires separate human-controlled changes'
    return None


def main():
    try:
        data = json.load(sys.stdin)
    except (ValueError, TypeError):
        print('pretool hook input invalid', file=sys.stderr)
        return 2
    reason = decision(data)
    if reason:
        print(json.dumps({'hookSpecificOutput': {'hookEventName':'PreToolUse',
            'permissionDecision':'deny', 'permissionDecisionReason':reason}}))
    return 0

if __name__ == '__main__':
    sys.exit(main())
