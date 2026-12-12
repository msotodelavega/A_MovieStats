# MoviStat

Diario personal de películas para Android: registra lo que ves, cuándo, dónde y con quién, califícalo y descubre tus estadísticas.

Tus registros se guardan **localmente en el teléfono** (Room/SQLite). El catálogo de películas viene de **TMDB** (The Movie Database), que se actualiza con los nuevos estrenos; no hace falta agregarlas a mano.

## Funciones

- **Catálogo siempre actualizado (TMDB)**: busca cualquier película por título o explora *En cartelera*, *Próximos estrenos* y *Populares*. Al elegir una, la app rellena año, director, reparto, géneros, duración y póster; tú solo agregas fecha, lugar, calificación, etc. También permite agregar manualmente si no la encuentras.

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

## Configurar TMDB (una sola vez)

1. Crea una cuenta gratuita en [themoviedb.org](https://www.themoviedb.org).
2. En *Ajustes → API* solicita una clave de uso personal.
3. En la app, al tocar **+**, pega la *API Key* (o el *Token de acceso de lectura*). Se guarda solo en tu teléfono.

Datos de películas proporcionados por TMDB. Esta app usa la API de TMDB pero no está avalada ni certificada por TMDB.

## Compilar

Requisitos: Android Studio (Ladybug o posterior) o JDK 17 + Android SDK 35.

```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

El workflow de GitHub Actions (`.github/workflows/build.yml`) compila el APK en cada push y lo publica como artefacto de la ejecución.

## Estructura

```
app/src/main/java/com/movistat/app/
├── Tmdb.kt              Cliente de la API de TMDB (búsqueda, cartelera, detalles)
├── Data.kt              Entidades Room (Movie, Viewing), DAO y base de datos
├── MovistatViewModel.kt   Estado, guardado, importación de pósters y exportación CSV
├── Stats.kt             Cálculo de estadísticas (lógica pura)
├── Util.kt              Formato de fechas, géneros, sugerencias
├── MainActivity.kt      Navegación
└── ui/                  Pantallas Compose: Home, Search, Detail, Form, Stats
```

## Ideas pendientes

- Importar el CSV exportado / copia de seguridad.
- Lista de películas por ver (watchlist).
