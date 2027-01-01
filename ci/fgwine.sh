#!/bin/bash
# A Windows game with DirectX 11 through Wine, Box64, DXVK and the container's Vulkan loader, with the layer in between.
sed -i 's/^echo "Frame generation test passed"/true/' ci/framegen-check.sh
sed -i 's/^Xvfb :9 /Xvfb :9 -extension MIT-SHM /' ci/framegen-check.sh
source ci/framegen-check.sh
export HOME="$ROOT/home/xuser" WINEPREFIX="$PREFIX"
cat > /tmp/d3d.c <<'C'
#define COBJMACROS
#include <windows.h>
#include <d3d11.h>
#include <stdio.h>
int main(int argc,char**argv){freopen("C:\\out.txt","w",stdout);setvbuf(stdout,0,_IONBF,0);int frames=atoi(argv[1]),sync=atoi(argv[2]);
HWND w=CreateWindowA("STATIC","t",WS_POPUP|WS_VISIBLE,0,0,640,400,0,0,0,0);if(!IsWindow(w)){printf("window %p\n",w);w=FindWindowA("STATIC","t");printf("found %p\n",w);}
DXGI_SWAP_CHAIN_DESC d={{640,400,{60,1},DXGI_FORMAT_R8G8B8A8_UNORM},{1,0},DXGI_USAGE_RENDER_TARGET_OUTPUT,2,w,TRUE,DXGI_SWAP_EFFECT_DISCARD};
IDXGISwapChain*s;ID3D11Device*v;ID3D11DeviceContext*c;HRESULT h=D3D11CreateDeviceAndSwapChain(0,D3D_DRIVER_TYPE_HARDWARE,0,0,0,0,D3D11_SDK_VERSION,&d,&s,&v,0,&c);
if(FAILED(h)){printf("create %lx\n",h);return 1;}
ID3D11Texture2D*t;ID3D11RenderTargetView*r;IDXGISwapChain_GetBuffer(s,0,&IID_ID3D11Texture2D,(void**)&t);ID3D11Device_CreateRenderTargetView(v,(ID3D11Resource*)t,0,&r);
DWORD a=GetTickCount();for(int i=0;i<frames;i++){MSG m;while(PeekMessageA(&m,0,0,0,1))DispatchMessageA(&m);float k[4]={i%2?0:1,0,i%2?1:0,1};ID3D11DeviceContext_ClearRenderTargetView(c,r,k);h=IDXGISwapChain_Present(s,sync,0);if(FAILED(h)){printf("present %lx\n",h);return 2;}Sleep(30);}
printf("presented %d in %lu ms\n",frames,GetTickCount()-a);return 0;}
C
for x in x86_64 i686; do $x-w64-mingw32-gcc -O1 -static /tmp/d3d.c -o "$PREFIX/drive_c/d3d-$x.exe" -ld3d11 -ldxgi -luuid || exit 1; done
cat > /tmp/watch.c <<'C'
#include <xcb/xcb.h>
#include <stdio.h>
#include <stdlib.h>
#include <signal.h>
static volatile int on=1;static void q(int s){on=0;}
int main(){signal(SIGTERM,q);xcb_connection_t*c=xcb_connect(0,0);xcb_window_t r=xcb_setup_roots_iterator(xcb_get_setup(c)).data->root;int n[4]={0},l=-1;
while(on){xcb_get_image_reply_t*i=xcb_get_image_reply(c,xcb_get_image(c,2,r,320,200,1,1,~0u),0);if(!i)continue;unsigned char*p=xcb_get_image_data(i);int k=p[2]>200&&p[0]<50?0:p[0]>200&&p[2]<50?1:p[2]>90&&p[2]<165&&p[0]>90&&p[0]<165?2:3;if(k!=l)n[k]++;l=k;free(i);}
printf("red %d blue %d purple %d other %d\n",n[0],n[1],n[2],n[3]);}
C
gcc /tmp/watch.c -o /tmp/watch -lxcb
mkdir -p $ROOT/tmp; rm -rf $ROOT/tmp/.X11-unix; ln -s /tmp/.X11-unix $ROOT/tmp/.X11-unix; export VK_DRIVER_FILES DISPLAY=:9
Xvfb :8 -screen 0 800x600x24 +extension DRI3 +extension Present > /tmp/xvfb8 2>&1 & sleep 1; DISPLAY=:8 xdpyinfo | grep -i "dri3\|present\|shm\|randr\|xfixes"; ls $ROOT/usr/lib | grep -i "xcb\|X11\|drm" | tr "\n" " "
mkdir -p /tmp/fg/drv; for l in libicudata.so.74 libmd.so.0 liblzma.so.5 libicuuc.so.74 libbsd.so.0 libtinfo.so.6 libxml2.so.2 libedit.so.2 libffi.so.8 libwayland-client.so.0 libxshmfence.so.1 libxcb-xfixes.so.0 libLLVM.so.20.1 libvulkan_lvp.so; do [ -e $ROOT/usr/lib/$l ] || cp -L /usr/lib/aarch64-linux-gnu/$l /tmp/fg/drv/; done; ls /tmp/fg/drv | tr "\n" " "; echo
for V in $(ls $ASSETS/dxwrapper | grep -i '^dxvk' | sed 's/.tzst//'); do
 zstd -dc $ASSETS/dxwrapper/$V.tzst | tar x -C "$PREFIX/drive_c/windows"
 for x in x86_64 i686; do for sync in 0 1; do for fg in 0 1; do
  D=/tmp/fg/w-$V-$x-$sync-$fg; mkdir -p $D; /tmp/watch > $D/seen & P=$!
  env LD_LIBRARY_PATH="$ROOT/usr/lib:/tmp/fg/drv" PATH="$ROOT/opt/wine/bin:$ROOT/usr/local/bin:$ROOT/usr/bin:/usr/bin:/bin" WINEDEBUG=-all,err+all WINEDLLOVERRIDES="d3d11,dxgi,d3d10core,d3d9=n" DXVK_LOG_LEVEL=info DXVK_LOG_PATH=none $([ $fg = 1 ] && echo SHADOWDECK_FG=1) SHADOWDECK_FG_ANY=1 SHADOWDECK_FG_DIR=$D SHADOWDECK_FG_DLL=/tmp/fg/stand-in.dll VK_ADD_IMPLICIT_LAYER_PATH=/tmp/fg/layer timeout 150 "$ROOT/usr/local/bin/box64" "$ROOT/opt/wine/bin/wine" explorer /desktop=nogui,800x600 "C:\\d3d-$x.exe" 90 $sync > $D/out 2>&1 < /dev/null; cat "$PREFIX/drive_c/out.txt" >> $D/out; rm -f "$PREFIX/drive_c/out.txt"
  c=$?; kill $P; wait $P 2>/dev/null; echo "=== $V $x sync=$sync fg=$fg exit $c: $(grep presented $D/out | tr -d '\r') | $(cat $D/seen) | $([ -f $D/state ] && python3 -c "import struct;print('state %d real %d generated %d' % struct.unpack('<4xIQQ',open('$D/state','rb').read()))") $(cat $D/reason 2>/dev/null)"
  grep -q presented $D/out || tail -12 $D/out | cut -c1-300
 done; done; done; done
