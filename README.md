# Hundimiento

Mod para Minecraft 1.21.1 (NeoForge) que hace que los barcos de Sable y Create Aeronautics floten, naveguen, se inunden y se hundan como los de verdad.

## Que hace

- **Navegar**: el casco corta el agua de proa, no resbala de lado, conserva la arrancada y se tumba un poco en las curvas.
- **Inundarse**: el agua solo entra por los huecos y pasa de sala en sala. Las puertas aguantan un rato y ceden, y con agua detras no se pueden abrir.
- **Averias**: choques, explosiones bajo el agua, caidas al agua desde alto, incendios con humo, calderas que revientan con el agua fria y polvora que estalla si le llega el fuego.
- **Hundirse**: se apagan las maquinas y despues las luces, el casco se dobla antes de partirse, las dos mitades acaban en el fondo y las salas cerradas revientan por la presion.
- **Pecios**: el barco se arruga al tocar fondo, deja su huella en la arena, suelta tablas y aceite, y con el tiempo se cubre de coral.

## Ordenes

| Orden | Para que sirve |
| --- | --- |
| `/hundimiento` | Estado del barco mas cercano |
| `/hundimiento panel` (tecla **H**) | Cuadro de control de averias en pantalla |
| `/hundimiento pronostico` | Si se hunde, y en cuanto tiempo |
| `/hundimiento salas` | Agua y aire de cada sala |
| `/hundimiento partir` | Parte el barco por el centro (con trucos) |
| `/hundimiento ayuda` | Lista de ordenes |

Todo se puede ajustar en Mods > Hundimiento > Configuracion.

## Compilar

El `.jar` se compila solo: pestana **Actions** > ultima ejecucion > **Artifacts**. Con una etiqueta en el mensaje del commit se elige que probar: `[compilar]`, `[servidor]`, `[choques]`, `[nuevas]`, `[grandes]` o `[vista]`.
