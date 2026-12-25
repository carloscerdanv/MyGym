# MyGym

App personal de Android para llevar el entrenamiento de gimnasio con el mínimo de fricción.

## Qué hace

- **Entreno de hoy**: plan por días, ejercicios con series, repeticiones, RIR, descanso y peso. Se marcan como hechos y se ajusta el peso con ±0,5 kg.
- **Calendario**: vista de mes y año, colores y letras por categoría (Fuerza, Cardio, HIIT, Actividad), estadísticas y rachas. Doble toque en un día para añadir una actividad extra.
- **Widgets**: entreno de hoy (con cambio de día y checks) y temporizador de descanso con 4 tiempos configurables.
- **Temporizador**: servicio en primer plano con cuenta atrás en la notificación, y aviso con sonido y vibración al terminar.
- **Notificación** opcional del entreno del día.
- **Exportar / importar JSON**: permite editar el plan con una IA (incluye un prompt listo para pegar) o hacer copia de seguridad con el historial.
- **Copia de seguridad**: una copia diaria (`mygym-AAAA-MM-DD.json`, se conservan las 7 últimas) en una carpeta que eliges, por ejemplo de Google Drive, con aviso en pantalla si falla o lleva días sin hacerse. Se restaura desde el mismo diálogo. Opcionalmente, la misma copia diaria se sube a tu proyecto de Supabase (tabla `mygym_backups`, SQL en `supabase/mygym_setup.sql`; se conservan las 7 últimas y se restaura desde el mismo diálogo). Además, reglas de Auto Backup de Android para plan, historial y ajustes.
- **Accesibilidad**: las categorías se distinguen por color, letra y forma; botones de al menos 44 dp.

## Estructura

| Ruta | Contenido |
|---|---|
| `android/` | Proyecto Gradle (Kotlin, Jetpack Compose, Glance) |
| `preview/` | Maquetas HTML del diseño (`MyGym-preview-v2.html` es la versión vigente) |
| `Training.html` | Plan de entrenamiento original |

Código principal en `android/app/src/main/java/com/mygym/app/`: `data/` (modelos, JSON, almacenamiento), `surfaces/` (notificación, temporizador), `widget/` y `ui/` (pantallas Compose).

## Compilar

Requisitos: JDK 17+ y Android SDK (platform 35, build-tools 35.0.0).

```bash
cd android
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew assembleDebug
# APK: android/app/build/outputs/apk/debug/app-debug.apk
```

Instalar en un móvil con depuración USB:

```bash
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

## Estado

Compila y pasa lint sin errores. Aún falta probarlo en un dispositivo real (permiso de notificaciones, widgets, sonido y vibración del temporizador). Los widgets deben añadirse manualmente desde el launcher.
