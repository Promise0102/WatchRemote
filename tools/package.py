"""Build and reopen the Android watch, universal, and source archives. No machine secrets."""
from hashlib import sha256
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile
from xml.etree import ElementTree
import re

root = Path(__file__).resolve().parents[1]
apk = root / 'APK'
delivery = root / '交付'
release = re.search(r"versionName '([0-9.]+)'", (root/'app.gradle').read_text(encoding='utf-8')).group(1)
delivery.mkdir(exist_ok=True)

def digest(path):
    return sha256(path.read_bytes()).hexdigest()

def pack(name, members, prefix):
    path = delivery / name
    members = sorted(set(members))
    with ZipFile(path, 'w', compression=ZIP_DEFLATED, compresslevel=7) as archive:
        for source, dest in members:
            source = source.resolve()
            assert source.is_relative_to(root), source
            assert source.suffix.lower() not in ('.p12', '.jks', '.keystore', '.dpapi', '.secret'), source
            assert not set(('.gradle','.work','build','.git','.idea','local.properties')).intersection(dest.parts)
            assert source.stat().st_size > 0, source
            archive.write(source, (Path(prefix)/dest).as_posix())
    with ZipFile(path) as archive:
        assert archive.testzip() is None
        assert len(archive.namelist()) == len(members)
        for source,dest in members:
            assert sha256(archive.read((Path(prefix)/dest).as_posix())).hexdigest() == digest(source)
    print(path.name, len(members), 'files', path.stat().st_size, 'bytes', digest(path))
    return path

checks = (apk/'SHA256.txt').read_text(encoding='utf-8-sig').splitlines()
assert len(checks)==3
binaries=[]
for line in checks:
    sig,name=line.split('  ')
    assert Path(name).name==name and name.endswith(f'-v{release}.apk')
    assert digest(apk/name)==sig
    binaries.append(name)

results = [('phone','debug'),('watch','wearDebug'),('watch','classicDebug')]
for mod,variant in results:
    title='test'+variant[0].upper()+variant[1:]+'UnitTest'
    tests=list((root/mod/'build'/'test-results'/title).glob('TEST-*.xml'))
    assert tests, title
    count=0
    for t in tests:
        report=ElementTree.parse(t).getroot()
        assert all(int(report.attrib.get(k,0))==0 for k in ('errors','failures','skipped')),t
        count+=int(report.attrib['tests'])
    assert count>0
    assert 'No issues found.' in (root/mod/'build'/'reports'/f'lint-results-{variant}.txt').read_text(encoding='utf-8')
    print(mod,variant,count,'passed, lint clean')

install_files=binaries+['SHA256.txt','CERTIFICATE-SHA256.txt','安装说明.md','先读我.txt','第三方许可.txt','Install.cmd','Install.ps1']
install=[(apk/path,Path(path)) for path in install_files]
install_zip=pack(f'轻拨-v{release}-安装包.zip',install,f'轻拨-v{release}')

android_watch_checks=root/'.work'/'android_watch-pack'/'SHA256.txt'
android_watch_checks.parent.mkdir(parents=True,exist_ok=True)
lines=[line for line in checks if '-WearOS-' not in line]
assert len(lines)==2
android_watch_checks.write_text('\n'.join(lines)+'\n',encoding='utf-8')
android_watch=[(source,dest) for source,dest in install if '-WearOS-' not in dest.name and dest.name!='SHA256.txt']
android_watch.append((android_watch_checks,Path('SHA256.txt')))
android_watch_zip=pack(f'轻拨-v{release}-全安卓双端.zip',android_watch,f'轻拨-v{release}-全安卓双端')

fixed=['LICENSE','.gitattributes','.gitignore','README.md','安装说明.md','第三方许可.txt','app.gradle','build.gradle','build.ps1','gradle.properties','settings.gradle',
       'gradlew','gradlew.bat','proguard-rules.pro','phone/build.gradle','watch/build.gradle']
files=[root/k for k in fixed]
if (root/'验证记录.md').is_file():
    files.append(root/'验证记录.md')
for folder in ('docs','gradle/wrapper','phone/src','shared/src','watch/src','tools'):
    files.extend(f for f in (root/folder).rglob('*') if f.is_file() and '__pycache__' not in f.parts)
files.extend(p for p in (root/'preview').iterdir() if p.is_file() and p.suffix in ('.html','.png')
             and not p.name.startswith(('qa-','emu-','watch-page-','miuix-concept')))
files.extend(apk/n for n in install_files)
sources=[(p,p.relative_to(root)) for p in files]
full_zip=pack(f'轻拨-v{release}-完整工程.zip',sources,'QingBo')
(delivery/'SHA256.txt').write_text(''.join(digest(p)+'  '+p.name+'\n' for p in (android_watch_zip,install_zip,full_zip)),encoding='utf-8')
