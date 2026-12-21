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
- **Performance meter** in three designs, off at first: **Options**, **Performance meter**.
- **No frame limit** unless you choose one.
- **Its own name, icon and package** (`dev.cleyvin.nfsu2`): it installs beside the original port.

## Install

1. **Install the app.** On the phone, download `NFSU2-Mali.apk` from the [latest release](https://github.com/iCleyvin/NFSU2-Mali/releases/latest)
   and open it. Android warns that it is not from the Play Store: tap **Settings**, turn on **Allow from this source** and go back.
2. **Copy your game to the phone.** On your PC, the game folder is where `SPEED2.EXE` is. Copy that whole folder to the phone,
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
