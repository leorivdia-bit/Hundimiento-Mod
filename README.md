# Hundimiento

Mod para Minecraft 1.21.1 (NeoForge) que hace que los barcos de Sable y Create Aeronautics floten, naveguen, se inunden y se hundan como los de verdad.

## Que hace

- **Navegar**: el casco corta el agua de proa, no resbala de lado, conserva la arrancada y se tumba un poco en las curvas.
- **Inundarse**: el agua solo entra por los huecos y pasa de sala en sala. Las puertas aguantan un rato y ceden, y con agua detras no se pueden abrir.
- **Averias**: choques, icebergs, minas, torpedos, caidas al agua desde alto, incendios con humo, calderas que revientan con el agua fria y polvora que estalla si le llega el fuego.
- **Hundirse**: se apagan las maquinas y despues las luces, el casco se dobla antes de partirse, las dos mitades acaban en el fondo y las salas cerradas revientan por la presion.
- **Pecios**: el barco se arruga al tocar fondo, deja su huella en la arena, suelta tablas y aceite, y con el tiempo se cubre de coral. Con globos de aire se puede devolver a la superficie.

## Ordenes

| Orden | Para que sirve |
| --- | --- |
| `/hundimiento` | Estado del barco mas cercano |
| `/hundimiento panel` (tecla **H**) | Cuadro de control de averias en pantalla |
| `/hundimiento pronostico` | Si se hunde, y en cuanto tiempo |
| `/hundimiento huecos` / `salas` | Por donde entra el agua y como va cada sala |
| `/hundimiento averia iceberg\|torpedo\|mina\|roca\|fuego` | Provoca una averia |
| `/hundimiento partir` / `reparar` / `achicar` | Parte el barco, lo repara o le saca el agua |
| `/hundimiento reflotar` | Saca un pecio a la superficie con globos de aire; otra vez, los suelta |
| `/hundimiento velocidad <n>` | Velocidad de la inundacion: 1 es la real |
| `/hundimiento ayuda` | Lista completa |

Todo se puede ajustar en Mods > Hundimiento > Configuracion.

## Compilar

El `.jar` se compila solo: pestana **Actions** > ultima ejecucion > **Artifacts**. Con una etiqueta en el mensaje del commit se elige que probar: `[compilar]`, `[servidor]`, `[choques]`, `[nuevas]`, `[grandes]` o `[vista]`.
