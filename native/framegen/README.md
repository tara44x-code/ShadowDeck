# Frame generation layer

A Vulkan layer for ARM64 Linux with glibc, which is what the Windows layer of ShadowDeck runs on. It adds one generated
frame between every two frames of a game.

| Folder | Origin | Licence |
| --- | --- | --- |
| `lsfg/` | the engine of [lsfg-vk](https://github.com/PancakeTAS/lsfg-vk) 1.0.0, commit `7113d7d`, changed to run on the game's own device | MIT, [LICENSE.md](lsfg/LICENSE.md) |
| `dxbc/` | the shader translator of [DXVK](https://github.com/doitsujin/dxvk) 2.6.2, reduced to what is needed | zlib, [LICENSE](dxbc/LICENSE) |
| `layer/`, `test/` | written for ShadowDeck | LGPL-2.1, like the app |

lsfg-vk changed its licence after 1.0.0 (GPL-3.0, later CC BY-NC-ND 4.0). Nothing from those versions may be added here.

**`Lossless.dll` is not part of this project.** It is neither included nor downloaded, and must not be committed. Every
player picks the file from an own copy of Lossless Scaling. The tests use a stand-in made by `test/stubs.py`, whose
shaders are our own and only have the same number of inputs and outputs.

## How it differs from lsfg-vk

- No second instance and device, and no memory shared between devices. All work goes to the game's own queue.
- Nothing in it ends the game. Without the file, with a wrong one, on another driver or after an error, frames are
  presented as if the layer were not there, and the reason is written to a file the app shows.
- Only the lighter model ("performance", 3.1) and only 2x.

`ci/framegen-check.sh` builds and tests it on an ARM64 machine; the app takes the library from that very run.
