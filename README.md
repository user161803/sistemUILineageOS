# SysUI Tweaks

Módulo Xposed para personalizar el SystemUI de **LineageOS 24 (Android 17)**. Cambia las
animaciones de desbloqueo y añade una píldora con lo que suena:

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

Al tocar la carátula, la píldora crece hasta ser un panel con los controles completos. Queda debajo
de la huella, en lugar de los accesos rápidos, o encima si no cabe. Se cierra al tocar fuera o en la
carátula grande. Su tamaño, ancho, redondeo, opacidad y duración están en las opciones avanzadas. Tocar el texto pausa o reanuda.

Ese hueco es también el del texto de indicaciones («Cargando…»), que se oculta mientras se ve la
píldora. Los avisos de huella, rostro y seguridad la apartan un momento.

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

## Para añadir un ajuste

Se declara una sola vez en `Prefs.java` (clave, límites y cuándo se muestra); la app crea el control
y SystemUI lo recibe sin más cambios.

## Para añadir o arreglar hooks

LineageOS compila SystemUI con R8, que elimina o integra muchos métodos: **que algo exista en el
código fuente no significa que exista en el móvil**. Por ejemplo, `startUnlockedRipple()` e
`isKeyguardGoingAway()` no están en la build. Comprueba siempre los nombres con `dexdump` sobre
`/system_ext/priv-app/SystemUI/SystemUI.apk`.

Los actuales están comprobados en `lineage-24.0-20261223-nightly-akita`. Los dobles de
`app/src/test/java/com/android` imitan esa build.
