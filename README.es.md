# Need for Speed: Underground 2 — NFSU2 Mali, port nativo de Android para móviles de gama baja

<img src="android/app/src/main/res/drawable/icono.png" width="128" alt="Icono de la app">

[English](README.md) · **Español** · [descargar](https://github.com/iCleyvin/NFSU2-Mali/releases/latest)

**Un fork a medida para dispositivos de gama baja.** Está hecho sobre **NFSU2 Android Evolved**
([codepdbh/nfsu2-recompiled](https://github.com/codepdbh/nfsu2-recompiled)), la recompilación estática del juego de PC a
código nativo que llegó primero y hace todo el trabajo difícil. Gracias, codepdbh. Si tu móvil no es de gama baja, prueba
primero el original. No oficial: Need for Speed y Underground son marcas de Electronic Arts, que no tiene nada que ver con este
proyecto.

**Necesitas tu propia copia del juego de PC.** En este repositorio no hay nada del juego: ni datos, ni ejecutable, ni código
traducido. La app lleva el programa del juego traducido para móviles; sin los archivos de tu copia no hace nada.

Teléfono de pruebas: Tecno Pova 5 (Helio G99, Mali-G57 MC2, 8 GB, Android 14), con la imagen enviada a un GamePad de
Wii U a 854x480.

## Qué cambia este fork

- **La app prepara tu copia ella sola.** Eliges la carpeta del juego (o un `.zip` o `.iso` de ella) y el idioma: la app comprueba
  `SPEED2.EXE` y copia a su propia carpeta solo lo que usa el juego. Ya no pide acceso a todos tus archivos.
- **Más rápido en móviles modestos**, con cada cambio medido en el Helio G99 (ver abajo).
- **Medidor de rendimiento** con tres diseños y tres tamaños, apagado al principio: **Opciones**, **Medidor de rendimiento** y **Tamaño del medidor**. Si el juego se congela, marca 0 en rojo.
- **Lugar del medidor**: **Opciones**, **Lugar del medidor**. Cualquiera de nueve sitios, o **Donde yo lo deje** para
  arrastrarlo con el dedo en una pantalla como la del juego. La línea va arriba, abajo o a la altura a la que la
  arrastres. Nunca le quita un toque al juego y se aparta de los controles táctiles.
- **Sin límite de fps** salvo que elijas uno.
- **Nombre, icono y paquete propios** (`dev.cleyvin.nfsu2`): se instala al lado del port original.

## Instalar

1. **Instala la app.** En el teléfono, descarga `NFSU2-Mali.apk` de la [última versión](https://github.com/iCleyvin/NFSU2-Mali/releases/latest)
   y ábrelo. Android avisa de que no viene de la Play Store: toca **Ajustes**, activa **Permitir de esta fuente** y vuelve.
2. **Copia tu juego al teléfono.** En tu PC, la carpeta del juego es la que tiene `SPEED2.EXE` (dónde está, qué llevar y cómo,
   paso a paso: [Si ya tienes el juego instalado en tu PC](#si-ya-tienes-el-juego-instalado-en-tu-pc)). Copia esa carpeta entera al
   teléfono, por ejemplo a `Download`, o haz un `.zip` de ella y copia ese. Con un cable USB: desbloquea el teléfono, toca el
   aviso del USB y elige **Transferir archivos**.
3. **Abre NFSU2 Mali**, toca **Elegir la carpeta del juego** (u **O elegir un .zip o .iso de ella**), elige el idioma y tu copia. La app
   la comprueba y copia lo que usa el juego. Tarda unos minutos, una sola vez. Si algo falla, dice
   exactamente qué y qué hacer. Una imagen de disco (`.iso`, `.bin`, `.mdf`, `.nrg`) tiene que llevar la carpeta del juego
   instalado: un disco con el instalador del juego (el original o un repack) no sirve tal cual; instala antes el juego en un PC
   con Windows.
4. **Toca JUGAR.** Ya puedes borrar la copia de `Download`.

| Necesita | |
|---|---|
| Android | 10 o más nuevo |
| Procesador | ARMv8.2 de 64 bits, de 2018 en adelante, aproximadamente (Cortex-A55, A76 o más nuevo). Con uno anterior la app te lo dice, y el que te sirve es el port original |
| Gráficos | Vulkan 1.1. Hecho para Mali; las demás van como en el original |
| El juego | Versión 1.2 de PC: `SPEED2.EXE` de 4 800 512 bytes |
| Espacio libre | unos 2 GB para el juego, más tu copia mientras se instala |

**Las partidas y los mods** viven en la carpeta de la app, `Android/data/dev.cleyvin.nfsu2/files/game`, a la que llegas desde
un PC por USB. Los mods van en su carpeta `mods`, como en el original.

## Si ya tienes el juego instalado en tu PC

**Dónde está la carpeta.** Suele estar en `C:\Program Files (x86)\EA GAMES\Need for Speed Underground 2` (en un Windows de
32 bits, `C:\Program Files\EA GAMES\Need for Speed Underground 2`). Si la instalaste en otro sitio, la forma segura de llegar:
clic derecho en el acceso directo del juego › **Abrir la ubicación del archivo**. Es la carpeta que tiene `SPEED2.EXE`.

**Comprueba que tu versión sirve.** Clic derecho en `SPEED2.EXE` › **Propiedades**. En **Tamaño** tiene que poner
**4,57 MB (4.800.512 bytes)**: es la versión 1.2. Si pone otra cosa, tu juego es la 1.0 o la 1.1: instala en el PC el parche
oficial 1.2 de EA y vuelve a mirarlo. Un `SPEED2.EXE` modificado (no-CD, de un repack) tampoco sirve: la app lo rechaza y te
dice por qué.

**Qué hay que llevar.** Lo más fácil es copiar **la carpeta entera** (unos 1,9 GB; Windows la muestra como 1,72 GB): la app se
queda sola con lo que usa el juego y descarta el resto. Lo que usa es esto:

| | Ocupa, más o menos |
|---|---|
| `SPEED2.EXE`, el juego | 4,6 MB |
| Las carpetas `CARS`, `TRACKS`, `MOVIES`, `SDATA`, `FRONTEND`, `NIS`, `GLOBAL`, `SOUND`, `LANGUAGES`, `CREDITS` y `SUBTITLES` (sin ellas no arranca) | 1,8 GB, casi todo en `CARS` y `TRACKS` |
| `memcard`, con los textos de los idiomas | 12 KB |
| `server.dll` y `server.cfg`, para crear carreras LAN (sin ellos puedes unirte a una, pero no crearla) | 290 KB |

No hacen falta, y la app no los copia aunque estén: el desinstalador (`unins…`), los iconos (`.ico`), los accesos directos, los
`.bat` y los idiomas que no elijas (se guardan el tuyo y el inglés). `00000000.016` y `00000000.256` no los lee el juego: da igual
que vayan. **Tus partidas del PC no se pasan así**: Windows no las guarda en la carpeta del juego, así que en el teléfono empiezas
una partida nueva.

**Otro idioma más tarde**: elígelo en **Opciones**, **Idioma**. La app copia solo su archivo de la copia con la que preparaste el
juego; si esa copia ya no está, te la vuelve a pedir (la carpeta, un `.zip` o la `.iso`) y te dice por qué.

**Espacio.** Unos 2 GB para la copia que pasas al teléfono y otros 2 GB para el juego que prepara la app. Cuando la app diga que
el juego está listo, puedes borrar la copia.

**Tres formas de pasarla al teléfono:**

1. **Por cable USB.** Desbloquea el teléfono y conéctalo al PC. Toca el aviso del USB y elige **Transferir archivos**. En el
   Explorador de Windows abre el teléfono › **Almacenamiento interno** › `Download` y arrastra ahí la carpeta del juego. En la app,
   toca **Elegir la carpeta del juego** y elígela en `Download`.
2. **En un `.zip`.** En el PC, clic derecho en la carpeta › **Enviar a** › **Carpeta comprimida (en zip)** (en Windows 11, también
   **Comprimir en archivo ZIP**). Pasa el `.zip` por cable como arriba, o súbelo a la nube y **descárgalo al teléfono**: la app
   necesita el archivo en el teléfono, no en la nube. En la app, toca **O elegir un .zip o .iso de ella**.
3. **Con una tarjeta microSD**, si tu teléfono tiene ranura. Copia la carpeta a la tarjeta en el PC, ponla en el teléfono y elige
   la carpeta en la tarjeta. Si la app no puede leerla ahí, te lo dice: cópiala antes a `Download`.

## Velocidad

En carrera con los gráficos casi al máximo (resolución al 133 %) en el Tecno Pova 5, alternando las versiones para que
el calor del teléfono cuente igual para las dos:

| Versión | Carrera |
|---|---|
| Port original, 0.14.19 | unos 36 fps |
| La misma versión con los cambios de este fork | 45 fps |

NFSU2 Mali 0.14.20-mali.1 lleva esos cambios sobre la 0.14.20, con un perfil propio, y mide al menos igual de rápido
que esa versión (en la parrilla de salida, un 5 % menos de ciclos de procesador por imagen).

De dónde sale la diferencia:

- El código del juego, el runtime y DXVK se compilan para núcleos ARMv8.2 y se optimizan con un perfil grabado en carrera (PGO).
- Los hilos del juego esperan sin preguntar cada milisegundo si les toca, y comprobar el turno cuesta menos.
- Las llamadas a las funciones del propio runtime van por un camino más corto.
- La resolución descuenta el hueco de la cámara, que dejaba la imagen algo borrosa, y hay pasos de supermuestreo
  (117, 125 y 133 %) para un texto más nítido.

## Móviles probados

| Móvil | Procesador y GPU | Android | Cómo va | Probado por |
|---|---|---|---|---|
| Tecno Pova 5 | Helio G99, Mali-G57 MC2 | 14 | Fluido: 45 fps en carrera con los gráficos casi al máximo | nosotros |

**¿Tienes un móvil de gama baja? Pruébalo y [cuéntanos cómo te va](https://github.com/iCleyvin/NFSU2-Mali/issues/new/choose), bien o mal.**

## Créditos y licencia

- **[codepdbh](https://github.com/codepdbh)**: la recompilación estática, el port de Android y su lanzador, que este fork conserva.
- **[sp00nznet/pcrecomp](https://github.com/sp00nznet/pcrecomp)**: el recompilador con el que está hecho.
- **[DXVK](https://github.com/doitsujin/dxvk)** (versión nativa) y **[libadrenotools](https://github.com/bylaws/libadrenotools)**.
- Nuestros cambios se publican con licencia MIT, como el código propio del original.

Need for Speed, Underground, EA y todos sus materiales y marcas asociadas son propiedad de Electronic Arts Inc.
Aquí no se distribuye ningún archivo del juego.
