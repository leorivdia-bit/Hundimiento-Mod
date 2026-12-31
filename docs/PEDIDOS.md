
## 30-12, por la mañana (jugando con la 3.0.0 en el transatlántico)
- [x] «no entra el agua»: solo se mandaban a pantalla las 64 entradas más fuertes; ahora las cercanas van primero.
- [x] 769 objetos tirados (macetas, velas...) que hundían los FPS: se rompen sin soltar objeto (Spill).
- [x] Cofres y camas del pecio, 42 ms por fotograma: solo se mira su centro (Warp.middle).
- [x] Doblez rápido, de una pasada y sin escalones (Bend), en el punto más débil (Girder.weakest), también de costado y con rasgadura.
- [x] En fondo blando no se mueven bloques columna a columna (Landing/Scars.landing con sunk).
- [x] Golpes: abolladuras compuestas, sin trozos cuadrados ni manchas repetidas (Wear, Strain.Shove, GASH).
- [x] «levita»: un trozo cortado se suelta al momento (Severed).
- [x] Mástiles tiesos en el aire con el casco tumbado (Masts.LYING).
- [x] Cascadas con aire: blanquecinas y transparentes (chorro.fsh, agua.fsh curtain).
- [ ] Comprobar todo lo anterior en el juego, con el gigante hasta el fondo.
- [ ] +60 FPS estables: medir otra vez con su zip de F3+L.
- [ ] Mejorar las físicas de hundimiento y de entrada de agua, y volver a medirlas contra las fórmulas y los casos reales.
- [ ] Rotura del casco: cubiertas finas apiladas, tiras de chapa, interior oscuro.

## 31-12, por la tarde
- [ ] «mira los resultados, y ten criterio propio, tiene que ser 99,99% realista, y lo más importante, bonito» (grabado a fuego).
- [ ] Capturas de Minecraft con algo implementado de verdad, no gráficas ni dibujos de fuera.
- [ ] 3.1.0 «normalita» cuanto antes.
- [ ] Después de la 3.1.0: rehacer TODOS los bloques de casco. Los de ahora son «HORROROSOS, feísimos y 0 % realistas». Partir de fotos de barcos reales; enseñar una familia en el juego y esperar a que le guste antes de hacer el resto.
- [ ] «no añadas solo bloques, añade lo que quieras, tú decides»: piezas con forma (ojos de buey, barandillas, escaleras, ventiladores, pescantes, anclas, chimeneas), interiores, luces por zonas, pecio con cables y muebles volcados. Lo de DESCARTADO.md sigue fuera.
- [ ] Los restos de detrás de la bola (láminas) no son realistas: confeti y dientes cuadrados. 50 m de grieta para un agujero de 2 m. La chapa tiene que salir en una o dos lenguas enrolladas; arreglar cómo avanza la grieta en Shell, no el dibujo.
- [ ] La caseta aplastada parece plastilina (tnt_doblandose.png): arrugas afiladas y cristales que saltan. Para la 3.1.0 se conforma.
- [ ] Siempre que se grabe un hundimiento, grabar también el choque con el fondo: es su parte favorita.
- [ ] Versión final de todo: rendimiento espectacular. 60 FPS o más en su portátil con el Transatlántico y shaders, sin congelaciones, pecio quieto casi gratis; medido con sus F3+L.
- [ ] «la física de destrucción actual es una mierda, sobre todo la de doblarse y arrugarse»: prioridad tras la 3.1.0. Láminas finas donde se rompe el casco; pliegues secos entre cuadernas, no goma ni plastilina.
- [ ] «ve mandándome versiones jugables del mod, no esperes a la final» (anula el «todo de golpe» de antes). Plan: 3.2.0 primera familia de bloques; 3.3.0 arrugas de verdad.
- [ ] Trozos de acero arrancados que suben flotando tras tocar fondo. Nubes de lodo pixeladas. Franjas del pecio sin envejecer con corte recto.

## 31-12-2026, 18:19-18:25: probando la 3.1.0 (todo entra en la 3.2.0)
Capturas en /mnt/user-data/uploads: 1e26356f, b1b25928, 7b743f51, 015eb200, cb7ac595, 8b5d6556, d7420281.
- "el agua sigue siendo una puta mierda, no te fijes solo en los bugs de las capturas, INVESTIGA Y ESTUDIA AGUA REAL". Lomas de mas de un metro en los costados, aristas, paredes verticales en la escotilla y en el boquete, espuma de cuadraditos, textura estirada.
- "el agua no entra por ahi de forma realista": la escotilla con reja.
- "tambien fallos de texturas": rendijas entre bloques doblados y sus vecinos (se ve el mar), cuadricula de gofre en la chapa abollada, manchas cuadradas mas oscuras en la lana.
- "pero hay muchisimos mas bugs eh": buscar por mi cuenta, no solo los de las capturas.
- 18:26, capturas 96f7cb71, 0a5a3895, 08d97095, 82e2eec0 (popa del Transatlantico con la cubierta anegada, con shaders): dos aguas a la misma altura peleandose. Triangulos sueltos, parches rectangulares, escalones, escotillas con cuadrados de agua.
- 18:35, capturas ff62bd96, d1175c12, af065770 (F3): "LA POPA esta levitando, no cae; las cubiertas se han caido por la cara; el barco SALE DE SU POSAMIENTO, SE PONE A VIBRAR Y A MOVERSE; cuando choca con el fondo se posa muy tarde, la arena se hace monticulo muy tarde y el barco se destruye muy tarde Y MAL (muchisimos segundos)". Hacerlo EN la 3.2.0; luego solo repasarlo.
  Medido en su portatil con Hundimiento-Shaders 1.1, perfil MEDIA, distancia 12: 71-94 FPS (p50 71-85, p98 10-28, p99.5 7-23); servidor 65,9 / 177,4 / 105,8 ms por tick (tope 50). 16-17 subniveles.
- 18:36, nueve F3+L (extraidos en /tmp/perf). Servidor en ms por tick: hundiendose 50 (sano); golpe con el fondo 326 de media y 1169 de pico; luego 234/1558, 186/1452, 143/315 ya posado. Mas del 90 % en "unspecified" del tick del nivel: Sable + mod, sin separar. Hay que poner secciones de perfil propias.
- 18:37, latest.log (copia en /tmp/perf/latest.log). Cuentas de su partida:
  - Rotura: 3,2 s de armazon tardan 46,8 s en calcularse en su i5 (18:28:51 se parte -> 18:29:39 se ve). La segunda, 54 s.
  - Golpe de la proa: toca a las 18:30:46 a 11,4 m/s; la deformacion entera no esta hasta las 18:32:00 (74 s; 81,6 s de calculo). La caida duro 38 s: hay tiempo de sobra para calcularlo ANTES de tocar.
  - Despues de tocar, la proa vuelve a "tocar" a 3,9, 2,2, 0,9, 2,1 y 1,4 m/s: rebota. "[barro] giraba a 11 m/s". A la tercera se parte otra vez (18:31:34).
  - La popa 182a041e (26 342 bloques) nunca toca fondo: cinco "Cae sobre ARENA" seguidos a 3-16 m/s, hasta las 18:36. Va dando botes encima de la proa.
  Plan: calcular el golpe durante la caida y pasarlo a su hora; posarse por una trayectoria calculada (sin choque voxel a voxel) y quedar fijo; la proa cuenta como suelo para la popa.
- 18:37, captura 5bafd2e6: la proa se ha salido decenas de metros de su huella en la arena y sigue moviendose. "este fallo es enorme". PRIORIDAD.
- 18:38-18:39, capturas 48d277a2, e8723396, 187f9071, 99faac93: "la destruccion es super poco realista, -0%, no lo mejores en la 3.2.0 pero tenlo en cuenta"; "que son? legos?". PARA LA 3.3.0: bloques sueltos como escamas, chapa de plastilina, cubiertas onduladas. EN LA 3.2.0: el techo de 2438 bloques y 5 de alto que se tomo por mastil y se deshizo en cubos; la proa que rueda a 57-65 grados ya en el fondo.
- 18:40-18:41, capturas e370d722 ("bonitos espaguetis... es que no haces caso de los textos de miles de lineas?") y 7b3d2530 (popa y proa flotando sobre el fondo, escora 62,7, cae a 3,5 m/s). La chapa estirada en tiras de goma: 3.3.0, cambiar el metodo. El pecio vivo: 3.2.0.
- 18:44: "haz que cambie la malla de todos los bloques cuando se modifican (cuando se rompen o algo) SI PUEDES O ES LO MEJOR"; "no te olvides de optimizar todo". Metodo de la 3.3.0: el bloque danado deja de ser cubo y se dibuja como lo que representa (chapa fina, tablas, esquirlas); los sanos siguen igual. Meta: 50 ms por tick como mucho en el golpe.
- 18:46, captura 05e197b2: el barco entero por debajo del mundo. Regla dura: nadie baja mas de lo que da el fondo; si aparece debajo, vuelve encima.
- 18:47-18:48: "cuando estan ya como pecios vibran, que cosa mas fea"; "el agua mejoralo en futuras versiones, dedica una version entera solo al agua, esta super bugueada, 0 realista". Orden: 3.2.0 lo de ahora; 3.3.0 destruccion con cambio de malla; 3.4.0 SOLO AGUA (boquetes, puertas, escotillas, cubierta anegada, salas que se llenan, oleaje, desagüe, sonido, FPS), cada caso contra videos y ensayos reales.
- 19:03: "que sea todo instantanea, real": el golpe con el fondo (doblarse, partirse, arena) en el mismo instante de tocar, sin segundos de espera. 3.2.0.
- 19:23: "ten criterio y piensa todo lo que puedas mejorar, o TENGAS que mejorar".
- 19:31 y 19:35: actualizar la pagina del tiempo siempre que convenga, sin esperar a la hora; pregunta si sigo sin wifi (si).
- Hallazgo propio 19:33: media popa levitaba porque la forma y el movimiento salian de dos calculos distintos. Arreglo: el movimiento del pecio lo manda el armazon (Mould.track).
- 19:46: "no te olvides de ser critico en todo".
- 19:53: "no te conformes, no pares hasta que este super optimizado, -50": el peor tick del choque por debajo de 50 ms.

- (20:12) La punta del pecio sale plana, chafada. -> era el alisado del casco (Fair): ahora las bandas cierran en filo.
- (20:13) El mastil se inclina al lado incorrecto: que sea fisicamente realista. -> Stoop: lo tumba el agua hacia atras.
- (20:16) Critico en cada detalle, por pequeno que sea. Vuelve en unas horas.
- (20:24) INVESTIGACION.md: usar SciSpace, y comparar siempre con pecios reales (fotos, escaneos, informes), con enlaces y distinguiendo hecho, observacion e hipotesis.
- (20:37) La punta sigue aplastada. -> era precision: a 20 millones de bloques la cuenta en float se desviaba hasta 2 bloques. Arreglado y visto en captura (ig70).
- (21:18) El punto 2 de la tabla es la 3.2.0.
- Bugs encontrados solo: tomaba el Transatlantico por barco de madera (miraba todo el interior; ahora el forro); no veia los mastiles (los pescantes con botes llenaban el cupo de 12); algas flotando; cables cortados gastaban 30-116 ms; Sable miraba bloque a bloque trozos de solo agua.
- (21:17-21:18) Pregunta como voy y si el punto 2 de la tabla esta hecho.
- Encontrado solo entre las 21:36 y las 22:11: los dos palos se pisaban la forma (escalones); el pie de un palo puede no ser cubierta firme; Neighborhood preguntaba por trozos de parcela inexistentes y Minecraft guardaba "aqui no hay nada", y luego no dejaba poner bloques (faltaban 172 en barcos enormes); la arena que mueve el mod echaba a caer bloques de vanilla (coste enorme); como mucho 600 restos y los demas desaparecian; el casco que se parte se recolocaba en un solo tick (0,2-0,7 s de paron): ahora poco a poco y a escondidas.
- Pendiente: en ig77 se suelta la mitad de arriba del palo de popa (28 bloques) despues del golpe. Buscar por que.

## META FINAL (22:38): "me encanta ese video, y quiero ver si cuando termines todo, absolutamente todo el mod, sera igual"
Video: "New CGI of How Titanic Sank | Titanic 100", National Geographic, 2012 (youtube FSGeskFzE0s, 2:41). 12 capturas suyas en /home/claude/refs-natgeo (NO subir al repo: no son nuestras).
Es una RECONSTRUCCION: vale para el aspecto y el orden; la fisica, de los estudios. Prometido: al final, hundir el Transatlantico con las mismas camaras y ponerlo al lado, momento a momento.
Momentos: (1) popa arriba ~25 grados con 3 chimeneas aun; (2) se parte, la proa cuelga y la popa vuelve a la horizontal; (3) corte bajo el agua: el doble fondo es lo ultimo que une, bordes en dientes, chimenea suelta con sus CABLES; (4) proa que baja con ESTELAS de burbujas desde los cantos (barandilla y costado), popa que gira; (5) popa casi vertical, cables colgando; (6) popa que baja dando vueltas, chorros de aire y PLANCHAS que se sueltan y revolotean; (7) proa que toca de punta con el palo tumbado sobre el puente; (8) se asienta, nubes de barro a lo largo de todo el casco; (9) la COLUMNA DE AGUA que venia detras le cae encima: hunde las cubiertas de atras y dobla la proa por delante del puente, con un velo enorme de barro; (10) popa que llega con el corte abierto y las maquinas a la vista; (11) revienta: costados hacia fuera, cubiertas levantadas, planchas por el aire, palo de pie; (12) pecio de popa irreconocible, restos, calderas y planchas por todo el fondo.
3.3.0: 3, 6, 9, 10, 11, 12. Efectos: estelas (4), cables, columna y barro (8, 9).
- (22:39) Sobre la 3.2.0: la popa sale puntiaguda y no redonda (Fair cierra en filo las dos puntas); el palo de popa se queda en voladizo en el aire; el de proa no reposa en ningun lado. -> 3.2.1.
- **3.2.0 ENTREGADA a las 22:42** (jar, shaders 1.1, mundo hundido).
- (22:41) "cambia totalmente el trasatlantico, quiero que ahora sea una replica 100% del titanic, manteniendo el mapa eh, pero que ahora la profundidad sea de 1000. Que sea el nuevo barco de tus pruebas, y pasamelo eh". -> Titanic a 1:1 (269 x 28 m), mapa igual, 1000 de fondo; barco de pruebas; darle el mundo con el a flote.
- (22:49-22:52) Con la 3.2.0: "el rendimiento es horrible, va fatal", "va mal siempre, no te paso nada, ya te pase un monton antes", "tambien mejora el agua, sigue super bug" + 2 capturas (en /mnt/user-data/uploads c1091b29 y 4a077ba6): chorro = caja hueca de paredes planas que se ve por dentro; al caer, lamina beige plana con corte recto; espuma como aranazos; viga diagonal; particulas de Minecraft (burbujas en anillo, cuadraditos azules). ORDEN NUEVO: rendimiento -> chorros y espuma -> 3.2.1 (popa redonda, palos) -> Titanic.
- (22:54) captura 3f898bbe: lamina opaca azul en una puerta ('agua super bug').
- (22:55) captura 8cc60056 (chorros a oscuras: planchas) + perfilado F3+L de la 3.2.0 (6cc4b9b1...22_55_15) + latest.log.
- (22:57) Titanic replica: SIN rejillas ni nada para que se hunda mas rapido; fiel al original.
- (22:58) segundo perfilado de la 3.2.0 (b4b764d2).
- (23:00) tercer perfilado 3.2.0 (a78ae11d).
- (23:00) captura a1a2afcc (pecio tumbado 51 grados): palo de proa tieso en el aire; fondo rojo en dientes de sierra; casco negro sin luz ni reflejo bajo el agua.
- (23:01) IMPORTANTE: NO REDONDEAR MAS EL BARCO, queda feisimo. O cubos, o curvas con los bloques nuevos. -> quitar Fair entero (3.2.1). Titanic: curvas con bloques de la familia de casco.
- (23:02) "no reposa, 0% realista": pecio CONGELADO en el aire (escora 51.5, cabeceo 10.3 identicos en capturas de 23:00 y 23:02; panel "Cae a 0.3 m/s"). Capturas 4aa7d0e9, 653314a3; perfilado e004ab48. FALLO GRAVE 3.2.0.
- (23:03) latest.log 7c460c41 (guardado): el pecio se para por reloj (Mire.limit/span) sin estar apoyado -> congelado en el aire. Calculos del golpe caducados siguen ocupando el hilo (45 s). Ticks de 100-300 ms en su PC durante el golpe (motor de fisicas 60-140 ms).
- (23:08) 'te falta optimizar todo una barbaridad, mejorar el agua una barbaridad (ahora mismo es una mierda bugueada)' -> prioridad absoluta de la 3.2.1.
- (23:10) 'y tambien el pecio.... que funcione, y que sea instantaneo, sin esperas, como en la vida real; no redondear el casco y echarle imaginacion con los bloques nuevos'.
- (23:15) 'quiero que todo sea al instante, tambien la arena y todo..... TODO'.
- (23:35) 'hazlo todo aun mas rapido, que sea instantaneo, TODO COMO EN LA VIDA REAL'.
- (23:41) 'aunque no este hasta las 2, y a partir de las 2 no este, ve mandandome imagenes y videos... y junto a la version final pasame el mundo del titanic 100% realista'.
- (23:22) A partir de las 2 lo deja solo: la 3.3.0 la hago yo solo. 'SUPER MEGA HIPER CRITICO, mil pruebas, que no te conformes, optimizar todo, ni un solo bug, lo que no te guste lo cambias'.
- (00:06, 1-1-2027) Directiva nueva: docs/FISICA-COMPLETA.md (20 puntos). Complementa, no sustituye. Exige auditoria previa por sistemas (punto 18), comparar con fotos reales de pecios (11.1), convergencia y balances (13), herramientas de depuracion (16) e informes sin inventar (19). 'no te olvides de actualizar la tabla'.
