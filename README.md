# Need for Speed: Underground 2 — NFSU2 Mali, a native Android port for budget phones

<img src="android/app/src/main/res/drawable/icono.png" width="128" alt="App icon">

**English** · [Español](README.es.md) · [download](https://github.com/iCleyvin/NFSU2-Mali/releases/latest)

**A fork made to measure for budget phones.** It is built on **NFSU2 Android Evolved**
([codepdbh/nfsu2-recompiled](https://github.com/codepdbh/nfsu2-recompiled)), the static recompilation of the PC game into
native code that came first and does all the hard work. Thank you, codepdbh. If your phone is not a budget one, try the original
first. Unofficial: Need for Speed and Underground are trademarks of Electronic Arts, which has nothing to do with this project.

**You need your own copy of the PC game.** Nothing of the game is in this repository: no data, no executable, no translated code.
The app carries the game's program translated for phones; without the files of your copy it does nothing.

Test phone: Tecno Pova 5 (Helio G99, Mali-G57 MC2, 8 GB, Android 14), streamed to a Wii U GamePad at 854x480.

## What this fork changes

- **The app prepares your copy itself.** Choose the game folder (or a `.zip` or `.iso` of it) and the language: the app checks
  `SPEED2.EXE` and copies into its own folder only what the game uses. It no longer asks for access to all your files.
- **Faster on budget phones**, with every change measured on the Helio G99 (see below).
- **Performance meter** in three designs and three sizes, off at first: **Options**, **Performance meter** and **Meter size**. If the game freezes it shows 0 in red.
- **Meter position**: **Options**, **Meter position**. Any of nine places, or **Where I put it** to drag it with your
  finger on a screen like the game's. The line goes at the top, at the bottom or at the height you drag it to. It never
  takes a touch from the game and moves aside from the touch controls.
- **No frame limit** unless you choose one.
- **Its own name, icon and package** (`dev.cleyvin.nfsu2`): it installs beside the original port.

## Install

1. **Install the app.** On the phone, download `NFSU2-Mali.apk` from the [latest release](https://github.com/iCleyvin/NFSU2-Mali/releases/latest)
   and open it. Android warns that it is not from the Play Store: tap **Settings**, turn on **Allow from this source** and go back.
2. **Copy your game to the phone.** On your PC, the game folder is where `SPEED2.EXE` is (where it is, what to bring and how,
   step by step: [If the game is already installed on your PC](#if-the-game-is-already-installed-on-your-pc)). Copy that whole folder to the phone,
   for example to `Download`, or make a `.zip` of it and copy that. With a USB cable: unlock the phone, tap the USB notification and
   choose **File transfer**.
3. **Open NFSU2 Mali**, tap **Choose the game folder** (or **Or choose a .zip or .iso of it**), choose the language and pick your copy.
   The app checks it and copies what the game uses. It takes a few minutes, only once. If something is wrong, it says
   exactly what and what to do. A disc image (`.iso`, `.bin`, `.mdf`, `.nrg`) must hold the installed game folder: a disc with
   the game's installer (the original disc or a repack) cannot be used directly; install the game on a Windows PC first.
4. **Tap PLAY.** You can now delete the copy in `Download`.

| It needs | |
|---|---|
| Android | 10 or newer |
| Processor | 64-bit ARMv8.2, from about 2018 on (Cortex-A55, A76 or newer). On an older one the app tells you, and the original port is the one to use |
| Graphics | Vulkan 1.1. Made for Mali; others work as in the original |
| The game | PC version 1.2: `SPEED2.EXE` of 4 800 512 bytes |
| Free space | about 2 GB for the game, plus your copy while installing |

**Saves and mods** live in the app's folder, `Android/data/dev.cleyvin.nfsu2/files/game`, which you can reach from a PC over USB.
Mods go in its `mods` folder, as in the original.

## If the game is already installed on your PC

**Where the folder is.** Usually in `C:\Program Files (x86)\EA GAMES\Need for Speed Underground 2` (on 32-bit Windows,
`C:\Program Files\EA GAMES\Need for Speed Underground 2`). If you installed it somewhere else, the safe way to get there:
right-click the game's shortcut › **Open file location**. It is the folder that holds `SPEED2.EXE`.

**Check that your version works.** Right-click `SPEED2.EXE` › **Properties**. **Size** must say **4.57 MB (4,800,512 bytes)**:
that is version 1.2. If it says something else, your game is 1.0 or 1.1: install EA's official 1.2 patch on the PC and check
again. A modified `SPEED2.EXE` (no-CD, from a repack) does not work either: the app refuses it and tells you why.

**What to bring.** The easiest is to copy **the whole folder** (about 1.9 GB; Windows shows 1.72 GB): the app keeps only what the
game uses and leaves the rest. What it uses is this:

| | Roughly |
|---|---|
| `SPEED2.EXE`, the game | 4.6 MB |
| The folders `CARS`, `TRACKS`, `MOVIES`, `SDATA`, `FRONTEND`, `NIS`, `GLOBAL`, `SOUND`, `LANGUAGES`, `CREDITS` and `SUBTITLES` (it does not start without them) | 1.8 GB, mostly `CARS` and `TRACKS` |
| `memcard`, with the language texts | 12 KB |
| `server.dll` and `server.cfg`, to host LAN races (without them you can join one, but not host it) | 290 KB |

Not needed, and the app does not copy them even if they are there: the uninstaller (`unins…`), icons (`.ico`), shortcuts, `.bat`
files and the languages you do not choose (yours and English are kept). The game does not read `00000000.016` and
`00000000.256`: it does not matter whether they come. **Your PC saves do not come this way**: Windows does not keep them in the game
folder, so on the phone you start a new game.

**Another language later**: choose it in **Options**, **Language**. The app copies only its file from the copy you prepared the game
from; if that copy is no longer there, it asks for it again (the folder, a `.zip` or the `.iso`) and says why.

**Space.** About 2 GB for the copy you bring to the phone and another 2 GB for the game the app prepares. Once the app says the
game is ready, you can delete the copy.

**Three ways to bring it to the phone:**

1. **With a USB cable.** Unlock the phone and plug it into the PC. Tap the USB notification and choose **File transfer**. In
   Windows Explorer open the phone › **Internal storage** › `Download` and drag the game folder there. In the app, tap
   **Choose the game folder** and pick it in `Download`.
2. **In a `.zip`.** On the PC, right-click the folder › **Send to** › **Compressed (zipped) folder** (on Windows 11, also
   **Compress to ZIP file**). Bring the `.zip` by cable as above, or upload it to the cloud and **download it to the phone**: the
   app needs the file on the phone, not in the cloud. In the app, tap **Or choose a .zip or .iso of it**.
3. **With a microSD card**, if your phone has a slot. Copy the folder to the card on the PC, put it in the phone and pick the
   folder on the card. If the app cannot read it there, it tells you so: copy it to `Download` first.

## Speed

Racing with the graphics near the top (133 % resolution) on the Tecno Pova 5, alternating the builds so that the
phone's heat counts the same for both:

| Build | Race |
|---|---|
| Original port, 0.14.19 | about 36 fps |
| The same version with this fork's changes | 45 fps |

NFSU2 Mali 0.14.20-mali.1 carries those changes on 0.14.20 with a profile of its own, and measures at least as fast
as that build (on the starting grid, about 5 % fewer processor cycles per frame).

What makes the difference:

- The game code, the runtime and DXVK are built for ARMv8.2 cores and optimised with a profile recorded while racing (PGO).
- The game's threads wait without asking every millisecond whether it is their turn, and the turn checks cost less.
- Calls to the runtime's own functions take a shorter path.
- The resolution leaves out the camera cutout, which made the picture slightly blurry, and there are supersampling steps
  (117, 125 and 133 %) for sharper text.

## Tested phones

| Phone | Chip and GPU | Android | How it runs | Tested by |
|---|---|---|---|---|
| Tecno Pova 5 | Helio G99, Mali-G57 MC2 | 14 | Smooth: 45 fps racing with the graphics near the top | us |

**Have a budget phone? Try it and [tell us how it runs](https://github.com/iCleyvin/NFSU2-Mali/issues/new/choose), good or bad.**

## Credits and licence

- **[codepdbh](https://github.com/codepdbh)**: the static recompilation, the Android port and its launcher, which this fork keeps.
- **[sp00nznet/pcrecomp](https://github.com/sp00nznet/pcrecomp)**: the recompiler it is built with.
- **[DXVK](https://github.com/doitsujin/dxvk)** (native build) and **[libadrenotools](https://github.com/bylaws/libadrenotools)**.
- Our changes are released under the MIT licence, like the original's own code.

Need for Speed, Underground, EA and all associated materials and trademarks are the property of Electronic Arts Inc.
No game files are distributed here.
