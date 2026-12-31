# Auditoría de propiedades físicas (Fase 1)

31-12-2026. Cada fila lleva lo que pide el jugador: dónde, por qué se puso, cuánto cambiaba, a qué afectaba, qué resultados tocó, si es una aproximación legítima, qué se ha hecho y qué hay que probar.
`core/`, `ship/` y `wreck/` cuelgan de `src/main/java/com/leorivdia/hundimiento/`.

## Falseaban la física: corregidos

| Dónde | Motivo | Cambio | Afectaba a | Resultados alterados | Solución | Prueba |
|---|---|---|---|---|---|---|
| `core/Banco`, `soften` 2 (costado) | pasos más largos | acero 2 veces más blando | cuadernas, pandeo, reparto de carga | vídeos y tabla de nueve | eliminado del código | Cinco 1 y 3 |
| `core/Banco`, `soften` 3 (colapso) | pasos más largos | 3 veces | colapso | vídeo del colapso | eliminado | repetir colapso |
| `core/Mould`, `SOFTEN` 14 | que cupiera en tiempo | 14 veces | cómo se rasga y se aplasta el barco entero | capturas del armazón en el juego | eliminado | repetir en el juego; tarda casi 4 veces más |
| `test/Panel`, `soften` 4 y masa ×30 | pasos más largos | 4 y 30 veces | ensayos contra laboratorio | errores del 2 al 15 % | eliminados | repetidos: 4 al 18 % |
| `core/Costado`, `test/Verifica`, `soften` 6 y masa ×12 | pasos más largos | 6 y 12 veces | reparto de carga, convergencia | tablas de esa prueba | eliminados | repetir Verifica |
| masa ×12 y ×4 en los ensayos | pasos más largos | 12 y 4 veces | dinámica, fragmentos | vídeos anteriores a las 13:07 | por defecto, masa 1 | nueve combinaciones |
| `core/Frame`, masa mínima de 1 kg | evitar divisiones | hasta 4,2 veces en malla de 5 cm | mallas finas | «factor 1» falso | mínimo de 1 g | repetido |
| `core/Frame`, torsión de la chapa | error de planteamiento | 2,9 veces floja | flexión de placas, pandeo | placas un 29 a un 55 % blandas | D por familia de tiras | Placa |
| `core/Frame`, flexión sin Poisson | omisión | 9 % blanda | flexión, pandeo | igual | 1/(1−ν²) | Placa |
| `core/Frame`, inercia de giro 0,6 m·s² | pasos más largos | 3,6 veces | vibración corta | grieta en malla gruesa | 1/6, la de la pieza | nueve combinaciones |
| `core/Steel.fold` en malla fina | pliegues que la malla no ve | −10 % apretada | colapso | igual | quitado en `fine()`: los pliegues ya se ven | Cinco 3 |
| `wreck/Toughness.stress` | no había otra cosa | lana 0,7 y hierro 3 veces lo real | cuándo y por dónde se parte un barco, **también en la 3.0.0** | todas las roturas en dos | `core/Scantling`: espesor × límite | Viga: módulo del Titanic −3 % |
| `ship/Backbone`, umbrales 1,9, 2,5 y 3 | que no se partieran por nada | 2 a 3 veces más resistente a golpes | choque con el fondo, explosiones | roturas por golpe | giro de la sección durante el golpe | Frecuencias, Fondo |
| `core/Girder`, fibra a 1,35 radios de giro | atajo | 27 % de más en cubierta | momento de rotura | igual | secciones por altura | Viga |
| `core/Girder`, muesca 1 + 0,4 + 1,2 | estimación | hasta 2,6 veces menos en secciones rotas | cascos dañados | igual | quitada: cuenta la sección que queda | Roturas |
| `core/Mould`, espesores por la eslora del trozo | descuido | medio barco, media chapa | segunda rotura | igual | eslora con la que se construyó | en el juego |

## Aproximaciones legítimas, con su efecto

| Dónde | Qué es | Efecto medido |
|---|---|---|
| `core/Frame.calm` 0,05 | amortigua vibraciones de un paso a otro | se cuenta en la energía: menos del 3 % |
| `core/Frame.press` 0,35 | tensión con la que cede el contacto entre chapas | de 0,15 a 0,80 el trabajo cambia un 4 % |
| `core/Shell.hourglass` 0,03 | frena los modos que el elemento no ve | 0,6 a 3,4 % del trabajo |
| `core/Shell.drill` 0,1 | ata el giro alrededor de la normal | entre 0,01 y 1 no cambia nada |
| `core/Shell`, inercia de giro | la de un trozo del tamaño del elemento | placas y cilindros, menos del 1 % |
| `core/Steel.neck` 0,30 | estricción por espesor entre largo | **estimado**: falta contrastarlo con una probeta publicada |
| dispersión del acero ±7 % | de una colada a otra | estimado |
| `ship/Backbone.PULSE` 0,15 s | lo que dura el empujón de una burbuja | estimado a partir de la fórmula del primer latido |

## Sin resolver

- Poisson en el plano en `Frame`: 9 % blanda sin estrecharse y 30 % estirada en dos direcciones. En detalle lo sustituye `Shell`; en el barco entero sigue así.
- `Shell` se rasga antes cuanto más fina la malla por debajo de 5 espesores: 72,4 mm medidos; 71,8, 68,8 y 61,1 con elementos de 20, 10 y 6,7 mm.
- Fuerza de `Shell` entre +3 y +24 % en la chapa de 1,9 mm.
- La grieta sigue los bordes de los elementos.
- La viga parte el Lusitania (132 % de lo que aguanta) y el de verdad se hundió entero.
- Reglas de juego, no física: un barco sano no se parte por su propio peso; un pecio enterrado no se parte.
- Gravedad de Sable 11 y peso del agua 10,5 kN/m³ (reales, 9,81 y 10,06): cargas un 4 a 12 % altas, a la vez.
- `wreck/Toughness.energy` y `.pressure` siguen saliendo de la dureza del bloque: choques entre barcos y presión del mar.
- `core/Girder.WOUND_LOSS` 0,85, `Blast.whip` 450·p², `Scantling` INNER e INSIDE: estimados.
- Las soldaduras y remaches entre cuaderna y chapa aguantan tanto como la chapa en el modelo de detalle.
