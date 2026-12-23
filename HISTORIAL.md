# Historial

## 2026-12-23 — Versión 1.0
- Creada. Kotlin + Jetpack Compose, con las mismas versiones que JustSipIt (AGP 8.13.2, Kotlin 2.2.21, Gradle 8.14.3, minSdk 26, targetSdk 36). Room 2.8.4 con KSP.
- **GPS:** `LocationManager` de Android, sin Google Play Services, una lectura por segundo.
- **Grabación:** servicio en primer plano de tipo `location`. Al empezar siempre con la app a la vista, basta el permiso «mientras se usa». `START_NOT_STICKY`, porque Android no permite relanzar un servicio de ubicación en segundo plano.
- **Datos:** cada punto se guarda al momento junto con los totales. Si la app muere, la actividad se recupera al volver a abrirla.
- **Filtro del GPS** (`Calculos.kt`): descarta precisión peor de 25 m y saltos de más de 12 m/s (caminando, 5). Tras 5 saltos seguidos sigue desde el punto nuevo sin sumar el salto. Ignora movimientos menores de 4–10 m, según la precisión, y los de menos de 20 m si la velocidad es casi 0. El punto de referencia no se mueve al ignorar, así que un avance lento se acaba contando.
- **Ritmo actual:** media de los últimos 20 s.
- **Mapa:** MapLibre (variante OpenGL, la más compatible) con OpenFreeMap. Si no carga, fondo liso.
- Compilada, con pruebas JUnit de los cálculos y lint. **Pendiente: probarla en un móvil real y ajustar los filtros.**
