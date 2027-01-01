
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
- **3.2.1 ENTREGADA a las 00:52 del 1-1-2027** (solo el jar; shaders 1.1 igual). Prueba completa superada; [salida] con el arreglo, 6 de 6.
- (00:35) "como vas?" (00:36) "recuerda, pasame fotos de absolutamente todo eh, que si no me aburro".
- (00:56) "haz el titanic mas bonito... los fallos son los bloques nuevos, que son una basura, todos, ya los mejoraras". (00:58, 01:00) "que sea 100% identico al original, y en belleza tambien / sobre todo la forma es lo que falla, de los nuevos bloques". -> plancha conformada rehecha: todas dibujan trozos de la misma superficie. Faltan texturas y colores (blanco, ocre de las chimeneas).
- (01:04) se va. Dicho: Titanic 1-3 h, 3.3.0 6-9 h mas, todo 102-166 h.
- (01:06) "tampoco tan poco; manten la tabla anterior, super detallada, pero mucho mas rapido" -> tabla entera de 23 fases, con tiempos recortados (ver tiempo/fases.json); el plan corto de 4 queda ANULADO.
- (01:05) "mas de 100 horas es una burrada, los creditos se gastan, acortalo como sea" -> PLAN CORTO (11 a 17 h): Titanic, 3.3.0 rotura+fondo+pecio, 3.4.0 agua, final. Aparcado (no borrado, en tiempo/fases-largas.json): fatiga, catalogo de materiales, mar de fuera, envejecimiento extra, mas familias de bloques, maquinas y maniobra, interfaz y herramientas. Gastar poco: menos pruebas repetidas y salidas cortas.
- (01:06) "dale mas vueltas de pulido a lo que veas importante". (01:07) se va, vuelve en unas horas.
- ENCONTRADO (02:30): una sala llena no empujaba agua por su techo si encima ya habia agua (FloodSim.exchange: el techo contaba como seco). El Titanic con seis compartimentos abiertos no se hundia. Arreglado con surfaceAt: ahora se inunda mamparo a mamparo y llega a 10 grados a los 40 min, 18-21 a las 2-2.5 h, con la sala de maquinas seca, como el de verdad. Simulador sin Minecraft: /tmp/ps3/Hunde.java (h.sh).
- HECHO (03:30): el casco se abre por la cubierta y la popa cae hacia atras (Mould.rip solo gira 8 grados en una ventana de 20 m; lo demas lo giran las dos mitades enteras). Costuras .91 y cansancio de las uniones (Backbone.tired). Calculo de la rotura por adelantado (Backbone.ahead). Filete en curva suave (ShapedModel.ramp). Un extremo roto que va por delante frena como una taza (FloodSim.openEnd): la popa caia encima de la proa.
- PENDIENTE del mundo Titanic: via de agua del tamano real (1,1 m2 en total: hoy seis bloques, se hunde en 25 min en vez de 2 h 40).
- MEDIDO (04:25): con agujeros del tamano de 1912 (1,3 m2) el Titanic tarda 46 min en partirse, no 2 h 40. De 4,4 a 9,7 grados pasa en cinco minutos: el agua corre demasiado facil por la cubierta E. La orden `rajar` hecha para medirlo esta guardada en herramientas/rajar: NO va en el mod (ordenes acordadas: ayuda, panel, pronostico, partir). Preguntarle si la quiere.
- VISTO (agua, 04:20): al abrir un agujero se ve un momento un trozo de mar liso dentro (bodega-1) antes de que empiece a entrar el agua. Para la 3.4.0.
- **AVANCE 3.3.0-dev ENTREGADO (04:33)** con Mundo-Titanic.zip (envios/330). Prueba [servidor] superada.
- [salida] con la 3.3.0-dev: 6 de 6 con el arreglo (sin el arreglo se cuelgan 4 de 6, como tenia que ser).
- SIGUIENTE: cerrar 3.3.0 (ticks de 50-78 ms al partirse y al tocar fondo la proa, en GitHub; comparar con fotos del pecio real), luego 3.4.0 agua.
## 1-1-2027, 09:34 (capturas suyas con shaders; enfadado con razon)
- TNT: chapas conformadas flotando solas en el agujero. "se critico".
- Casco "SUPER ARRUGADO": liso y bonito. Triangulos negros raros en el casco. COMPROBAR SIEMPRE CON SHADERS.
- Ojos de buey reales: cristal, se ve a traves, abrir/cerrar, romperse, entra agua.
- Titanic rehecho comparandolo con fotos reales; partes mal construidas: escalones sueltos, huecos en cubierta, bloques negros junto al borde.
- Compatibilidad con Distant Horizons (el shader no la tiene). Mas vision en el fondo del mar.
- Todo en la 3.3.0. Orden /hundimiento rajar (hecha) y quitar las funciones mapa: del mundo (hecho).
- Agua (09:36, para la 3.4.0, capturas en /home/claude/refs-usuario): cascadas como tiras blancas rigidas que se cruzan; chorros sueltos que no salen de ningun hueco; laminas de agua que atraviesan paredes y cortes rectos en la superficie; bloques negros lisos bajo el agua (carbon) que parecen un fallo.
- 09:41: la 3.4.0 es ENTERA para el agua Y para la estetica general del mod (bloques propios incluidos: "tienen muchos bugs y son una mierda"). "SE CRITICO EN TODAS LAS VERSIONES". Visto en su captura: el contorno de seleccion no coincide con la plancha, remaches enormes, se ve el hueco por detras.
- 09:42 (agua, 3.4.0): cubierta inundandose: la superficie se corta en rectas y cuadrados, la cascada por la escalera son arcos sueltos, un cuadro blanco quemado, y el agua de la sala se ve a cuadros distintos de la del mar. Escalera de la cubierta del pozo mal hecha.

- **01-01-2027 09:50** — "basura, lo unico bueno que saco de esta version es que el barco ya choca y es todo bastante mas rapido, pero no es instantaneo, optimizalo aun mas" (con dos fotos del pecio). Para la 3.3.0: quitar los parones que quedan al partirse y al chocar; y la rotura del pecio: nada flotando, planchas grandes en vez de bloques doblados cada uno por su lado, cubiertas caidas.
- **01-01-2027 09:53** — "la unica pega que veo al choque con el fondo del mar, es que no es realista que parte toca primero, por ejemplo, en el titanic fue primero la proa, por eso esta hundida, en el mod, eso no pasa, puede ser casualidad, yo no quiero que pase todo igual como el titanic, quiero fisicas realistas". Para la 3.3.0: que el cabeceo al caer salga del peso, el agua, el aire y el frenado del agua; nada puesto a mano.
- **01-01-2027 09:54** — "vaya mierdon historico" (dos fotos de la popa por la rotura): cubos macizos girados cada uno por su lado, trozos flotando. Hay que rehacer la vista de la rotura: chapa fina en los bordes, nada en el aire, cubiertas colgando enteras.
- **01-01-2027 10:02** — "ufff vaya mierdon, el barco se ha oxidado de golpe, de progresivo, 0, ha pasado de estar perfecto a estar oxidado en 1 segundo" (acelerando el tiempo). El oxido tiene que avanzar poco a poco tambien con /tick sprint o bajando las horas.
- **01-01-2027 10:03** — "lo de mas vision en el fondo olvidate, se ve bien tranqui": quitado. 10:01 — "no te olvides de actualizar la tabla, actualizala cada 30 minutos".
- **01-01-2027 10:13** — "cuando impacta con el fondo marino sigue sin parecerse a un pecio real, lo hace todo mal, todo! apuntalo para la version que quieras" (foto pecio-1013-zanja). Para la **3.3.1: choque con el fondo y pecio**: zanja de paredes verticales, hueco entre casco y arena, tumbado 75 grados sin motivo, monticulo enorme y liso, casco sin deformar. Comparar con Titanic, Bismarck y Britannic.
- **01-01-2027 10:15** — "y una ultima cosa, haz que se deteriore absolutamente todo, no solo el casco, tambien todo el interior, todo! todos los bloques!"
- **01-01-2027 10:17** — "es que tio, nada que ver el mod con la vida real, hazme caso, grabatelo a fuego, la clave es comparar el mod con pecios y naufragios reales, GRABATELO A FUEGO" (capturas de Britannic, Titanic, Lusitania y Carpathia). **REGLA: ninguna foto del pecio se da por buena sin ponerla al lado de una real.** Lista para juzgar: casco casi entero y reconocible; rotura en una sola grieta que lo dobla; se pierde la parte alta (casetas, chimeneas y palos caidos a un lado o hundidos sobre la cubierta); arena baja y pegada al casco, monton irregular solo en la punta que clava; cubiertas en rampa en el extremo roto; carambanos de oxido en bordes y barandillas.

## 1-1-2027, 11:11: REGLA PARA TODO EL MOD
- "lo que me interesa mucho es que todo sea instantaneo, ni 0.1 segundos de espera, instantaneo, como en la vida real!!! aplica eso a todo el mod". Nada de esperar a una cuenta: lo que tarde en calcularse empieza a verse en el mismo tick y avanza mientras se calcula.
- Referencias de la rotura (dibujos, no fotos): refs-usuario/ref-rotura-a.png y -b.png: cubiertas colgando en rampa, chapa a jirones, cables, chimenea inclinada, las dos mitades unidas por abajo.
- 11:13: "recuerda, cada vez que vayas a hacer algo, busca imagenes y compara, se critico, no quiero una mierda de mod". Antes de tocar algo: buscar fotos reales de eso, ponerlas al lado de la captura y apuntar lo que no se parece.
- 11:22: optimizar creditos sin perder calidad; seguir buscando imagenes y comparando; criterio propio.
- 11:24: "los bloques nuevos no me gustan NADA, son feisimos, no se parecen nada a los reales, y destrozan lo bonito de un barco, horrrorosos, apuntalo para la version que quieras". Rehacer el ASPECTO de todos los bloques propios comparando con fotos reales de chapa, teca, portillos, barandillas.
- 11:33: "lo que falla con los bloques nuevos tambien son las formas". Revisar la FORMA de cada bloque propio, no solo la textura.
- 11:34: pregunta cuando acaba; "el titanic 100% igual al original eh, compara fotos y todo". 11:38: "si hace falta haz los bloques nuevos con la forma exacta de barcos reales, COMO QUIERAS, TU DECIDES, CRITERIO". 11:42: vuelve despues de las 16:00 y "cuando termines, no esperes a que te diga sigue, sigue tu solo a lo siguiente" (3.3.1, 3.4.0...).
- 11:55 y 11:57, capturas agua-1155.png y agua-1157.png: "agua superbug"; "menos mal que vas a hacer una version solo paraa el agua, es horrible, nada realista, y super bugueada, ademas de feisima". Caras verticales como cristal en puertas, laminas en el aire, suelo seco al lado, rayas estiradas que no son espuma.
- 11:59, capturas columnas-1159a/b.png (sin texto): columnas de arena de un bloque de ancho, de cientos de metros, que salen del extremo roto de la proa hacia arriba mientras la popa sigue cayendo. BUG GORDO.
- 11:59, popa-1159.png: "me duelen los ojos". El extremo roto de la popa es un nido de bloques y chapas sueltas apuntando al cielo.

## 1 enero, 12:01–12:06 (jugando a la 3.3.0-dev de la mañana)
- Rotura: «0% realismo, es una basura» (rotura-1201, nido-1203): chapas dobladas como tela, trozos y camas en el aire. → 3.3.0
- Restos sueltos que son cajas secas en el fondo (restos-1202): puertas sin agua. → 3.3.0 (hecho, sin probar)
- «hay espacio vacio debajo de los pecios» (hueco-1203) y paredes verticales de arena. → 3.3.0
- «lo muevo con la varita magica de create y no se mueve, vuelve a su sitio, quiero que mantenga las fisicas» (varita-1206). → 3.3.0
- «puedes hacer que con el tiempo colapse, como los naufragios reales, pero hasta un limite, quiero que siga siendo bonito y reconocible». → 3.3.1 (levanta lo descartado en DESCARTADO sobre pecios que se deshacen)
