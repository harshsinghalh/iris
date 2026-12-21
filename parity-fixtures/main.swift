import Foundation

func save(_ name: String, _ value: Any) throws {
    let data = try JSONSerialization.data(withJSONObject: value, options: [.prettyPrinted, .sortedKeys, .withoutEscapingSlashes])
    try (data + Data([10])).write(to:URL(fileURLWithPath:"parity-fixtures/\(name).json"))
}
let entries = ["Iris","Iris Studio","C++","SKU-7","हरि","O’Brien","a.b"]
let samples = [
    "@ann and @bob.jr-1: #design-lab :ship_it:!", "a@b.co, admin+team@example.org or https://iris.app/p?q=1.",
    "<@U123> <#C123|team> <https://a.dev|Link>","please send `a@b.com = x` soon","pre ```js\n#cat {{9}}\n``` post",
    "prefix{{1}} and {{0001}} and {{0}}", "Iris Studio vs Iris and IrisXYZ C++ SKU-7", "a.b O’Brien हरि",
    "✓ ✔️ ✅ §§ §2", "plain text", "a@foo & #foo &#456 @v.", "https://example.org/{{9}} #next",
    "See <@x> and `{{1}}` or {{1}}.","\r\n@First\t@second\n\n#test","कृपया @रोहित को #प्रोजेक्ट भेजना","",":smile::wave: !"
]
var masks = [[String:Any]](), rejects = 0
let protector = Protector(glossary:entries)
for s in samples {
    for markers in [true,false] {
        let m = protector.mask(s,maskEditMarkers:markers)
        let restored = try protector.restore(m.text,from:m)
        precondition(restored.utf8.elementsEqual(s.utf8))
        for k in m.shownIndices {
            let ph = Protector.placeholder(k)
            for change in ["",ph+ph,"{{x}}"] {
                precondition((try? protector.restore(m.text.replacingOccurrences(of:ph,with:change),from:m)) == nil)
                rejects += 1
            }
        }
        masks.append(["input":s,"markers":markers,"terms":entries,"masked":m.text,"spans":m.originals,"shown":m.shownIndices.sorted()])
    }
}
try save("protector",masks)
let pairs = [("",""),("Already clean.","Already clean."),("i am here","I am here."),("its ready","it's ready"),
    ("we was in the room","we were in the room"),("one two three","four five six"),("same foo bar here","same baz quux here"),
    ("🇮🇳 👩🏽‍💻","🇮🇳 🧑‍🚀"), ("its कल","it’s आज"),("a b a","a a"),("hello,world","hello, world!"),
    ("one two three four five six","a b c four five six"),("a b c d e f g h i j","k l m n e f g h i j"),
    ("a b c d e f g h i j","k l m n o f g h i j"), ("call {{1}} now","call {{1}} later"),
    ("","hello"),("goodbye",""),("  hi\t","Hello"),("one\n\ntwo","one\n\nthree"),("rock’n’roll","rock and roll")]
var diffs = [[String:Any]]()
for (a,b) in pairs {
    let v = FixGuard.evaluate(original:a,corrected:b)
    let parts = v.segments.map { part -> [String] in
        switch part { case let .same(s): return ["same",s]; case let .removed(s):return ["removed",s];case let .added(s):return ["added",s] }
    }
    precondition(parts.filter{$0[0] != "added"}.map{$0[1]}.joined() == a)
    precondition(parts.filter{$0[0] != "removed"}.map{$0[1]}.joined() == v.text)
    diffs.append(["a":a,"b":b,"text":v.text,"tokens":WordDiff.tokenize(a),"segments":parts,"kind":String(describing:v.kind),"count":v.changedWords])
}
try save("diff",diffs)
let draft = "hey {{1}} can you send this? I has the file.\n\nThanks!"
func mode(_ m: Mode) -> [String:String] { ["id":m.id, "label":m.label, "instruction":m.instruction] }
var prompts = [[String:Any]]()
func record(_ id:String,_ turns:[PromptTurn],_ m:Mode = .fix,_ rules:[String]=[]) {
    prompts.append(["id":id,"mode":mode(m),"text":draft,"rules":rules,
        "turns":turns.map{[$0.role.rawValue,$0.content]},
        "qwen":LlamaChatTemplate.render(turns,family:.qwen35),"gemma":LlamaChatTemplate.render(turns,family:.gemma4)])
}
record("fix",Prompts.fixTurns(for:draft))
record("edit",Prompts.fixTurns(for:draft,editFix:true))
record("marked",Prompts.fixTurns(for:draft,editFix:true,markedChunks:FixChunker.split(draft)))
record("translate",Prompts.translateTurns(for:draft))
let tones = Mode.builtInTones + [Mode(id:"custom-update",label:"Customer update",instruction:"State what happens next.")]
for m in tones {
    for rules in [[],[" never use exclamation marks ","","sign off with -A"]] {
        record("tone",Prompts.toneTurns(for:draft,mode:m,styleRules:rules),m,rules)
    }
}
try save("prompts",prompts)
try save("templates",["fix":Prompts.fixSystem,"edit":Prompts.trainedEditFixSystem,"translate":Prompts.translateSystem,"tones":Mode.builtInTones.map(mode)] as [String:Any])
print("\(masks.count) roundtrips, \(rejects) refusals, \(diffs.count) diffs, \(prompts.count) prompt variants")
