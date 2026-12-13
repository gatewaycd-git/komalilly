# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Makes sender.apk, a small app that sends files to the app under test (see modules/open_with.py). Only needs a JDK and
the Android SDK (ANDROID_HOME or ANDROID_SDK_ROOT, or where adb is)."""
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE / 'out' / 'sender.apk'


def sdk():
    adb = os.environ.get('ADB') or shutil.which('adb') or ''
    places = [os.environ.get('ANDROID_HOME'), os.environ.get('ANDROID_SDK_ROOT'), adb and Path(adb).resolve().parent.parent]
    found = next((Path(p) for p in places if p and (Path(p) / 'build-tools').is_dir()), None)
    if not found: raise SystemExit('the Android SDK was not found: set ANDROID_HOME')
    return found


def newest(folder): return max(folder.iterdir(), key=lambda p: [int(n) for n in p.name.replace('android-', '').split('.') if n.isdigit()])


def run(*line): subprocess.run([str(x) for x in line], check=True, stdout=subprocess.DEVNULL)


def make():
    tools, platform = newest(sdk() / 'build-tools'), newest(sdk() / 'platforms') / 'android.jar'
    java = lambda jar, *rest: run('java', '-cp', tools / 'lib' / jar, *rest)
    OUT.parent.mkdir(exist_ok=True)
    key = OUT.parent / 'key.jks'    # a throwaway: the app stays on test devices
    if not key.exists():
        run('keytool', '-genkeypair', '-keystore', key, '-storepass', 'sender', '-keypass', 'sender', '-alias', 'sender',
            '-keyalg', 'RSA', '-validity', '10000', '-dname', 'CN=screen driver')
    with tempfile.TemporaryDirectory() as folder:
        work = Path(folder)
        run(shutil.which('aapt2', path=str(tools)) or tools / 'aapt2', 'link', '-o', work / 'bare.apk', '-I', platform, '--manifest', HERE / 'AndroidManifest.xml')
        run('javac', '--release', '11', '-cp', platform, '-d', work / 'classes', *HERE.glob('*.java'))
        java('d8.jar', 'com.android.tools.r8.D8', '--lib', platform, '--min-api', '24', '--output', work, *(work / 'classes').rglob('*.class'))
        with zipfile.ZipFile(work / 'bare.apk', 'a') as apk: apk.write(work / 'classes.dex', 'classes.dex')
        java('apksigner.jar', 'com.android.apksigner.ApkSignerTool', 'sign', '--ks', key, '--ks-pass', 'pass:sender', '--out', OUT, work / 'bare.apk')
    return OUT


if __name__ == '__main__': print(make(), file=sys.stdout)
