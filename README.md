# Hundimiento

Mod para Minecraft 1.21.1 (NeoForge) que hace que los barcos de Sable y Create Aeronautics floten, naveguen, se inunden y se hundan como los de verdad.

## Que hace

- **Navegar**: el casco corta el agua de proa, no resbala de lado, conserva la arrancada y se tumba un poco en las curvas. Las helices muerden mas dentro del agua y casi no empujan si la popa las levanta.
- **Inundarse**: el agua solo entra por los huecos, pasa de sala en sala y se mueve de banda a banda con el balanceo. Las puertas aguantan un rato y ceden, y con agua detras no se pueden abrir.
- **Agua que corre**: por dentro el agua se porta como un fluido. Pasa por la escotilla, se extiende por el suelo, choca contra la pared y se amontona en la banda baja; donde no ha llegado, el suelo sigue seco. Y empuja: una corriente fuerte arrastra al jugador y hace temblar la camara.
- **Averias**: choques, explosiones bajo el agua, caidas al agua desde alto, incendios con humo, calderas que revientan con el agua fria y polvora que estalla si le llega el fuego.
- **Hundirse**: se apagan las maquinas y despues las luces, todo acaba en el fondo y las salas cerradas revientan por la presion.
- **Partirse**: es raro, como en la realidad. Un barco sano se hunde entero; solo se parte si es larguisimo, si ha perdido casi toda una seccion o si le estalla debajo una carga enorme o el panol de polvora. Si es mas largo que el fondo y toca de proa con la popa todavia fuera del agua, la proa se raja y se queda colgando, como la del Britannic.
- **Chimeneas y mastiles**: las chimeneas se vienen abajo una a una cuando el mar les llega al pie o el barco se tumba; los mastiles aguantan mas y a veces siguen en pie en el pecio. Se reconocen por la forma, no por el bloque.
- **Llegar al fondo**: la arena y el barro no son una pared. El casco se va clavando poco a poco, abre un surco, la arena sale a los lados y se amontona contra la chapa, y se queda enterrado de verdad: mas cuanto mas grande es y mas de punta cae. Debajo de la arena, la roca lo para.
- **Doblarse**: si toca primero con la proa, el casco se dobla mientras se acuesta, bloques incluidos, como la proa del Titanic.
- **Pecios**: se quedan quietos donde caen, casi siempre de pie y a veces de costado o boca abajo, sueltan tablas y aceite, y con el tiempo se cubren de coral.

## Ordenes

| Orden | Para que sirve |
| --- | --- |
| `/hundimiento` | Estado del barco mas cercano |
| `/hundimiento panel` (tecla **H**) | Cuadro de control de averias en pantalla |
| `/hundimiento pronostico` | Si se hunde, y en cuanto tiempo |
| `/hundimiento salas` | Agua y aire de cada sala |
| `/hundimiento partir` | Parte el barco por donde mas sufre (con trucos) |
| `/hundimiento ayuda` | Lista de ordenes |

Todo se puede ajustar en Mods > Hundimiento > Configuracion.

## Compilar

El `.jar` se compila solo: pestana **Actions** > ultima ejecucion > **Artifacts**. Con una etiqueta en el mensaje del commit se elige que probar: `[compilar]`, `[servidor]`, `[choques]`, `[nuevas]`, `[grandes]` o `[vista]`.
