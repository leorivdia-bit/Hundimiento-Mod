# Hundimiento

Mod para Minecraft 1.21.1 (NeoForge) que hace que los barcos de Sable y Create Aeronautics floten, naveguen, se inunden y se hundan como los de verdad.

## Que hace

- **Navegar**: el casco corta el agua de proa, no resbala de lado y sigue varias esloras por inercia al parar el motor. La proa levanta su ola, mas alta cuanto mas corre, y se tumba un poco en las curvas. La lana de un barco ya no lo frena como si fuera la tela de un globo. Las helices muerden mas dentro del agua y casi no empujan si la popa las levanta. En una curva cerrada pierde un tercio de la velocidad, en poca agua se asienta y corre menos, en rios y lagos cala un poco mas que en el mar, y una mar de fondo muy suave lo mece.
- **Varar**: contra una playa o un banco de arena la proa sube, el roce lo frena y se queda sentado, casi siempre entero. Contra la roca, la proa se destroza.
- **Inundarse**: el agua solo entra por los huecos, pasa de sala en sala y se mueve de banda a banda con el balanceo. Las puertas aguantan un rato y ceden, y con agua detras no se pueden abrir; con unos maderos detras aguantan mucho mas. Si el agua entra en tromba, el aire de debajo aprieta y puede hacer saltar las escotillas. Las bombas de Create sacan el agua de las salas.
- **El corte y el agua**: por donde la chapa se ha ido de su sitio pasa el agua. En el corte de un barco partido las salas se quedan sin pared y entra el mismo mar, y por encima escurren.
- **Agua que corre**: por dentro el agua se porta como un fluido. Pasa por la escotilla, se extiende por el suelo, choca contra la pared y se amontona en la banda baja; donde no ha llegado, el suelo sigue seco. Y empuja: una corriente fuerte arrastra al jugador y hace temblar la camara.
- **Averias**: choques, explosiones bajo el agua, caidas al agua desde alto, incendios con humo, calderas que revientan con el agua fria y polvora que estalla si le llega el fuego. Una carga bajo el agua levanta una columna blanca, y la burbuja golpea el casco varias veces. Al abrir una sala en la que un fuego se ha quedado sin aire, sale una llamarada. De lejos, una explosion se ve antes de oirse.
- **Hundirse**: se apagan las maquinas y despues las luces, todo acaba en el fondo y las salas cerradas revientan por la presion. El mar hierve de espuma donde ha desaparecido, los botes de cubierta se quedan flotando y durante minutos van saltando restos a la superficie. Bajo el agua el color cambia con la profundidad, del turquesa al negro.
- **Partirse**: es raro, como en la realidad. Un barco sano se hunde entero; solo se parte si es larguisimo, si ha perdido casi toda una seccion o si le estalla debajo una carga enorme o el panol de polvora. Si es mas largo que el fondo y toca de proa con la popa todavia fuera del agua, la proa se raja y se queda colgando, como la del Britannic.
- **Chimeneas y mastiles**: las chimeneas se vienen abajo una a una cuando el mar les llega al pie o el barco se tumba; los mastiles aguantan mas y a veces siguen en pie en el pecio. Se reconocen por la forma, no por el bloque.
- **Llegar al fondo**: la arena y el barro no son una pared. El casco se va clavando poco a poco, abre un surco, la arena sale a los lados y se amontona contra la chapa, y se queda enterrado de verdad: mas cuanto mas grande es y mas de punta cae. Debajo de la arena, la roca lo para.
- **Doblarse**: si toca primero con la proa, el casco se dobla mientras se acuesta, bloques incluidos, como la proa del Titanic.
- **Pecios**: se quedan quietos donde caen, tambien si el agua es poco honda y asoma media cubierta, casi siempre de pie y a veces de costado o boca abajo, sueltan tablas y aceite, y con el tiempo se cubren de coral. Siguen teniendo fisicas: si tiras de uno con el baston de Create Aeronautics se despega del fondo, y donde lo sueltes vuelve a caer y a asentarse.
- **El corte**: donde se ha partido, las cubiertas asoman como en una seccion y ceden en rampa hacia fuera, unas sobre otras. Lo que queda suelto cae al fondo y se queda tumbado alrededor.
- **El fondo del mar**: la arena, la grava y el barro del fondo se ven como una superficie seguida, sin escalones, tambien los montones que levanta un casco. Los bloques son los de siempre: solo cambia el dibujo (`fondoLiso` en la configuracion).
- **Con los anos**: los techos de las casetas y las cubiertas altas se comban y algunos se abren, poco a poco y hasta un limite. El casco no se toca, asi que el barco se reconoce siempre. Va a la misma velocidad que el oxido, y con `vejez` a 0 no pasa.
- **Por dentro**: en un pecio se pudre todo lo que no es acero. Primero las telas, las camas y los libros; despues los muebles, las puertas y los tabiques de madera; y de las cubiertas de teca queda la chapa de debajo. Un cofre con cosas dentro no se toca.
- **Ojos de buey**: se abren y se cierran con la mano, se ve a traves de ellos, y abiertos o rotos dejan entrar el agua.
- **Golpes y anos**: un golpe flojo arana o abolla, uno fuerte arranca un trozo y lo que salta es chapa rota. Dos barcos que se rozan se dejan la pintura. El pecio cambia de color muy despacio, cada material a su manera.
- **Por la red y con shaders**: probado en un servidor aparte con dos jugadores, y con Complementary Reimagined, MakeUp y BSL. El paquete de shaders del mod funciona tambien con Distant Horizons.

## Ordenes

| Orden | Para que sirve |
| --- | --- |
| `/hundimiento` | Estado del barco mas cercano |
| `/hundimiento panel` (tecla **H**) | Cuadro de control de averias en pantalla |
| `/hundimiento pronostico` | Si se hunde, y en cuanto tiempo |
| `/hundimiento rajar` | Abre el costado bajo el agua, como el iceberg al Titanic (con trucos) |
| `/hundimiento partir` | Parte el barco por donde mas sufre (con trucos) |
| `/hundimiento ayuda` | Lista de ordenes |

Todo se puede ajustar en Mods > Hundimiento > Configuracion.

## Shaders

En `paquete/` hay un paquete de shaders hecho para el mod: colores vivos, mar turquesa en la orilla y azul mar adentro, reflejos, luz ondulando en el fondo, sombras suaves y charcos con la lluvia. Necesita Iris y Sodium. Se comprime la carpeta `shaders` en un `.zip`, se pone en `shaderpacks` y se elige en Opciones > Video > Paquetes de shaders. Tiene tres calidades.

## Compilar

El `.jar` se compila solo: pestana **Actions** > ultima ejecucion > **Artifacts**. Con una etiqueta en el mensaje del commit se elige que probar: `[compilar]`, `[servidor]`, `[choques]`, `[nuevas]`, `[grandes]` o `[vista]`.
