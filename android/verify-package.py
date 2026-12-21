"""Inspect the two actual APKs. The packaged engine must match the checked NDK outputs."""
import hashlib,json,zipfile
from pathlib import Path
from xml.etree import ElementTree as ET

A = '{http://schemas.android.com/apk/res/android}'

def verify_triggers(build):
    root = Path('app/build/intermediates/packaged_manifests') / (build + 'Debug')
    manifest, = root.glob('*/AndroidManifest.xml')
    tree = ET.parse(manifest)
    app = tree.find('application')
    assert app.get(A+'allowBackup') == 'false'
    requested = {x.get(A+'name') for x in tree.findall('uses-permission')}
    assert 'android.permission.SYSTEM_ALERT_WINDOW' not in requested
    assert 'android.permission.READ_LOGS' not in requested
    for name, label, entry in [('FixActivity','Iris Fix','PROCESS_TEXT'),
                               ('ToneActivity','Iris Tone','PROCESS_TEXT'),
                               ('ShareActivity','Iris Share','SEND')]:
        activity = app.find(f"activity[@{A}name='app.iris.{name}']")
        assert activity is not None and activity.get(A+'exported') == 'true', name
        assert activity.get(A+'label') == label
        intent = activity.find('intent-filter')
        assert intent.find('action').get(A+'name') == 'android.intent.action.' + entry
        assert intent.find('data').get(A+'mimeType') == 'text/plain'
        assert intent.find('category').get(A+'name') == 'android.intent.category.DEFAULT'
    for name, permission in [('IrisTile','BIND_QUICK_SETTINGS_TILE'),
                             ('IrisAccessibilityService','BIND_ACCESSIBILITY_SERVICE')]:
        service = app.find(f"service[@{A}name='app.iris.{name}']")
        assert service is not None and service.get(A+'exported') == 'true'
        assert service.get(A+'permission') == 'android.permission.' + permission
    config = ET.parse('app/src/main/res/xml/iris_accessibility.xml').getroot()
    events = config.get(A+'accessibilityEventTypes')
    assert set(events.split('|')) == {'typeViewFocused', 'typeWindowStateChanged'}
    assert config.get(A+'isAccessibilityTool') == 'false'
    print(build, 'text selection, sharing, tile and optional focus-only service verified')


def sha(content):
    return hashlib.sha256(content).hexdigest()
native = Path('../android-core-rust/target/android/jniLibs')
font_hashes=json.loads(Path('../parity-fixtures/fonts.json').read_text())
for build in ('foss','standard'):
    verify_triggers(build)
    apk = Path('app/build/outputs/apk') / build / 'debug' / ('app-'+build+'-debug.apk')
    with zipfile.ZipFile(apk) as z:
        assert z.testzip() is None
        names = [n for n in z.namelist() if n.startswith('lib/') and n.endswith('.so')]
        assert {n.split('/')[1] for n in names}=={'arm64-v8a','x86_64'}
        for abi in ['arm64-v8a','x86_64']:
            baseline = {'libiris_uniffi.so','libllama.so','libc++_shared.so','libggml.so','libggml-base.so'}
            if abi=='arm64-v8a':
                baseline |= {'libggml-vulkan.so','libggml-cpu-android_armv8.0_1.so','libggml-cpu-android_armv8.6_1.so'}
            else:
                baseline.add('libggml-cpu.so')
            for name in baseline:
                assert f'lib/{abi}/{name}' in names, name
            assert f'lib/{abi}/libjnidispatch.so' in names
            for so in (native/abi).glob('*.so'):
                assert sha(z.read(f'lib/{abi}/{so.name}'))==sha(so.read_bytes()),so
        for f,digest in font_hashes.items():
            path='assets/licenses/'+f if f.endswith('.txt') else 'res/font/'+f.split('-')[0].lower()+'.ttf'
            assert sha(z.read(path))==digest,path
        assert not any(n.lower().endswith(('.gguf','.keystore','.jks')) for n in z.namelist())
        print(build, len(names), 'libraries and all six fonts plus matching OFL notices verified')
