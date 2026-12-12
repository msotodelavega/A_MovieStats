# Movies FAD

Diario personal de películas para Android: registra lo que ves, cuándo, dónde y con quién, califícalo y descubre tus estadísticas.

Todo se guarda **localmente en el teléfono** (Room/SQLite). No requiere cuenta ni conexión a internet.

## Funciones

- **Registro de películas**: título, año, director, géneros, actores, duración, póster (desde la galería), calificación y reseña.
- **Visualizaciones múltiples**: cada vez que ves una película guardas fecha, lugar, medio (cine / casa / streaming / otro), acompañantes y notas. Las revisiones cuentan.
- **Calificación con medias estrellas** (0.5 a 5) y marcador de favoritas.
- **Sugerencias automáticas** de directores, actores, lugares y acompañantes ya usados, para escribir menos.
- **Búsqueda** por título, director, actor, género o lugar; orden por recientes, calificación, título o año.
- **Estadísticas** (todas o por año):
  - películas, visualizaciones, horas vistas y nota media;
  - visualizaciones por mes o por año;
  - géneros más vistos y **géneros que más te gustan**;
  - directores más vistos y mejor calificados;
  - actores más vistos, lugares y medios;
  - distribución de calificaciones.
- **Exportar a CSV** (desde la pantalla de Estadísticas) para abrirlo en Excel/Sheets.

## Compilar

Requisitos: Android Studio (Ladybug o posterior) o JDK 17 + Android SDK 35.

```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

El workflow de GitHub Actions (`.github/workflows/build.yml`) compila el APK en cada push y lo publica como artefacto de la ejecución.

## Estructura

```
app/src/main/java/com/moviesfad/app/
├── Data.kt              Entidades Room (Movie, Viewing), DAO y base de datos
├── MoviesViewModel.kt   Estado, guardado, importación de pósters y exportación CSV
├── Stats.kt             Cálculo de estadísticas (lógica pura)
├── Util.kt              Formato de fechas, géneros, sugerencias
├── MainActivity.kt      Navegación
└── ui/                  Pantallas Compose: Home, Detail, Form, Stats
```

## Ideas pendientes

- Autocompletar datos y póster desde TMDB (requiere clave de API gratuita).
- Importar el CSV exportado / copia de seguridad.
- Lista de películas por ver (watchlist).
