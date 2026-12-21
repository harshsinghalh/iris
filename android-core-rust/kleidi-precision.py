"""Make the standard fp16 to float conversions explicit for the NDK's Clang."""
from pathlib import Path
import sys,re
pack=Path(sys.argv[1])/'_deps/kleidiai-src/kai/ukernels/matmul/pack'
def patch(name, edit):
    path=pack/('kai_lhs_quant_pack_'+name+'_f16_neon.c')
    original=path.read_text()
    result=edit(original)
    if result!=original:
        path.write_text(result)
patch('qsi8d32pscalef32',lambda s:s.replace('= absmax == 0.0F','= (float)absmax == 0.0F').replace('qmax / absmax;', 'qmax / (float)absmax;').replace('roundf(src0_0 * scale0)','roundf((float)src0_0 * scale0)'))
patch('qai8dxp',lambda s:re.sub(r'(f(?:min|max)f\(0\.0F, )((?:min|max)[0-3])\)',r'\1(float)\2)',s))
