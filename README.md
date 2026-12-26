# SysUI Tweaks

Módulo Xposed para personalizar el SystemUI de **LineageOS 24 (Android 17)**. Cambia las
animaciones de desbloqueo, añade al bloqueo una píldora con lo que suena y una burbuja con las
notificaciones, y pone una isla alrededor de la cámara con el móvil desbloqueado:

| Parte | Estilos | Ajustes |
|---|---|---|
| Salida del bloqueo | 12 estilos, instantánea, aleatorio y personalizado | duración, intensidad, curva, retraso de las notificaciones, momento del desvanecido |
| Huella y rostro | anillos, hexágonos, onda, resplandor, partículas, confeti, espiral, aleatorio, sin efecto | duración, color, opacidad, tamaño, alcance, cantidad, curva, ocultar el efecto al mantener el dedo |
| PIN y patrón | 7 de conjunto, 4 tecla a tecla, instantánea, aleatorio | duración, intensidad, curva, orden y separación de las teclas |

El estilo **Personalizado** de la salida combina tamaño, desplazamiento, giro, inclinación 3D y
desenfoque. Todo tiene vista previa (también a cámara lenta) y se puede dejar el original.

## Píldora de música

Desactivada por defecto. Muestra entre los dos accesos rápidos del bloqueo lo que reproduce el móvil
(cualquier app con controles multimedia) y puede ocultar el reproductor grande. No reconoce la música
del ambiente, como hace «Now Playing» en los Pixel. En pausa se queda 10 minutos, o lo que se elija.

Tocarla pausa o reanuda. Al deslizarla hacia arriba o mantenerla pulsada crece hasta ser un reproductor
a pantalla completa, con la carátula grande, la barra y los botones sobre el fondo de pantalla borroso.
Deslizarla se puede desactivar y los otros dos gestos se pueden cambiar; el desenfoque, el oscurecido y
la duración están en las opciones avanzadas.

El reproductor sigue al dedo y se puede coger a medio camino. Se cierra deslizando hacia abajo o tocando
la carátula, y deslizando la carátula hacia los lados se cambia de canción.

El fondo del reproductor toma los colores de la carátula, oscurecidos lo que haga falta para que el texto
se lea. Se puede dejar negro.

La píldora y la burbuja comparten material: esmerilado (deja ver borroso el fondo de pantalla, con el borde
iluminado y algo de sombra), liso, o cristal, que además deforma el fondo en los bordes y está en pruebas.
Con el texto en automático, el fondo de las dos se oscurece si el de pantalla es demasiado claro. Con un
fondo animado no se sabe qué hay detrás, y se ven lisas con el borde y la sombra.

Debajo de la huella, el reproductor muestra la letra sincronizada si la hay. La busca la app del módulo
en [LRCLIB](https://lrclib.net), a la que envía el título, el artista y la duración, y solo con el
reproductor abierto. Se puede desactivar. No sale en la vista previa, ni en móviles sin la huella en la
mitad inferior de la pantalla.

El hueco de la píldora es también el del texto de indicaciones («Cargando…»), que se oculta mientras
ella se ve. Los avisos de huella, rostro y seguridad la apartan un momento.

## Burbuja de notificaciones

Desactivada por defecto. Recoge las notificaciones del bloqueo en una burbuja encima de la píldora, con
los iconos de las apps y cuántas más hay, y deja el reloj grande. Sin música, baja al hueco de la
píldora. Cuando llega una notificación, la burbuja se ensancha un momento para decir de quién es. Si su
contenido está oculto en el bloqueo, ahí tampoco se ve.

Al tocarla o deslizarla hacia arriba, la lista sube como una cortina, el reloj se encoge y se puede
seguir desplazando hasta la última. Se cierra arrastrando hacia abajo o tocando fuera. Mientras está
abierta, el icono de la huella se oculta y el sensor no responde.

La lista es la de SystemUI, así que conserva sus gestos y grupos. En la pantalla siempre activa solo
aparecen las que el sistema deja ver ahí: No molestar, por ejemplo, puede ocultar algunas.

## Isla de la cámara

Desactivada por defecto. Con el móvil desbloqueado, el agujero de la cámara se ensancha para contar lo que
está pasando: música, llamadas, temporizadores, grabaciones de pantalla, descargas y la linterna, con su
intensidad. También avisa un momento al empezar a cargar, al conectar unos auriculares y al cambiar el
timbre, no molestar o el modo avión. Si hay dos cosas, la menos importante se separa en un círculo. Cada una
se puede quitar.

Al tocarla se abre en una tarjeta debajo de la cámara, con los controles de la música o los botones de la
notificación; se cierra deslizando hacia arriba o tocando fuera. Mantenerla pulsada, o tocar la tarjeta, abre
la app. Deslizar hacia abajo desde la isla sigue abriendo el panel. No sale en horizontal, a pantalla
completa, ni para la app que ya se tiene delante.

Las notificaciones que Android enseñaría como aviso caen de la isla como una gota, con sus botones, y se puede
responder sin salir de donde se esté. Se recogen solas a los cinco segundos o deslizando hacia arriba. Las
llamadas entrantes esperan hasta que se contestan; al deslizarlas se quedan en la isla, sonando.

Android decide qué merece un aviso, como siempre, y lo sigue enseñando él cuando la isla no puede: con el
móvil bloqueado o en horizontal, con el panel abierto, al compartir pantalla, y las alarmas.

La barra de estado le hace sitio, y los avisos de Android que repetiría se quitan mientras se ve. Los de
compartir o enviar la pantalla se quedan siempre.

Es una ventana del propio SystemUI: no necesita permisos, ni servicio, ni una notificación fija. La idea
y la forma de moverse vienen de Droidbubble, de [droidtools](https://github.com/Velocity081/droidtools): mismos
tiempos y rebotes; el código es propio.

## App de ajustes

Cada parte tiene su pestaña, con una vista previa que usa el mismo código que SystemUI; tocarla la repite. La
píldora tiene tres aspectos listos (Sobrio, Cristal y Vivo), que después se pueden retocar.

La vista previa lleva el fondo de pantalla del bloqueo. Como la app no puede leerlo, se lo entrega el módulo
mientras está abierta. No se guarda ni sale del móvil.

## Vibración

La píldora, la burbuja y la isla vibran un poco cuando pasa algo: al llegar al punto en que soltar ya abre o
cierra, en las dos puntas de la barra de progreso, al cambiar de canción deslizando y al abrir la isla. Se
puede apagar en las opciones avanzadas, y respeta el ajuste de vibración al tocar de Android.

## Instalar

1. Hace falta root y [Vector](https://github.com/JingMatrix/Vector) 2.1 o posterior (el sucesor de
   LSPosed; versiones anteriores no admiten Android 17).
2. Instala el APK y activa el módulo en Vector para **Interfaz del sistema**.
3. Reinicia el móvil. Después, los cambios de ajustes se aplican en el siguiente desbloqueo.

En el registro de Vector, cada parte escribe `SysuiTweaks: activo: …` o `NO disponible en esta
versión: …`, y cada cambio de ajustes, `ajustes leídos: …`. La app indica arriba si SystemUI responde.

Tras actualizar el módulo no hace falta reiniciar el móvil: abre la app y pulsa **Reiniciar
SystemUI**. Lo hace el propio módulo; si no está cargado o es anterior a 0.3.0, la app pide root.

Si SystemUI entrase en bucle de reinicios, desactiva el módulo en Vector o arranca en
modo seguro de Magisk/KernelSU.

## Cuándo se mantiene la animación original

- Salida del bloqueo: al deslizar (la guía el dedo), al desbloquear con la pantalla apagada o en
  AOD (el sistema retira el bloqueo en el acto), con el panel abierto, al tocar una notificación
  y tras poner el PIN (ahí actúa el efecto de PIN y patrón).
- Contraseña: su animación va unida al cierre del teclado.
- Con un estilo de salida propio, los iconos del launcher entran como una ventana normal, sin su
  animación escalonada.

## Compilar

Requiere JDK 17+ y el SDK de Android 36.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # deja capturas de los efectos en app/build/previews
```

El APK pasa por R8 para quitar de Material lo que no se usa, porque SystemUI carga todo su código en memoria.
Lo de `dev.sysuitweaks` se queda como está (`app/proguard-rules.pro`). Las pruebas no pasan por R8: tras
cambiar algo de la app de ajustes, ábrela en un móvil o en el emulador.

## Para añadir un ajuste

Se declara una sola vez en `Prefs.java` (clave, límites y cuándo se muestra); la app crea el control
y SystemUI lo recibe sin más cambios.

## Para añadir o arreglar hooks

LineageOS compila SystemUI con R8, que elimina o integra muchos métodos: **que algo exista en el
código fuente no significa que exista en el móvil**. Por ejemplo, `startUnlockedRipple()` e
`isKeyguardGoingAway()` no están en la build. Comprueba siempre los nombres con `dexdump` sobre
`/system_ext/priv-app/SystemUI/SystemUI.apk`.

Los actuales están comprobados en `lineage-24.0-20261223-nightly-akita`; el reproductor completo y la
burbuja, en `lineage-24.0-20261215-nightly-tegu`. Los dobles de `app/src/test/java/com/android` imitan
esas builds.
