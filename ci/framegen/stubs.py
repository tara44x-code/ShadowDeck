"""Makes a library that looks like Lossless.dll to the layer, for tests only.

    stubs.py hlsl FOLDER         writes one small shader of our own for every number the layer asks for
    stubs.py dll FOLDER OUT      packs the compiled FOLDER/N.dxbc into a Windows library

Nothing in here comes from Lossless Scaling. The shaders only have the same number of inputs and outputs; the last one
mixes two frames evenly, which is what the test looks for on the screen.
"""
import struct
import sys

# number: (constant buffers, samplers, textures, writable textures)
SHAPES = {255: (1, 1, 1, 7), 256: (1, 2, 5, 1),
          290: (0, 1, 1, 1), 291: (0, 1, 1, 1), 292: (0, 1, 1, 2), 293: (0, 1, 2, 2),
          298: (0, 1, 6, 2), 299: (0, 1, 2, 2), 300: (0, 1, 2, 2), 301: (0, 1, 2, 2), 302: (1, 1, 2, 6),
          280: (1, 2, 5, 3), 282: (0, 1, 3, 2), 283: (0, 1, 2, 2), 284: (0, 1, 2, 2), 285: (1, 2, 4, 1),
          286: (0, 1, 3, 2), 287: (0, 1, 2, 2), 288: (0, 1, 2, 2), 289: (1, 2, 4, 1), 281: (1, 2, 6, 1),
          294: (0, 1, 1, 1), 295: (0, 1, 1, 1), 296: (0, 1, 1, 1), 297: (1, 2, 2, 1)}
# The larger model only has to be there: the engine looks for it, but the app never runs it.
UNUSED = range(257, 280)


def hlsl(number):
    constants, samplers, textures, outputs = SHAPES[number]
    lines = []
    if constants: lines.append('cbuffer C : register(b0) { uint2 offset; uint first, firstS, kind, hdr; float scale, time; };')
    lines += [f'SamplerState s{i} : register(s{i});' for i in range(samplers)]
    lines += [f'Texture2D<float4> t{i} : register(t{i});' for i in range(textures)]
    lines += [f'RWTexture2D<float4> u{i} : register(u{i});' for i in range(outputs)]
    group = 32 if number == 255 else 16 if number == 256 else 8
    lines.append(f'[numthreads({group}, {group}, 1)] void main(uint3 id : SV_DispatchThreadID) {{')
    lines.append('float4 sum = 0; float2 at = (id.xy + 0.5) / 64.0;')
    lines += [f'sum += t{i}.SampleLevel(s{i % samplers}, at, 0);' for i in range(textures)]
    if constants: lines.append('sum *= time + 0.25;')
    if number == 256:
        lines.append('float4 mixed = lerp(t0.Load(int3(id.xy, 0)), t1.Load(int3(id.xy, 0)), time);')
        lines.append('u0[id.xy] = sum.x > 1e6 ? sum : mixed;')
    else:
        lines += [f'u{i}[id.xy] = sum * {0.05 * (i + 1):.2f};' for i in range(outputs)]
    return '\n'.join(lines) + '\n}\n'


def library(resources, machine=0x8664):
    """A PE32+ library with one section that holds the raw resources by number."""
    resources = {**{n: b'DXBC' + bytes(60) for n in UNUSED if 255 in resources}, **resources}
    numbers = sorted(resources)
    address = 0x1000
    header = lambda count: struct.pack('<IIHHHH', 0, 0, 0, 0, 0, count)
    names_at = 16 + 8
    langs_at = names_at + 16 + 8 * len(numbers)
    datas_at = langs_at + 24 * len(numbers)
    blobs_at = (datas_at + 16 * len(numbers) + 15) & ~15
    names, langs, datas, blobs = header(len(numbers)), b'', b'', b''
    for i, number in enumerate(numbers):
        blob = resources[number]
        names += struct.pack('<II', number, 0x80000000 | (langs_at + 24 * i))
        langs += header(1) + struct.pack('<II', 1033, datas_at + 16 * i)
        datas += struct.pack('<IIII', address + blobs_at + len(blobs), len(blob), 0, 0)
        blobs += blob + bytes(-len(blob) % 16)
    section = header(1) + struct.pack('<II', 10, 0x80000000 | names_at) + names + langs + datas
    section += bytes(blobs_at - len(section)) + blobs
    raw = section + bytes(-len(section) % 512)
    directories = [(0, 0)] * 16
    directories[2] = (address, len(section))
    optional = struct.pack('<HBBIIIIIQIIHHHHHHIIIIHHQQQQII', 0x20B, 14, 0, 0, len(raw), 0, 0, 0x1000, 0x180000000, 0x1000, 512,
                           6, 0, 0, 0, 6, 0, 0, address + ((len(section) + 0xFFF) & ~0xFFF), 512, 0, 2, 0x160, 0x100000, 0x1000, 0x100000, 0x1000, 0, 16)
    optional += b''.join(struct.pack('<II', *d) for d in directories)
    coff = struct.pack('<HHIIIHH', machine, 1, 0, 0, 0, len(optional), 0x2022)
    dos = b'MZ' + bytes(58) + struct.pack('<I', 64)
    table = struct.pack('<8sIIIIIIHHI', b'.rsrc', len(section), address, len(raw), 512, 0, 0, 0, 0, 0x40000040)
    head = dos + b'PE\0\0' + coff + optional + table
    return head + bytes(512 - len(head)) + raw


if __name__ == '__main__':
    if sys.argv[1] == 'hlsl':
        for n in SHAPES: open(f'{sys.argv[2]}/{n}.hlsl', 'w').write(hlsl(n))
    else:
        open(sys.argv[3], 'wb').write(library({n: open(f'{sys.argv[2]}/{n}.dxbc', 'rb').read() for n in SHAPES}))
