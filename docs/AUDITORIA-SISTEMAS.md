# Auditoría por sistemas (punto 18 de FISICA-COMPLETA)

1-1-2027, sobre la 3.3.0-dev. **Hecho** = calculado con física y comprobado con algo de fuera (fórmula, ensayo o historia). **Estimado** = hay un modelo, pero le falta contraste. **Falta** = no existe.
Las pruebas `check-core.sh` dan 35 comprobaciones buenas y una pendiente (el Lusitania).

| Punto | Qué hay | Dónde | Estado |
|---|---|---|---|
| 1 Estructura | Viga del casco (flexión, cortante, sección que queda), armazón de elementos finitos de todo el barco | Girder, Mould, Frame, Scantling | Hecho: momento y tensión del Titanic contra Mengot y Woytowich (2010) |
| 1 Torsión del casco entero | Solo dentro del armazón del choque; la viga no la ve | Frame | Falta en la viga |
| 1.3 Fatiga | Uniones que se aflojan con carga mantenida | Backbone.tired | Estimado. Curvas S-N de años: falta, y solo tiene sentido en barcos viejos |
| 2 Fractura | Energía de rotura, grieta que avanza, trozos que se sueltan | Steel, Shell, Frame, Severed | Hecho en chapas (4 al 18 % contra ensayos); en el barco entero, estimado |
| 2 Rotura frágil por frío | — | — | Descartada con el frío |
| 3 Materiales | Acero remachado, soldado, aluminio, fibra, madera | Steel, Scantling | Hecho acero; los demás, estimado |
| 4 Inundación | Salas, huecos, aire atrapado, presión, puertas que ceden | FloodSim, HullAnalyzer, Fittings | Hecho: caudales contra Torricelli; arreglado hoy el techo de las salas llenas |
| 4.3 Agua que se mueve dentro | Cada sala, como un péndulo amortiguado | FloodSim, Fluid | Estimado. Es la base de la 3.4.0 |
| 5 Mar por fuera | Olas suaves, estela, succión | SeaMap, Slicks | Estimado |
| 6 Flotabilidad y estabilidad | Presión sobre cada bloque, escora y GM que salen solos | FloodSim, SolidBricks | Hecho: calado, asiento y periodo de balance |
| 7 Rotura y separación | Se abre por donde tira, cuelga de la quilla, se rasga | Backbone, Rupture, Hinge, Parting | Hecho el sentido y el sitio (entre 3ª y 4ª chimenea); tiempo hasta separarse, estimado |
| 8 Descenso | Freno por forma, planeo, extremo roto que frena | FloodSim.addSolids | Velocidad de la proa 10,6 m/s, con 5 a 10 y menos de 40° calculados para el pecio (Best, Powrie y Hayward, eprints.soton.ac.uk/7897). Cae inclinándose y nivelándose, como describe Mengot (wormstedt.com). Separación entre trozos: se está midiendo |
| 9 Choque con el fondo | Terreno que cede y se amontona, casco que se dobla y se pliega | Mire, Seabed, Soil, Moulding | Hecho en lo general; campo de restos, estimado |
| 10 Envejecimiento | Óxido, cieno, peces | Wear, Aftermath, Overgrowth | Hecho lo que se ve. Deshacerse con los años: descartado |
| 11 Comparación con pecios | Notas en PECIOS-REALES | docs | Falta ponerlos lado a lado |
| 12 Cualquier barco | Nada depende del Titanic | — | Probado con cascos raros en la 3.0.0 |
| 13 Números | Energía del golpe, repetición si se dispara | Balance, Mould.wild | Hecho el aviso; la causa del disparo de las 01:00 no se ha podido repetir |
| 14 Lo que se ve es lo que pasa | La chapa dibujada sale del cálculo | Warp, Strain | Hecho |
| 15 Rendimiento | Proa: ningún tick largo. Popa: 54 de más de 50 ms | Meter | En ello |
| 16 Herramientas | Panel, pronóstico, gasto por partes | Commands, Meter | Hecho |

## Orden de trabajo que sale de aquí

1. Popa: caída, choque y ticks largos (punto 8, 9 y 15).
2. Comparación con fotos del pecio real (11.1).
3. Agua interior (4.3): es la 3.4.0.
4. Torsión en la viga (1).
