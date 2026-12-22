# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""All self-tests, side by side: python selftest/run_all.py [WORD...] (only tests with a WORD in
their name). Whole runs (classes named Runs) get a program each, the others one per file. Says how many ran against
how many there are: none is left out quietly. SELFTEST_JOBS: how many at once (12)."""
import os, re, subprocess, sys, time, unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
HOME = Path(__file__).resolve().parent.parent
sys.stdout.reconfigure(encoding="utf8"); os.chdir(HOME); sys.path.insert(0, str(HOME)); sys.dont_write_bytecode = True
env = {**{k: v for k, v in os.environ.items() if not k.startswith('SCREEN_DRIVER_')}, 'PYTHONDONTWRITEBYTECODE': '1', 'PYTHONIOENCODING': 'utf8'}
def flat(s):
    for t in s: yield from flat(t) if isinstance(t, unittest.TestSuite) else [t]
ids = []
for f in sorted((HOME / 'selftest').glob('test_*.py')): ids += [t.id() for t in flat(unittest.defaultTestLoader.loadTestsFromName(f'selftest.{f.stem}'))]
ids = sorted({i for i in ids if not sys.argv[1:] or any(w in i for w in sys.argv[1:])})
groups = {}
for i in ids: groups.setdefault(i if '.Runs.' in i or 'pretend' in i else i.split('.')[1], []).append(i)
def run(item):
    began = time.time()
    try: d = subprocess.run([sys.executable, '-m', 'unittest', *item[1]], env=env, capture_output=True, text=True, encoding='utf8', errors='replace', timeout=400, stdin=subprocess.DEVNULL)
    except subprocess.TimeoutExpired: return item[0], 1, 0, 0, 400, 'not done after 400 s'
    out = d.stdout + d.stderr
    ran = re.search(r'^Ran (\d+) test', out, re.M); skipped = re.search(r'skipped=(\d+)', out)
    return item[0], d.returncode, int(ran[1]) if ran else 0, int(skipped[1]) if skipped else 0, time.time() - began, out
began, bad, ran, skipped = time.time(), 0, 0, 0
with ThreadPoolExecutor(int(os.environ.get('SELFTEST_JOBS', 12))) as pool:
    # one looks whether anything in the driver's folder changes: by itself, before the others keep their notes there
    alone = [run((g, groups.pop(g))) for g in ['test_watch_out'] if g in groups]
    # whole runs first: they take longest
    for name, code, n, s, took, out in [*alone, *pool.map(run, sorted(groups.items(), key=lambda g: '.Runs.' not in g[0]))]:
        ran += n; skipped += s
        if code: bad += 1; print(f'\n##### {name} ({took:.0f} s)\n{out[-3000:]}')
print(f'{"OK" if not bad and ran == len(ids) else "NOT OK"}: ran {ran} of {len(ids)}, skipped {skipped}, {bad} groups failed, {time.time() - began:.0f} s')
sys.exit(bool(bad or ran != len(ids)))
