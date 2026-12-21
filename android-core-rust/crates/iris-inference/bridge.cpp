#include "llama.h"
#include "ggml-backend.h"
#include <algorithm>
#include <memory>
#include <mutex>
#include <vector>
#include <cstring>
#include <stdexcept>
#ifdef __ANDROID__
#include <sys/auxv.h>
#if defined(__aarch64__)
#include <asm/hwcap.h>
#endif
#endif

namespace {
struct Engine {
    llama_model* model = nullptr;
    llama_context* ctx = nullptr;
    std::vector<llama_token> prefix;
    std::vector<uint8_t> state;
    ~Engine() {
        if (ctx) llama_free(ctx);
        if (model) llama_model_free(model);
    }
    std::vector<llama_token> tokenize(const char* s) const {
        const auto vocab = llama_model_get_vocab(model);
        const int len = std::strlen(s);
        const int n = -llama_tokenize(vocab,s,len,nullptr,0,true,true);
        if (n < 1 || n > 65536) throw std::runtime_error("token limit");
        std::vector<llama_token> ids(n);
        if (llama_tokenize(vocab,s,len,ids.data(),n,true,true)!=n) throw std::runtime_error("tokenization");
        return ids;
    }
    void decode(llama_token* ids, size_t n) {
        while (n>0) {
            const auto count = std::min<size_t>(n,128);
            if (llama_decode(ctx,llama_batch_get_one(ids,static_cast<int>(count)))!=0)
                throw std::runtime_error("decode");
            ids += count;
            n -= count;
        }
    }
    bool prepare(const char* prompt, const char* system) {
        auto tokens = tokenize(prompt);
        if (tokens.size()+1 >= llama_n_ctx(ctx)) throw std::runtime_error("context");
        auto head = tokenize(system);
        const auto overlap = std::mismatch(head.begin(),head.end(),tokens.begin(),tokens.end()-1);
        head.erase(overlap.first,head.end());
        auto mem=llama_get_memory(ctx);
        llama_memory_clear(mem,true);
        const bool hit = head==prefix && !state.empty() &&
            llama_state_seq_set_data(ctx,state.data(),state.size(),0)==state.size();
        if (!hit){
            llama_memory_clear(mem,true);
            state.clear();
            prefix.clear();
            decode(head.data(),head.size());
            const auto bytes=llama_state_seq_get_size(ctx,0);
            if (bytes>0 && bytes<=96*1024*1024) {
                state.resize(bytes);
                if (llama_state_seq_get_data(ctx,state.data(),bytes,0)==bytes) prefix=head;
                else state.clear();
            }
        }
        decode(tokens.data()+head.size(),tokens.size()-head.size());
        return hit;
    }
};
std::once_flag init_cpu,init_gpu;
void init() {
    llama_log_set([](ggml_log_level,const char*,void*){},nullptr);
#ifdef __ANDROID__
#if defined(__aarch64__)
    const auto caps=getauxval(AT_HWCAP);
    const char* cpu="libggml-cpu-android_armv8.0_1.so";
    if (caps & HWCAP_ASIMDDP) {
        cpu="libggml-cpu-android_armv8.2_1.so";
        if (caps & HWCAP_ASIMDHP)
            cpu= (getauxval(AT_HWCAP2)&HWCAP2_I8MM) ? "libggml-cpu-android_armv8.6_1.so" : "libggml-cpu-android_armv8.2_2.so";
    }
    if(!ggml_backend_load(cpu) && !ggml_backend_load("libggml-cpu-android_armv8.0_1.so"))
        throw std::runtime_error("backend");
#else
    if(!ggml_backend_load("libggml-cpu.so")) throw std::runtime_error("backend");
#endif
#endif
    llama_backend_init();
}
void adjust(float* logits,int n,int tier,bool marked,bool retry,bool first) {
    if (!tier) return;
    auto lower=[&](int id,float amount){ if(id<n) logits[id]-=amount; };
    const bool gemma=tier==3;
    const int check=gemma?240721:169361;
    if(first) lower(check,retry?100.f:(tier==1?(marked?2.5f:4.f):(marked?4.f:5.f)));
    if(gemma) {
        for(int i:{71201,92646,113452,132479,240273,240732}) lower(i,100);
        if(!marked) for(int i:{237630,7215,41095,67760,103868}) lower(i,100);
    } else {
        for(int i:{50615,55242,71723,169286,189551}) lower(i,100);
        if(!marked) for(int i:{17317,16137,62159,78335,93441,241244}) lower(i,100);
    }
}
struct ResetAbort {
    llama_context* ctx;
    ~ResetAbort(){ llama_set_abort_callback(ctx,nullptr,nullptr); }
};
}
extern "C" Engine* iris_load(const char* path,int ctx,int threads,bool gpu) noexcept {
    try {
        std::call_once(init_cpu,init);
        if(gpu) {
            std::call_once(init_gpu,[]{ggml_backend_load("libggml-vulkan.so");});
            if(!llama_supports_gpu_offload()) return nullptr;
        }
        auto engine=std::make_unique<Engine>();
        auto p=llama_model_default_params();
        p.load_mode=LLAMA_LOAD_MODE_MMAP;
        p.n_gpu_layers=gpu?-1:0;
        engine->model=llama_model_load_from_file(path,p);
        if(!engine->model) return nullptr;
        auto c=llama_context_default_params();
        c.n_ctx=ctx;
        c.n_batch=128;
        c.n_ubatch=128;
        c.n_threads=c.n_threads_batch=threads;
        c.offload_kqv=gpu;
        engine->ctx=llama_init_from_model(engine->model,c);
        return engine->ctx?engine.release():nullptr;
    } catch (...) {return nullptr;}
}
extern "C" void iris_free(Engine* e) noexcept {delete e;}
extern "C" int iris_run(Engine* e,const char* prompt,const char* system,int max,int threads,
 int tier,bool marked,bool retry,ggml_abort_callback abort,void* stop,
 bool (*emit)(void*,const char*,int),void* user,bool* hit) noexcept {
    try {
        llama_set_n_threads(e->ctx,threads,threads);
        llama_set_abort_callback(e->ctx,abort,stop);
        ResetAbort guard{e->ctx};
        *hit=e->prepare(prompt,system);
        const auto vocab=llama_model_get_vocab(e->model);
        int n=llama_vocab_n_tokens(vocab);
        for(int i=0;i<max;++i) {
            if(abort(stop)) return -2;
            auto logits=llama_get_logits_ith(e->ctx,-1);
            if(!logits) return -1;
            adjust(logits,n,tier,marked,retry,i==0);
            llama_token token=static_cast<llama_token>(std::max_element(logits,logits+n)-logits);
            if(llama_vocab_is_eog(vocab,token))return i;
            if(llama_vocab_is_control(vocab,token))return -3;
            char buf[16384];
            int size=llama_token_to_piece(vocab,token,buf,sizeof(buf),0,false);
            if(size<0 || !emit(user,buf,size)) return -2;
            if(i==0 && tier && token==(tier==3?240721:169361))return 1;
            e->decode(&token,1);
        }
        return -3;
    }catch(...){return -1;}
}
extern "C" bool iris_warm(Engine* e,const char* prompt,const char* system,ggml_abort_callback abort,void* stop) noexcept {
    try {
        llama_set_abort_callback(e->ctx,abort,stop);
        ResetAbort guard{e->ctx};
        e->prepare(prompt,system);
        return !e->state.empty();
    } catch(...){return false;}
}
