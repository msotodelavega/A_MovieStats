# MoviStats

Diario personal de películas para Android: registra lo que ves, cuándo, dónde y con quién, califícalo y descubre tus estadísticas.

Tus registros se guardan **localmente en el teléfono** (Room/SQLite). El catálogo de películas viene de **TMDB** (The Movie Database), que se actualiza con los nuevos estrenos; no hace falta agregarlas a mano.

## Funciones

Cuatro pestañas: **Catálogo**, **Por ver**, **Mis películas** y **Estadísticas**.

- **Catálogo (TMDB, siempre al día)**: cuadrícula de pósters con *Más recientes*, *Más populares*, *Próximos estrenos* y *Todas* (carga continua al bajar, con orden A→Z, Z→A, populares, mejor calificadas…). Búsqueda por título, actor o director y filtros por año y género. TMDB limita cada lista a 10 000 resultados; combina filtros para llegar a cualquier película. Al tocar una película: calificar, fecha y medio (cine / streaming / televisión / disco / otro) en un solo paso, o ver su ficha completa en TMDB.
- **Por ver**: guarda películas del catálogo para más adelante; al marcarlas como vistas salen solas de la lista.
- **Mis películas**: lo que has visto, con búsqueda, filtros (favoritas, año, medio), calificación con medias estrellas, varias visualizaciones por película y favoritas.
- **Estadísticas** (todas o por año): películas, visualizaciones, horas y nota media; visualizaciones por mes/año; géneros, directores y actores (más vistos y mejor calificados); décadas, duración, países; años de estreno mejor y peor calificados; lugares y medios; distribución de calificaciones.
- **Copia de seguridad** (Catálogo → ajustes): un archivo `.zip` con películas, visualizaciones, pósters y Por ver. Al restaurar se fusiona sin tocar lo que ya tienes.
- **Exportar a CSV** desde Estadísticas.

## Configurar TMDB (una sola vez)

1. Crea una cuenta gratuita en [themoviedb.org](https://www.themoviedb.org).
2. En *Ajustes → API* solicita una clave de uso personal.
3. En la app (pestaña Catálogo), pega la clave. Se recomienda el *Token de acceso de lectura* (empieza con `eyJ`). Se guarda solo en tu teléfono.

Datos de películas proporcionados por TMDB. Esta app usa la API de TMDB pero no está avalada ni certificada por TMDB.

## Compilar

Requisitos: Android Studio (Ladybug o posterior) o JDK 17 + Android SDK 35.

```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

El workflow de GitHub Actions (`.github/workflows/build.yml`) compila el APK en cada push a `main` y lo publica como *Release* (`MoviStats.apk`). Se puede instalar y actualizar con [Obtainium](https://obtainium.imranr.dev) apuntando a este repositorio.

## Estructura

```
app/src/main/java/com/movistat/app/
├── Tmdb.kt                 Cliente de la API de TMDB
├── Data.kt                 Entidades Room (Movie, Viewing, WatchItem), DAO, migraciones
├── Backup.kt               Copia de seguridad en .zip (exportar / restaurar)
├── MovistatViewModel.kt    Estado, guardado, Por ver, respaldo, CSV
├── CatalogState.kt         Estado del catálogo (sobrevive al cambiar de pestaña)
├── Stats.kt                Cálculo de estadísticas (lógica pura)
├── MainActivity.kt         Navegación
└── ui/                     Pantallas Compose: Catalog, Watch, Home, Detail, Form, Stats…
```

## Ideas pendientes

- Filtrar estrenos por país.
- Catálogo disponible sin conexión.
