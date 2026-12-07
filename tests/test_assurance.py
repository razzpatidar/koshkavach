# traces: OPS-BUILD-001
"""Black-box regression tests for generated harness, including fail-closed behavior."""
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

BASE = Path(__file__).resolve().parents[1]


class HarnessTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        for folder in ('assurance', 'tools', 'docs/assurance/project'):
            shutil.copytree(BASE / folder, self.root / folder)
        (self.root / 'src/main').mkdir(parents=True)
        (self.root / 'tests').mkdir()
        shutil.copyfile(BASE / '.gitignore', self.root / '.gitignore')

    def cli(self, *args):
        return subprocess.run([sys.executable, 'tools/assurance.py', *args], cwd=self.root,
                              text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)

    def put(self, name, value):
        path = self.root / 'assurance' / name
        path.write_text(json.dumps(value, indent=2) + '\n')

    def setup_critical(self):
        cfg = json.loads((self.root / 'assurance/config.json').read_text())
        cfg['project'] = 'TestHarness'
        cfg['release_owner'] = 'Testing Human'
        cfg['modules'] = [{'id': 'CORE', 'level': 'ID-AL1', 'paths': ['src/main/**'],
                           'integration_required': True, 'security_sensitive': True,
                           'mutation_sensitive': True, 'branch_coverage_min': 90}]
        cfg['checks'] = {key:[sys.executable, '-c', 'print("CHECK_PASSED")'] for key in cfg['checks']}
        cfg['build_artifacts'] = ['build/app.bin']
        cfg['checks']['build'] = [sys.executable, '-c',
            'from pathlib import Path; p=Path("build/app.bin"); p.parent.mkdir(exist_ok=True); p.write_bytes(b"verified fixture")']
        self.put('config.json',cfg)
        (self.root / 'src/main/core.py').write_text('def accept(): return True\n')
        (self.root / 'tests/test_core.py').write_text('# traces: REQ-CORE-001\n')
        self.put('requirements.json',{'requirements':[{'id':'REQ-CORE-001','module':'CORE',
                       'owner':'Test owner','shall':'The system shall accept the authorized operation.'}]})
        self.put('traceability.json',{'traceability':[{'requirement':'REQ-CORE-001',
            'implementation':['src/main/core.py'], 'tests':['tests/test_core.py'],
            'evidence':['run:unit', 'run:integration'], 'status':'verified'}]})
        subprocess.run(['git','init','-q'], cwd=self.root, check=True)
        subprocess.run(['git','-c','user.name=Test','-c','user.email=test@example.invalid',
                        'add','.'],cwd=self.root,check=True)
        subprocess.run(['git','-c','user.name=Test','-c','user.email=test@example.invalid',
                        'commit','-qm','test'],cwd=self.root,check=True)

    def test_unconfigured_fails_closed(self):
        # This fixture must remain unconfigured even after the real project is configured.
        self.put('config.json', {'schema': 1, 'project': 'UNCONFIGURED', 'modules': [], 'checks': {}})
        self.put('requirements.json', {'requirements': []})
        self.put('traceability.json', {'traceability': []})
        result=self.cli('check','--stage','dev')
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn('GATE=BLOCKED', result.stdout)

    def test_critical_requires_actual_run(self):
        self.setup_critical()
        result=self.cli('check','--stage','pr')
        self.assertNotEqual(result.returncode,0, result.stdout)
        self.assertIn('RUN_MISSING',result.stdout)
        result=self.cli('run')
        self.assertEqual(result.returncode,0,result.stdout)
        manifest=next((self.root/'artifacts/assurance-runs').rglob('run.json'))
        result=self.cli('check','--stage','pr','--run',manifest.relative_to(self.root).as_posix())
        self.assertEqual(result.returncode,0,result.stdout)
        self.assertIn('GATE=READY',result.stdout)

    def test_release_requires_real_human_review_and_docs(self):
        self.setup_critical()
        self.cli('run')
        run=next((self.root/'artifacts/assurance-runs').rglob('run.json'))
        result=self.cli('check','--stage','release','--run',run.relative_to(self.root).as_posix())
        self.assertNotEqual(result.returncode,0)
        self.assertIn('APPROVAL_MISSING',result.stdout)
        self.assertIn('DOC_DRAFT',result.stdout)

    def test_changed_code_invalidates_recorded_verification(self):
        self.setup_critical()
        self.assertEqual(self.cli('run').returncode, 0)
        manifest=next((self.root/'artifacts/assurance-runs').rglob('run.json'))
        (self.root / 'src/main/core.py').write_text('def accept(): return False\n')
        result=self.cli('check','--stage','pr','--run',manifest.relative_to(self.root).as_posix())
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('RUN_STALE', result.stdout)

    def test_release_can_be_ready_after_human_attestation(self):
        self.setup_critical()
        cfg=json.loads((self.root/'assurance/config.json').read_text())
        cfg.update(runtime_version='CPython 3.11', dependency_lock_hash='N/A: pure standard library',
                   migration_version='N/A: no database', configuration_version='config-v1')
        self.put('config.json',cfg)
        for item in (self.root/'docs/assurance/project').glob('*.md'):
            item.write_text(item.read_text().replace('Status: Draft','Status: Reviewed'))
        subprocess.run(['git','add','.'],cwd=self.root,check=True)
        subprocess.run(['git','-c','user.name=Test','-c','user.email=test@example.invalid',
                        'commit','-qm','review inputs'],cwd=self.root,check=True)
        fingerprint=self.cli('fingerprint').stdout.strip().split('=',1)[1]
        kinds=['code-review','release-approval','security-review','coverage-review','transaction-review']
        self.put('approvals.json',{'approvals':[{'module':'CORE','type':kind,
            'reviewer':'Synthetic human test fixture','approved_at':'2026-10-16T12:00:00Z',
            'human':True,'reference':'TEST ONLY / fixture',
            'reviewed_scope_sha256':fingerprint} for kind in kinds]})
        subprocess.run(['git','add','.'],cwd=self.root,check=True)
        subprocess.run(['git','-c','user.name=Test','-c','user.email=test@example.invalid',
                        'commit','-qm','synthetic attestations'],cwd=self.root,check=True)
        self.assertEqual(self.cli('run').returncode,0)
        run=next((self.root/'artifacts/assurance-runs').rglob('run.json'))
        result=self.cli('check','--stage','release','--run',run.relative_to(self.root).as_posix())
        self.assertEqual(result.returncode,0,result.stdout)
        self.assertIn('GATE=READY',result.stdout)
        release=self.cli('release','--artifact','build/app.bin','--version','1.0.0',
                         '--run',run.relative_to(self.root).as_posix())
        self.assertEqual(release.returncode,0,release.stdout)
        self.assertIn('GATE=READY',release.stdout)

    def test_build_inputs_invalidate_run(self):
        self.setup_critical()
        (self.root/'build.gradle').write_text('plugins { id "java" }\n')
        subprocess.run(['git','add','.'],cwd=self.root,check=True)
        subprocess.run(['git','-c','user.name=Test','-c','user.email=test@example.invalid',
                        'commit','-qm','add build descriptor'],cwd=self.root,check=True)
        self.assertEqual(self.cli('run').returncode,0)
        manifest=next((self.root/'artifacts/assurance-runs').rglob('run.json'))
        (self.root/'build.gradle').write_text('plugins { id "java-library" }\n')
        result=self.cli('check','--stage','pr','--run',manifest.relative_to(self.root).as_posix())
        self.assertNotEqual(result.returncode,0,result.stdout)
        self.assertIn('RUN_STALE',result.stdout)

    def test_modified_run_log_blocks_gate(self):
        self.setup_critical()
        self.assertEqual(self.cli('run').returncode,0)
        manifest=next((self.root/'artifacts/assurance-runs').rglob('run.json'))
        run=json.loads(manifest.read_text())
        (self.root/run['results']['unit']['log']).write_text('forged log\n')
        result=self.cli('check','--stage','pr','--run',manifest.relative_to(self.root).as_posix())
        self.assertNotEqual(result.returncode,0,result.stdout)
        self.assertIn('RUN_LOG_INTEGRITY',result.stdout)

    def test_modified_build_output_blocks_gate(self):
        self.setup_critical()
        self.assertEqual(self.cli('run').returncode,0)
        manifest=next((self.root/'artifacts/assurance-runs').rglob('run.json'))
        (self.root/'build/app.bin').write_bytes(b'injected binary')
        result=self.cli('check','--stage','pr','--run',manifest.relative_to(self.root).as_posix())
        self.assertNotEqual(result.returncode,0,result.stdout)
        self.assertIn('BUILD_ARTIFACT_CHANGED',result.stdout)

    def test_non_rebuilt_artifact_fails_closed(self):
        self.setup_critical()
        (self.root/'build').mkdir()
        (self.root/'build/app.bin').write_bytes(b'old binary')
        cfg=json.loads((self.root/'assurance/config.json').read_text())
        cfg['checks']['build']=[sys.executable,'-c','print("no artifact produced")']
        self.put('config.json',cfg)
        result=self.cli('run')
        self.assertNotEqual(result.returncode,0,result.stdout)
        self.assertIn('NOT_REFRESHED',result.stdout)

    def test_unlisted_release_artifact_blocks_release(self):
        self.setup_critical()
        self.assertEqual(self.cli('run').returncode,0)
        manifest=next((self.root/'artifacts/assurance-runs').rglob('run.json'))
        (self.root/'unlisted.bin').write_bytes(b'unverified')
        result=self.cli('release','--artifact','unlisted.bin','--version','2.0.0',
                        '--run',manifest.relative_to(self.root).as_posix())
        self.assertNotEqual(result.returncode,0,result.stdout)
        self.assertIn('ARTIFACT_NOT_DECLARED',result.stdout)

    def test_language_inputs_invalidate_run(self):
        self.setup_critical()
        cfg = json.loads((self.root / 'assurance/config.json').read_text())
        cfg['modules'][0]['paths'].append('build.gradle.kts')
        self.put('config.json', cfg)
        paths = [
            'build.gradle.kts', 'gradle/verification-metadata.xml',
            'nested/.cargo/config.toml', 'rust-toolchain.toml', 'Cargo.lock',
            'cmake/toolchain.cmake', '.clang-tidy', 'vcpkg.json',
            'go.work.sum', '.golangci.yml', 'config/detekt/custom.yml',
            'docs/assurance/languages/kotlin.md', 'ci/check-go-format.py',
            'tests/unmapped-fixture.json', 'src/main/settings.yaml',
        ]
        for rel in paths:
            p = self.root / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text('original fixture\n')
        subprocess.run(['git', 'add', '.'], cwd=self.root, check=True)
        subprocess.run(['git', '-c', 'user.name=Test', '-c', 'user.email=test@example.invalid',
                        'commit', '-qm', 'language inputs'], cwd=self.root, check=True)
        self.assertEqual(self.cli('run').returncode, 0)
        manifest = next((self.root / 'artifacts/assurance-runs').rglob('run.json'))
        original = json.loads(manifest.read_text())['scope_sha256']
        for rel in paths:
            with self.subTest(path=rel):
                p = self.root / rel
                p.write_text('changed fixture\n')
                self.assertNotEqual(self.cli('fingerprint').stdout.strip(), 'REVIEWED_SCOPE_SHA256=' + original)
                report = self.cli('check', '--stage', 'pr', '--run', manifest.relative_to(self.root).as_posix())
                self.assertIn('Code/requirement/test/doc scope changed since run', report.stdout)
                p.write_text('original fixture\n')
        self.assertEqual(self.cli('check', '--stage', 'pr', '--run', manifest.relative_to(self.root).as_posix()).returncode, 0)

    def test_language_source_ownership(self):
        self.setup_critical()
        names = ['Core.java', 'Core.kt', 'build.kts', 'core.cpp', 'core.cxx',
                 'core.hxx', 'core.ipp', 'core.cppm', 'core.rs', 'core.go']
        for name in names:
            (self.root / name).write_text('fixture\n')
        report = self.cli('check', '--stage', 'pr')
        for name in names:
            with self.subTest(path=name):
                self.assertIn('UNCLASSIFIED_SOURCE', report.stdout)
                self.assertIn(name, report.stdout)
        cfg = json.loads((self.root / 'assurance/config.json').read_text())
        cfg['modules'][0]['paths'].extend(names)
        self.put('config.json', cfg)
        report = self.cli('check', '--stage', 'dev')
        self.assertNotIn('UNCLASSIFIED_SOURCE', report.stdout)

    def test_language_examples_remain_unconfigured(self):
        baseline = json.loads((BASE / 'assurance/config.json').read_text())
        for name in ('java', 'kotlin', 'cpp', 'rust', 'go'):
            with self.subTest(language=name):
                cfg = json.loads((BASE / 'assurance/examples' / (name + '.json')).read_text())
                self.assertEqual(cfg['schema'], baseline['schema'])
                self.assertEqual(set(cfg['checks']), set(baseline['checks']))
                self.assertEqual(cfg['project'], 'UNCONFIGURED')
                for argv in cfg['checks'].values():
                    self.assertIsInstance(argv, list)
                    self.assertTrue(all(isinstance(arg, str) and arg for arg in argv))
                self.put('config.json', cfg)
                self.assertIn('GATE=BLOCKED', self.cli('check', '--stage', 'dev').stdout)
        go = json.loads((BASE / 'assurance/examples/go.json').read_text())
        self.assertEqual(go['checks']['coverage'], [])

    def test_language_skill_is_mirrored(self):
        rel = 'skills/assurance-language-review/SKILL.md'
        self.assertEqual((BASE / '.agents' / rel).read_bytes(), (BASE / '.claude' / rel).read_bytes())

    @unittest.skipUnless(shutil.which('gofmt'), 'gofmt unavailable')
    def test_go_format_helper_fails_on_drift(self):
        self.setup_critical()
        helper = BASE / 'ci/check-go-format.py'
        def check():
            return subprocess.run([sys.executable, str(helper)], cwd=self.root,
                                  stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        self.assertNotEqual(check().returncode, 0, 'No Go files must not pass')
        p = self.root / 'main.go'
        p.write_text('package main\nfunc main(){}\n')
        self.assertNotEqual(check().returncode, 0)
        subprocess.run(['gofmt', '-w', str(p)], check=True)
        self.assertEqual(check().returncode, 0)
        p.write_text('package main\nfunc broken(\n')
        self.assertNotEqual(check().returncode, 0)

    def test_hook_rejects_destructive_and_allows_build(self):
        hook=self.root/'tools/pretool_policy.py'
        for cmd, denied in [('git reset --hard HEAD',True),('rm -rf /tmp/foo',True),
                            ('python3 -m unittest',False)]:
            r=subprocess.run([sys.executable,str(hook)], input=json.dumps({
                'tool_name':'Bash','tool_input':{'command':cmd}}),text=True,
                stdout=subprocess.PIPE,stderr=subprocess.PIPE)
            self.assertEqual(r.returncode,0,r.stderr)
            self.assertEqual(bool(r.stdout.strip()),denied,cmd)


if __name__=='__main__':
    unittest.main()
