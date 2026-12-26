/* Games like Resident Evil 0 HD compile their shaders at start with Microsoft's own compiler, on several threads.
   shaderc.exe <compiler dll> <threads> <rounds>: prints failures and a checksum over everything compiled. */
#define COBJMACROS
#include <windows.h>
#include <stdio.h>
#include <stdlib.h>
typedef struct Blob Blob;
typedef struct { HRESULT (WINAPI *QueryInterface)(Blob*, void*, void**); ULONG (WINAPI *AddRef)(Blob*); ULONG (WINAPI *Release)(Blob*); void *(WINAPI *Data)(Blob*); SIZE_T (WINAPI *Size)(Blob*); } BlobV;
struct Blob { BlobV *v; };
typedef HRESULT (WINAPI *Compile)(const void*, SIZE_T, const char*, const void*, void*, const char*, const char*, UINT, UINT, Blob**, Blob**);
static Compile compile;
static LONG failed, done;
static int rounds;
static const char *vs =
"float4x4 gView; float4x4 gProj; float4 gBones[180] ; float3 gEye; float4 gFog;\n"
"struct I { float4 p:POSITION; float3 n:NORMAL; float4 t:TANGENT; float2 uv:TEXCOORD0; float4 w:BLENDWEIGHT; float4 b:BLENDINDICES; };\n"
"struct O { float4 p:POSITION; float4 uv:TEXCOORD0; float3 n:TEXCOORD1; float3 t:TEXCOORD2; float3 b:TEXCOORD3; float4 v:TEXCOORD4; };\n"
"float4x3 bone(int i){ return float4x3(gBones[i*3].xyz, gBones[i*3+1].xyz, gBones[i*3+2].xyz, float3(gBones[i*3].w,gBones[i*3+1].w,gBones[i*3+2].w)); }\n"
"O main(I i){ O o; float4x3 m = 0; for(int k=0;k<BONES;k++) m += bone((int)i.b[k])*i.w[k]; float3 q = mul(i.p,m); o.n = normalize(mul(i.n,(float3x3)m)); o.t = normalize(mul(i.t.xyz,(float3x3)m)); o.b = cross(o.n,o.t)*i.t.w;\n"
" o.v = float4(gEye-q, saturate((length(gEye-q)-gFog.x)*gFog.y)); o.p = mul(mul(float4(q,1),gView),gProj); o.uv = float4(i.uv, i.uv*2+0.123456789*SCALE); return o; }\n";
static const char *ps =
"sampler2D sA:register(s0); sampler2D sN:register(s1); sampler2D sS:register(s2); samplerCUBE sE:register(s3);\n"
"float4 gL[8]; float4 gC[8]; float4 gSpec; float4x4 gShadow; static const float2 kTap[8] = {float2(-0.326212,-0.40581),float2(-0.840144,-0.07358),float2(-0.695914,0.457137),float2(-0.203345,0.620716),float2(0.96234,-0.194983),float2(0.473434,-0.480026),float2(0.519456,0.767022),float2(0.185461,-0.893124)};\n"
"float shadow(float4 p){ float s=0; for(int i=0;i<8;i++) s += tex2Dlod(sS,float4(p.xy/p.w+kTap[i]*0.0009765625,0,0)).r < p.z/p.w-0.0005 ? 0 : 1; return s/8; }\n"
"float4 main(float4 uv:TEXCOORD0, float3 n:TEXCOORD1, float3 t:TEXCOORD2, float3 b:TEXCOORD3, float4 v:TEXCOORD4):COLOR0 { float4 a=tex2D(sA,uv.xy); clip(a.a-0.25); float3 m=tex2D(sN,uv.zw).xyz*2-1; m.z=sqrt(saturate(1-dot(m.xy,m.xy)));\n"
" float3 N=normalize(m.x*t+m.y*b+m.z*n), V=normalize(v.xyz); float3 c=0; [loop] for(int i=0;i<LIGHTS;i++){ float3 d=gL[i].xyz-v.xyz; float r=dot(d,d); d*=rsqrt(r); float3 H=normalize(d+V); float k=saturate(1-r*gL[i].w); c+=gC[i].rgb*k*k*(saturate(dot(N,d))+pow(saturate(dot(N,H)),gSpec.w*SCALE+1.7)*gSpec.rgb); }\n"
" float f=pow(1-saturate(dot(N,V)),5)*0.96+0.04; c=c*a.rgb*shadow(mul(float4(v.xyz,1),gShadow))+texCUBE(sE,reflect(-V,N)).rgb*f; c=exp2(-c*1.4426950408889634); return float4(lerp(1-c,sin(gSpec.xyz)+cos(gSpec.yzx),v.w),a.a); }\n";
struct Macro { const char *name, *value; };
static DWORD WINAPI worker(void *arg) {
    unsigned sum = 0;
    for (int i = (int)(INT_PTR)arg; i < rounds * 16; i += 1) {
        char bones[8], lights[8], scale[24];
        sprintf(bones, "%d", 1 + i % 4); sprintf(lights, "%d", 1 + i % 8); sprintf(scale, "%d.%d", i % 7, i % 13);
        struct Macro m[] = {{"BONES", bones}, {"LIGHTS", lights}, {"SCALE", scale}, {0, 0}};
        for (int k = 0; k < 2; k++) {
            Blob *code = 0, *text = 0; const char *source = k ? ps : vs;
            HRESULT hr = compile(source, strlen(source), k ? "ps" : "vs", m, 0, "main", k ? "ps_3_0" : "vs_3_0", i % 3 == 0 ? 0x1000 : 0, 0, &code, &text);
            if (FAILED(hr) || !code) { if (InterlockedIncrement(&failed) < 4) printf("%s %d hr=%08lx %.300s\n", k ? "ps" : "vs", i, hr, text ? (char*)text->v->Data(text) : ""); }
            else { unsigned char *d = code->v->Data(code); SIZE_T n = code->v->Size(code); for (SIZE_T j = 0; j < n; j++) sum = sum * 31 + d[j]; code->v->Release(code); }
            if (text) text->v->Release(text);
            InterlockedIncrement(&done);
        }
        if (i >= (int)(INT_PTR)arg + rounds) break;
    }
    return sum;
}
int main(int argc, char **argv) {
    char path[MAX_PATH] = ""; HMODULE dll = LoadLibraryA(argv[1]); setvbuf(stdout, 0, _IONBF, 0);
    if (!dll) return printf("no %s %lu\n", argv[1], GetLastError()), 1;
    GetModuleFileNameA(dll, path, MAX_PATH);
    printf("%s size %lu ", path, ((IMAGE_NT_HEADERS*)((char*)dll + ((IMAGE_DOS_HEADER*)dll)->e_lfanew))->OptionalHeader.SizeOfImage);
    compile = (Compile)GetProcAddress(dll, "D3DCompile"); int count = atoi(argv[2]); rounds = atoi(argv[3]);
    HANDLE t[16]; unsigned sum = 0; DWORD start = GetTickCount();
    for (int i = 0; i < count; i++) t[i] = CreateThread(0, 0, worker, (void*)(INT_PTR)(i * 5), 0, 0);
    for (int i = 0; i < count; i++) { DWORD r = 0; WaitForSingleObject(t[i], INFINITE); GetExitCodeThread(t[i], &r); sum = sum * 7 + r; }
    printf("RESULT done %ld failed %ld sum %08x ms %lu\n", done, failed, sum, GetTickCount() - start);
    return failed != 0;
}
