# MovieStats 1.2

Diario personal de películas para Android: registra lo que ves, cuándo, dónde y con quién, califícalo y descubre tus estadísticas.

Tus registros se guardan **localmente en el teléfono** (Room/SQLite). El catálogo de películas viene de **TMDB** (The Movie Database), que se actualiza con los nuevos estrenos; no hace falta agregarlas a mano.

## Funciones (versión 1.2)

Cinco pestañas: **Catálogo**, **Para ti**, **Por ver**, **Vistas** y **Estadísticas**.

- **Catálogo (TMDB, siempre al día)**: cuadrícula de pósters con la nota de TMDB (escala de 5), con *Más recientes*, *Más populares*, *Próximos estrenos* y *Todas* (carga continua al bajar y varios órdenes). Búsqueda por título (en español, inglés u original), actor o director. Filtros por año, género y **plataforma de streaming** de tu país (solo suscripción o gratis; no aplica al buscar por texto). Los títulos salen en español latino y, si no existe, en inglés. TMDB limita cada lista a 10 000 resultados; combina filtros para llegar a cualquier película.
- **Registro rápido**: al tocar una película eliges calificación (medias estrellas), fecha y medio en un solo paso. Por defecto se guarda **ahora** con fecha y hora; también puedes poner día exacto, mes y año, solo el año o el año de estreno. En streaming eliges la plataforma. Incluye **dónde verla** en tu país (JustWatch vía TMDB; el país se cambia en Ajustes, por defecto Colombia). Los datos que vienen de TMDB no se editan; solo tu nota, tu reseña y tus visualizaciones.
- **Para ti**: recomendaciones personalizadas según tus notas (géneros, décadas, directores, actores y lo que TMDB recomienda a partir de tus favoritas), con porcentaje de afinidad y opción de ocultar.
- **Por ver**: guarda películas para más adelante, con las plataformas donde están; al marcarlas como vistas salen solas.
- **Vistas** (películas vistas): cuadrícula de pósters con búsqueda (título, original/inglés, director, actores, género, lugar) y filtros de favoritas, año, medio, género, década y nota. Varias visualizaciones por película, favoritas y **compartir** una película como imagen (póster, nota, reseña y logo).
- **Colecciones**: las sagas de TMDB se detectan solas. La ficha muestra "Parte de…", cada colección lista todas sus películas con las que ya viste marcadas, y el chip *Colecciones* de Vistas muestra tu progreso por saga.
- **Estadísticas** (todas o por año): películas, visualizaciones, horas y nota media; por mes, año, día de la semana y hora del día; géneros, directores y actores (más vistos y mejor calificados), décadas, países, plataformas de streaming, lugares y medios; años de estreno mejor y peor calificados; distribución de calificaciones. Resumen del año para compartir.
- **Importar desde MoviesFad** (Ajustes): lee los CSV `movies_watched.csv` y `movies_reviews.csv`, con medio, plataforma, hora y fechas parciales. Se puede repetir sin duplicar.
- **Copia de seguridad** (Ajustes): archivo `.zip` con películas, visualizaciones, pósters y Por ver; al restaurar se fusiona sin tocar lo que ya tienes. Opcionalmente, **copia automática semanal** a una carpeta que elijas.
- **Exportar a CSV** desde Estadísticas. **Acerca de** con logo y versión en Ajustes.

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

El workflow de GitHub Actions (`.github/workflows/build.yml`) compila el APK en cada push a `main` y lo publica como *Release* (`MovieStats.apk`). Se puede instalar y actualizar con [Obtainium](https://obtainium.imranr.dev) apuntando a este repositorio.

## Estructura

```
app/src/main/java/com/movistat/app/
├── Tmdb.kt                 Cliente de la API de TMDB
├── Data.kt                 Entidades Room (Movie, Viewing, WatchItem), DAO, migraciones (base de datos v7)
├── Backup.kt               Copia de seguridad en .zip (exportar / restaurar)
├── Importer.kt             Importación de MoviesFad (CSV)
├── Recommender.kt          Recomendaciones de "Para ti"
├── MovistatViewModel.kt    Estado, guardado, Por ver, respaldo, CSV
├── CatalogState.kt         Estado del catálogo (sobrevive al cambiar de pestaña)
├── Stats.kt                Cálculo de estadísticas (lógica pura)
├── MainActivity.kt         Navegación
└── ui/                     Pantallas Compose: Catalog, Recs, Watch, Home, Detail, Collections, Stats…
```

## Ideas pendientes

- Restaurar copias con opción de reemplazar todo y resumen previo.
- Etiquetas propias y avisos de estrenos o de disponibilidad.
- Filtrar estrenos por país.
- Catálogo disponible sin conexión.
