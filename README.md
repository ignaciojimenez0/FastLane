# FastLane

App de Android para registrar carreras y caminatas: recorrido, distancia, tiempo, ritmo y parciales por km. Sin cuentas ni anuncios.

## Instalar
1. Abre la carpeta `fastlane` en Android Studio y espera a que termine de sincronizar.
2. Conecta el móvil con la depuración USB activada y pulsa ▶.

Necesita Android 8 o superior y un móvil de 64 bits.

## Usar
1. Elige **Correr** o **Caminar**. La primera vez, acepta la ubicación **precisa** («mientras se usa la app») y las notificaciones.
2. Espera a que ponga **GPS listo** y pulsa **Empezar**.
3. Puedes apagar la pantalla: sigue grabando, con una notificación fija desde la que también se pausa.
4. Para acabar, **mantén pulsado** «Mantén para terminar» durante 1 segundo. Se abre el resumen.

En **Historial** están todas las actividades y los km de la semana (de lunes a domingo). Para borrar una, ábrela y pulsa la papelera.

## GPS o por calles
En el resumen de cada actividad puedes elegir:
- **GPS:** los puntos tal como se grabaron. Mejor para campo, parques o pistas.
- **Por calles:** la ruta se ajusta a las calles y caminos de OpenStreetMap. La primera vez necesita internet. Donde no hay calles, se quedan los puntos del GPS.

La distancia, el ritmo, los parciales, el historial y los km de la semana usan la opción que dejes elegida. Los puntos del GPS no se borran nunca.

Si alguna calle no es la correcta, pulsa **Retocar**, acerca el mapa y arrastra la línea hasta su sitio. También puedes mover la salida, la llegada y los puntos que ya hayas colocado (círculos blancos).

## Datos y privacidad
- Los recorridos se guardan solo en el móvil. No se incluyen en la copia en la nube de Google, pero sí pasan al cambiar de móvil por transferencia directa. **Si desinstalas la app, se pierden.**
- Al usar «Por calles» se descargan las calles en cuadrículas de alrededor de 1 km de servidores públicos de OpenStreetMap (Overpass), que ven qué zona se pide, pero no el recorrido. El ajuste se hace en el móvil.
- El mapa se descarga de [OpenFreeMap](https://openfreemap.org) (datos de OpenStreetMap), que recibe qué zona del mapa se pide. Sin internet se graba igual; si el mapa no está descargado, se ve la ruta sobre fondo liso.

## Si algo va mal
- **Se corta con la pantalla apagada:** Ajustes → Aplicaciones → FastLane → Batería → Sin restricciones.
- **La app se cerró a mitad:** al volver a abrirla, la actividad aparece en el historial con lo grabado hasta entonces (salvo si no llegó a 10 m).

## Posibles mejoras
Voz cada km, pausa automática, exportar GPX y desnivel (la altitud ya se guarda).
