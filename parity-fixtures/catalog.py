"""Pin desktop metadata and exercise the branch order in gpui/src/flow.rs."""
from pathlib import Path
import re, itertools, json, hashlib

out = Path(__file__).parent
def write(name, data):
    (out / (name+'.json')).write_text(json.dumps(data, ensure_ascii=False,indent=2)+'\n')
src = Path('Sources/IrisLlama/LlamaEngine.swift').read_text()
def field(key, name):
    block = src.split('var '+key+':',1)[1].split('}',1)[0]
    return re.search(r'case \.'+name+r':\s*"?([^\s"]+)',block)[1]
pins = dict(tiny="3591cc784afadbfc534a41ebbae15d2ad3b31086",fast="f2c88dabb095aa92e7648d696fcb26021c8518e7",
    best="9b0a1e02aca9a85e6bd6c2e8052051528fb31fbf",lighter="37ae51d558da88859cc46eb3969b081d5cd60394")
models=[]
for k,revision in pins.items():
    digest=field('sha256', k)
    assert re.fullmatch('[a-f0-9]{64}',digest)
    models.append(dict(id=k,revision=revision,repo=field('repo',k),file=field('fileName',k),size=int(field('downloadBytes',k)),
                       sha256=digest,hybrid='hybridEdit' in field('fixProtocol',k),gemma=k in ('best','lighter')))
write('models',models)
src = Path('gpui/src/flow.rs').read_text().split('fn finish_quick_fix(',1)[1].split('pub enum Said',1)[0]
branches=re.findall(r'(?:else )?if ([^\n{]+) \{',src)
assert branches == ['panel_took_over(panel_before)','unchanged','heavy || !c.can_replace || answer.translated','c.element_known()','panel_took_over(panel_before)','!still_there','pressed.elapsed().as_secs_f64() >= 4.0'], branches
verdicts = sorted({d['kind'] for d in json.loads((out/'diff.json').read_text())})
assert verdicts == ['heavy','minor','unchanged']
cases=[]
for verdict,flags,ms in itertools.product(verdicts,itertools.product([False,True],repeat=5),[3999,4000,4001]):
    panel,editable,translated,known,holds=flags
    action=('abort' if panel else 'unchanged' if verdict=='unchanged' else 'review' if verdict=='heavy' or not editable or translated else
            'replace' if (holds if known else ms<4000) else 'abort')
    cases.append(dict(verdict=verdict,panel=panel,editable=editable,translated=translated,known=known,holds=holds,ms=ms,desktop=action))
assert {c['desktop'] for c in cases} == {'abort','replace','review','unchanged'}
write('quick',cases)
fonts=Path('Sources/Iris/Resources/Fonts')
files=[next(fonts.glob(f+'-*.ttf')) for f in 'CaveatBrush Knewave LondrinaSolid Mansalva MartianMono RubikDoodleShadow'.split()]
files += [fonts/('OFL-'+p.name.split('-')[0]+'.txt') for p in files]
write('fonts',{p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in files})
print(len(models),'pinned files,',len(cases),'quick decisions,',len(files),'font and notice digests')
