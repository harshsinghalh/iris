"""Inspect the two actual APKs. The packaged engine must match the checked NDK outputs."""
import hashlib,json,zipfile
from pathlib import Path

def sha(content):
    return hashlib.sha256(content).hexdigest()
native = Path('../android-core-rust/target/android/jniLibs')
font_hashes=json.loads(Path('../parity-fixtures/fonts.json').read_text())
for build in ('foss','standard'):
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
