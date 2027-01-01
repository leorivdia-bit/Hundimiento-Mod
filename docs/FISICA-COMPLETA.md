# HUNDIMIENTO — MASTER PHYSICS COMPLETION, SCIENTIFIC REALISM & UNIVERSAL NAVAL SIMULATION DIRECTIVE

## OBJETIVO GENERAL

Quiero llevar HUNDIMIENTO al máximo nivel de profundidad, fidelidad física, rigor científico y calidad técnica que sea razonablemente alcanzable.

HUNDIMIENTO es un simulador naval universal para Minecraft. Debe permitir construir embarcaciones de cualquier tamaño, tipo, época, arquitectura y material, y reproducir físicamente su comportamiento durante la navegación, los daños, las inundaciones, la destrucción, los hundimientos, el descenso submarino y la formación de pecios.

Esta directiva complementa todas las especificaciones, documentos, investigaciones y directrices que ya has recibido.

No debes sustituir, simplificar ni descartar requisitos anteriores.

Tampoco debes asumir que todo lo mencionado aquí está ausente: primero debes estudiar la implementación existente, identificar qué está terminado, qué está incompleto, qué está mal implementado y qué necesita validación.

No quiero añadir características superficiales. Quiero profundizar en los sistemas físicos que ya constituyen el núcleo de HUNDIMIENTO.

---

# 1. FÍSICA ESTRUCTURAL NAVAL COMPLETA

La estructura de una embarcación debe comportarse como un sistema tridimensional de elementos estructurales que interactúan físicamente.

No quiero que el casco se comporte como una única superficie deformable sin una estructura interna real.

Debes representar y profundizar en la interacción entre:

- Planchas del casco.
- Quilla.
- Doble fondo.
- Cuadernas.
- Bularcamas.
- Longitudinales.
- Baos.
- Vagras.
- Mamparos transversales y longitudinales.
- Cubiertas.
- Refuerzos.
- Elementos de unión.
- Soldaduras.
- Remaches.
- Conexiones estructurales.
- Superestructuras.

## 1.1. Transferencia de cargas

Implementa correctamente la transmisión de esfuerzos entre todos los elementos conectados.

Estudia:

- Tensiones normales.
- Compresión y tracción.
- Cortante.
- Flexión.
- Torsión.
- Flexión combinada con torsión.
- Concentraciones de tensiones.
- Distribución de cargas.
- Redistribución de esfuerzos después de daños.
- Rigidez local y global.
- Interacción entre elementos estructurales.
- Efectos de las discontinuidades geométricas.

La rotura de un elemento debe modificar las fuerzas que reciben los elementos que permanecen conectados.

## 1.2. Respuesta estructural avanzada

Profundiza en:

- Elasticidad tridimensional.
- Plasticidad.
- Deformaciones permanentes.
- Endurecimiento por deformación.
- Ablandamiento.
- Recuperación elástica.
- Flexión local.
- Flexión global del casco.
- Torsión del conjunto.
- Pandeo local.
- Pandeo global.
- Arrugamiento.
- Estricción.
- Microgrietas.
- Propagación de grietas.
- Fractura dúctil.
- Fractura frágil.
- Desgarro progresivo.
- Pérdida localizada de material.

Cada fenómeno debe surgir de un modelo físico apropiado, no de animaciones predeterminadas.

## 1.3. Fatiga estructural

Investiga e implementa, cuando corresponda:

- Fatiga de alto y bajo número de ciclos.
- Acumulación de daño.
- Curvas S-N.
- Propagación de grietas por fatiga.
- Efectos de cargas variables.
- Concentraciones de tensiones en uniones.
- Influencia de defectos y discontinuidades.
- Efectos del entorno y de la degradación del material.

La fatiga debe depender de las cargas y del material, no de un temporizador arbitrario.

---

# 2. MECÁNICA DE FRACTURA Y DESTRUCCIÓN AVANZADA

Quiero que la destrucción sea uno de los sistemas más desarrollados de HUNDIMIENTO.

No utilices puntos de vida genéricos para las estructuras.

Cada componente debe experimentar daño físico localizado y progresivo.

Profundiza en:

- Inicio de grietas.
- Criterios de iniciación de fractura.
- Propagación de grietas.
- Dirección de propagación.
- Energía de fractura.
- Tenacidad a la fractura.
- Efectos de la geometría.
- Influencia del espesor.
- Triaxialidad de tensiones.
- Parámetro de Lode.
- Velocidad de deformación.
- Efectos de temperatura cuando sean relevantes.
- Imperfecciones geométricas.
- Defectos de fabricación.
- Interacción entre grietas.
- Ramificación de fracturas.
- Coalescencia de grietas.
- Desgarros y separación de superficies.
- Formación de fragmentos.

Investiga métodos de mecánica de fractura adecuados para cada fenómeno, incluyendo enfoques cohesivos, métodos de elementos discretos, formulaciones de daño y métodos de fractura de discontinuidad cuando proceda.

No adoptes un único método para todos los materiales y escalas sin justificarlo.

## 2.1. Conexiones parcialmente fracturadas

Una conexión no debe pasar instantáneamente de intacta a inexistente.

Debe poder experimentar:

- Pérdida progresiva de rigidez.
- Reducción de capacidad resistente.
- Deformación permanente.
- Rotura parcial.
- Redistribución de fuerzas.
- Separación progresiva.
- Fractura definitiva.

Una estructura todavía conectada por una pequeña cantidad de material debe poder transmitir esfuerzos de manera coherente con su estado físico.

## 2.2. Colapso progresivo

Implementa la propagación de daños a través de estructuras conectadas.

La rotura de un elemento puede provocar:

1. Redistribución de cargas.
2. Sobrecarga de elementos vecinos.
3. Deformación adicional.
4. Inicio de nuevas fracturas.
5. Pérdida de conexiones.
6. Colapso de secciones completas.

El resultado debe depender de la geometría, los materiales, las cargas y las condiciones físicas.

No programes secuencias predeterminadas de destrucción.

---

# 3. MATERIALES Y COMPORTAMIENTO CONSTITUTIVO

Desarrolla un catálogo de materiales con propiedades físicas justificadas.

Incluye, como mínimo:

- Aceros navales históricos.
- Aceros navales modernos.
- Hierro forjado.
- Hierro fundido.
- Madera estructural.
- Aluminio.
- Vidrio.
- Hormigón.
- Plásticos.
- Materiales compuestos.
- Materiales de uniones y conexiones.

Para cada material, contempla las propiedades pertinentes:

- Densidad.
- Módulo de Young.
- Coeficiente de Poisson.
- Límite elástico.
- Resistencia a tracción.
- Resistencia a compresión.
- Comportamiento plástico.
- Endurecimiento.
- Tenacidad a fractura.
- Energía de fractura.
- Conductividad térmica cuando sea relevante.
- Capacidad de deformación.
- Respuesta frente a cargas dinámicas.
- Dependencia de temperatura y velocidad de deformación.

No inventes propiedades para completar tablas.

Utiliza grados y composiciones reales cuando exista documentación suficiente.

Evita asignar el mismo comportamiento a todos los tipos de acero.

---

# 4. AGUA INTERIOR: INUNDACIÓN Y DINÁMICA DE COMPARTIMENTOS

El agua interior debe estar físicamente acoplada a la estructura y al movimiento de la embarcación.

No quiero una simple variable que aumente el peso del barco.

Profundiza en:

## 4.1. Entrada de agua

- Perforaciones.
- Grietas.
- Desgarros.
- Aberturas estructurales.
- Entradas por diferentes niveles.
- Diferencias de presión.
- Caudal variable.
- Pérdidas de carga.
- Contracción de chorros.
- Cambios de sección.
- Flujos transitorios.
- Entrada y salida de agua.

El caudal debe depender de la geometría de la abertura y de las condiciones de presión, incluyendo el comportamiento de superficies libres y aire atrapado cuando corresponda.

## 4.2. Compartimentos

Implementa:

- Compartimentos estancos.
- Mamparos.
- Puertas y aberturas.
- Comunicación entre espacios.
- Inundación progresiva.
- Sobrevertido.
- Inundación por cubiertas.
- Transferencia de agua entre compartimentos.
- Bolsas de aire.
- Compresión del aire.
- Ventilación.
- Pérdida de estanqueidad.
- Inundación asimétrica.

## 4.3. Movimiento del agua

Estudia:

- Superficies libres.
- Oleaje interior.
- Sloshing.
- Fuerzas sobre mamparos.
- Golpes hidráulicos cuando sean físicamente aplicables.
- Redistribución de masas.
- Movimiento del centro de gravedad.
- Efectos de superficie libre.
- Acoplamiento con la escora y el movimiento del barco.

El movimiento del agua debe influir continuamente sobre la embarcación.

---

# 5. OCÉANO Y DINÁMICA DE FLUIDOS EXTERIOR

Profundiza en la representación física del océano.

Incluye los fenómenos relevantes:

- Presión hidrostática.
- Presión dinámica.
- Densidad del agua.
- Viscosidad.
- Compresibilidad cuando sea necesaria.
- Corrientes.
- Oleaje.
- Turbulencia.
- Vórtices.
- Capas límite.
- Separación del flujo.
- Resistencia hidrodinámica.
- Masa añadida.
- Amortiguamiento.
- Slamming.
- Cavitación en los casos correspondientes.
- Interacción entre olas y casco.
- Interacción entre agua y estructuras deformables.

Investiga formulaciones como:

- Navier-Stokes.
- Métodos SPH.
- Volúmenes finitos.
- Métodos de volumen de fluido.
- RANS.
- LES.
- Modelos reducidos de hidrodinámica.

No implementes métodos computacionalmente costosos sin evaluar su viabilidad en Minecraft.

Selecciona métodos diferentes según la escala, el fenómeno y la precisión necesaria.

## 5.1. Acoplamiento agua-estructura

El agua no debe ser una simulación independiente del barco.

Las fuerzas hidrodinámicas deben modificar la estructura y las deformaciones deben modificar a su vez el flujo.

La inundación debe cambiar la distribución de masas y afectar a la estabilidad.

Los movimientos del barco deben modificar las presiones interiores.

Todo el sistema debe estar acoplado con un intercambio coherente de fuerzas, masas y energía.

---

# 6. HIDROSTÁTICA, FLOTABILIDAD Y ESTABILIDAD NAVAL

Profundiza en:

- Principio de Arquímedes.
- Desplazamiento.
- Calado.
- Asiento.
- Escora.
- Centro de gravedad.
- Centro de carena.
- Metacentro.
- Altura metacéntrica GM.
- Curvas GZ.
- Estabilidad intacta.
- Estabilidad después de averías.
- Estabilidad dinámica.
- Efectos de superficies libres.
- Distribución de masas.
- Cambios de flotabilidad por compartimentos inundados.

No utilices aproximaciones simplificadas cuando la geometría física permita calcular estas magnitudes de manera más adecuada.

La estabilidad debe cambiar continuamente durante la inundación, la deformación y la separación de secciones.

---

# 7. ROTURA Y SEPARACIÓN DE GRANDES SECCIONES

Una de las prioridades de HUNDIMIENTO debe ser representar correctamente la separación de estructuras completas.

Implementa:

- Fractura de uniones entre secciones.
- Separación del casco.
- Movimiento relativo de grandes fragmentos.
- Pérdida progresiva de conexiones.
- Transferencia de esfuerzos durante la separación.
- Independencia física de secciones desprendidas.
- Colisiones entre fragmentos.
- Interacción hidrodinámica de cada fragmento.
- Flotabilidad independiente.
- Estabilidad independiente.
- Rotación y desplazamiento propios.

Cada sección separada debe conservar coherentemente:

- Masa.
- Volumen.
- Centro de masa.
- Tensor de inercia.
- Velocidad lineal.
- Velocidad angular.
- Materiales.
- Geometría.
- Estado de deformación.
- Daños existentes.
- Compartimentos.
- Agua interior y bolsas de aire.

No crees fragmentos con propiedades artificiales para facilitar su movimiento.

---

# 8. DESCENSO SUBMARINO COMPLETO

El descenso de barcos y fragmentos debe ser un proceso físico continuo.

Profundiza en:

- Movimiento vertical.
- Movimiento horizontal.
- Rotación.
- Aceleración angular.
- Resistencia hidrodinámica.
- Masa añadida.
- Inercia.
- Corrientes submarinas.
- Diferencias de presión.
- Interacción con agua circundante.
- Interacción entre fragmentos.
- Cambios de orientación.
- Estabilidad durante el descenso.
- Transformaciones estructurales adicionales.
- Separación de componentes durante el descenso.

Las trayectorias deben surgir de la dinámica del cuerpo y de las fuerzas que actúan sobre él.

No quiero movimientos predeterminados ni rotaciones aleatorias diseñadas para mejorar el espectáculo visual.

---

# 9. INTERACCIÓN CON EL FONDO MARINO Y FORMACIÓN DE PECIOS

Esta área debe desarrollarse con especial profundidad.

El impacto contra el fondo marino no debe tratarse como una simple colisión contra una superficie rígida.

Estudia diferentes tipos de terreno:

- Arena.
- Lodo.
- Arcilla.
- Grava.
- Sedimentos compactados.
- Roca.
- Fondos mixtos.

Profundiza en:

- Penetración.
- Compactación.
- Fricción.
- Deformación del sedimento.
- Desplazamiento de material.
- Resistencia del terreno.
- Asentamiento.
- Enterramiento parcial.
- Deslizamiento.
- Penetración de fragmentos.
- Interacción entre estructuras deformables y terreno.

Diferencia entre impactos sobre fondos blandos y rígidos.

La deformación final del pecio debe depender de las características del fondo, la geometría del fragmento, su masa, velocidad, orientación y propiedades estructurales.

## 9.1. Formación del campo de restos

Representa correctamente:

- Fragmentos de grandes dimensiones.
- Piezas estructurales.
- Elementos desprendidos.
- Distribución espacial.
- Orientación final.
- Distancias entre fragmentos.
- Interacciones entre restos.
- Enterramiento parcial.
- Acumulación de sedimentos.

No utilices distribuciones aleatorias de objetos para simular un campo de restos.

---

# 10. ENVEJECIMIENTO Y DEGRADACIÓN POSTERIOR AL NAUFRAGIO

Diferencia claramente el daño ocurrido durante el hundimiento del deterioro posterior.

Investiga e implementa, cuando corresponda:

- Corrosión.
- Oxidación.
- Corrosión localizada.
- Picaduras.
- Corrosión galvánica.
- Degradación de madera.
- Acción de organismos marinos.
- Formación de depósitos.
- Pérdida progresiva de material.
- Debilitamiento de estructuras.
- Degradación de conexiones.

La degradación debe depender de la naturaleza del material y del entorno.

No apliques el mismo deterioro a todos los componentes.

---

# 11. INVESTIGACIÓN DE NAUFRAGIOS Y COMPARACIÓN CON PECIOS REALES

Esta investigación es permanente y transversal a todas las fases de HUNDIMIENTO.

Debes utilizar SciSpace cuando esté disponible y consultar también fuentes primarias, archivos científicos, informes oficiales, expediciones y documentación oceanográfica.

NO OLVIDES BUSCAR FOTOGRAFÍAS REALES DE PECIOS, ESCANEOS 3D, FOTOGRAMETRÍA, SONARES Y RECONSTRUCCIONES DOCUMENTADAS.

Esta es una de las partes más importantes de todo el proyecto.

No quiero que desarrolles la simulación únicamente basándote en modelos teóricos: debes estudiar cómo terminan realmente los barcos después de naufragar.

Investiga naufragios de distintas épocas, tamaños, materiales y arquitecturas.

Para cada caso útil, estudia:

- Historia y circunstancias documentadas del naufragio.
- Estado estructural anterior al naufragio, cuando se conozca.
- Daños documentados.
- Deformaciones visibles.
- Fracturas.
- Separaciones estructurales.
- Estado de las cubiertas.
- Estado del casco.
- Distribución de fragmentos.
- Posición final de las secciones.
- Relación con el fondo marino.
- Deterioro posterior.

## 11.1. Comparación visual obligatoria

Cuando desarrolles una simulación relevante, busca una referencia real comparable.

Quiero que compares:

1. Fotografías originales del pecio.
2. Fotografías submarinas desde diferentes ángulos.
3. Escaneos y reconstrucciones 3D.
4. Resultados de HUNDIMIENTO.
5. Geometría y deformaciones.
6. Daños estructurales.
7. Distribución final de los fragmentos.

Explica qué características coinciden y cuáles difieren.

No digas que dos estructuras se parecen simplemente por su aspecto general. Analiza los mecanismos físicos que pudieron generar cada deformación.

Distingue siempre entre observaciones reales, hipótesis históricas y resultados de nuestra simulación.

No inventes causas de naufragio ni afirmes que una reconstrucción es exacta cuando la documentación no lo permita.

No centres toda la investigación en el Titanic. Debe servir para cualquier embarcación.

---

# 12. ARQUITECTURA FÍSICA UNIVERSAL

Todos estos sistemas deben integrarse dentro de una arquitectura común y reutilizable.

No quiero implementaciones específicas para cada barco.

El motor debe poder trabajar con:

- Barcos pequeños.
- Buques de pasajeros.
- Cargueros.
- Buques militares.
- Embarcaciones de madera.
- Barcos históricos.
- Barcos modernos.
- Estructuras de geometría compleja.
- Embarcaciones con diferentes configuraciones estructurales.

Los materiales, geometría, conexiones y propiedades físicas deben determinar el comportamiento.

Evita reglas especiales basadas exclusivamente en nombres de barcos.

---

# 13. PRECISIÓN NUMÉRICA Y VALIDACIÓN CIENTÍFICA

Esta sección es obligatoria.

No declares terminado un sistema únicamente porque funcione visualmente.

Cada modelo físico relevante debe tener pruebas específicas.

## 13.1. Conservación y balances

Comprueba:

- Conservación de masa.
- Conservación de cantidad de movimiento.
- Conservación del momento angular.
- Balance energético.
- Energía elástica.
- Energía plástica.
- Energía de fractura.
- Disipación por fricción.
- Disipación numérica.
- Transferencias entre sistemas acoplados.

Identifica cualquier creación artificial de energía o pérdida inexplicada.

## 13.2. Convergencia y estabilidad

Realiza estudios con diferentes resoluciones espaciales y temporales.

Comprueba:

- Dependencia del tamaño de malla.
- Convergencia de resultados.
- Sensibilidad a condiciones iniciales.
- Sensibilidad a parámetros.
- Estabilidad numérica.
- Errores de contacto.
- Autointersecciones.
- Problemas de geometría.
- Artefactos de discretización.

Los resultados deben mantenerse suficientemente consistentes al aumentar la resolución para las magnitudes que se pretenden validar.

## 13.3. Validación experimental

Separa siempre:

- Datos de calibración.
- Datos de validación.
- Predicciones del modelo.
- Resultados numéricos.
- Incertidumbres experimentales.

No utilices los mismos datos para calibrar y demostrar la validez de un modelo.

Compara las simulaciones con experimentos independientes, ensayos de materiales, ensayos de estructuras navales e investigaciones documentadas.

No ajustes artificialmente la masa, el módulo elástico o los parámetros físicos para conseguir coincidencias.

No ocultes errores relevantes.

---

# 14. VISUALIZACIÓN Y CORRESPONDENCIA CON LA FÍSICA

La representación visual debe mostrar fielmente el estado físico de la simulación.

Profundiza en:

- Geometría deformable.
- Superficies fracturadas.
- Espesores reales.
- Bordes desgarrados.
- Pliegues.
- Arrugas.
- Abolladuras.
- Fragmentación.
- Separación de piezas.
- Corrosión.
- Sedimentos.
- Restos submarinos.
- Interacción visual con el agua.

La visualización no debe inventar deformaciones inexistentes ni ocultar errores físicos.

Mantén la identidad visual de Minecraft, con una representación física y gráfica mucho más avanzada, sin transformar el proyecto en otro juego independiente.

La geometría visual debe corresponder al estado de la geometría física.

---

# 15. OPTIMIZACIÓN Y ESCALABILIDAD

Todos estos sistemas deben funcionar dentro de las limitaciones reales de Minecraft.

Investiga y aplica cuando corresponda:

- Multithreading.
- Job Systems.
- SIMD.
- Aceleración GPU.
- Broad phase y narrow phase.
- BVH.
- Culling.
- LOD físico.
- Modelos reducidos.
- Simulación adaptativa.
- Gestión eficiente de memoria.
- Actualización selectiva de elementos.
- Paralelización de cálculos independientes.

No reduzcas arbitrariamente la fidelidad física para conseguir FPS.

Cuando sea necesario utilizar modelos simplificados, documenta qué fenómenos se conservan, cuáles se aproximan y qué error introduce cada simplificación.

---

# 16. HERRAMIENTAS DE DEPURACIÓN E INVESTIGACIÓN

Desarrolla herramientas para visualizar y analizar:

- Tensiones.
- Deformaciones.
- Desplazamientos.
- Velocidades.
- Aceleraciones.
- Presiones.
- Caudales.
- Temperaturas cuando proceda.
- Daños acumulados.
- Propagación de grietas.
- Estado de conexiones.
- Fuerzas de contacto.
- Energías.
- Masa.
- Centro de gravedad.
- Centro de carena.
- Movimiento de fragmentos.
- Penetración en el sedimento.

También quiero registros reproducibles que permitan reconstruir una prueba y comparar distintas versiones del motor.

---

# 17. INTEGRACIÓN ENTRE LOS SISTEMAS

No desarrolles estos fenómenos como módulos independientes que no interactúan.

El objetivo es una simulación integral.

Ejemplos de interacciones que deben funcionar:

- Una colisión deforma el casco.
- La deformación modifica la geometría de la abertura.
- La abertura modifica el caudal de entrada.
- La inundación modifica el peso y la distribución de masas.
- El cambio de masas modifica la estabilidad.
- El movimiento modifica las presiones interiores.
- La estructura debilitada recibe nuevas cargas.
- Las conexiones fallan progresivamente.
- Las secciones se separan.
- Cada sección continúa con su propia dinámica.
- Los fragmentos descienden.
- Los fragmentos chocan con otros restos.
- El impacto contra el fondo modifica su geometría.
- Los restos interactúan con el sedimento.
- Después puede continuar la degradación ambiental.

Esta cadena representa el tipo de comportamiento integral que quiero conseguir.

---

# 18. PROCEDIMIENTO DE DESARROLLO

No quiero que intentes implementar todo simultáneamente.

Antes de comenzar:

1. Audita el código actual.
2. Identifica los sistemas ya implementados.
3. Determina su grado real de validación.
4. Identifica dependencias entre ellos.
5. Detecta errores, simplificaciones y parámetros artificiales.
6. Identifica qué falta para cumplir estas especificaciones.
7. Organiza el trabajo en fases y subfases.

Para cada sistema:

1. Investigación científica.
2. Definición del modelo matemático.
3. Identificación de parámetros y unidades.
4. Implementación.
5. Pruebas unitarias.
6. Pruebas de integración.
7. Validación experimental.
8. Comparación con evidencias de pecios reales.
9. Optimización.
10. Documentación del resultado.

No declares una fase terminada cuando simplemente compila o produce una animación convincente.

No avances sobre fundamentos físicos que todavía presenten errores graves sin documentarlos.

Conserva las implementaciones funcionales, utiliza control de versiones y evita cambios destructivos innecesarios.

---

# 19. INFORMES Y TRANSPARENCIA

Durante el desarrollo quiero que documentes claramente:

- Qué has implementado.
- Qué existía previamente.
- Qué has mejorado.
- Qué modelos físicos utilizas.
- Qué investigaciones respaldan las decisiones.
- Qué pruebas has ejecutado.
- Qué resultados has obtenido.
- Qué errores has detectado.
- Qué limitaciones persisten.
- Qué falta por desarrollar.

No inventes pruebas ni resultados.

No presentes estimaciones como mediciones.

No confundas una mejora visual con una mejora física.

No declares que algo está científicamente validado sin pruebas suficientes.

---

# 20. PRINCIPIO FINAL DE HUNDIMIENTO

Quiero que cada barco de HUNDIMIENTO se comporte según su construcción, materiales, geometría, estado estructural, condiciones ambientales y daños recibidos.

No quiero que los barcos tengan secuencias de hundimiento prefabricadas.

No quiero destrucciones guionizadas.

No quiero puntos de vida genéricos.

No quiero fragmentos con propiedades artificiales.

No quiero deformaciones puramente visuales.

No quiero parámetros modificados arbitrariamente para conseguir resultados espectaculares.

Quiero que la simulación produzca de manera coherente los daños, inundaciones, roturas, separaciones, hundimientos y pecios a partir de las leyes físicas implementadas y de las aproximaciones explícitamente justificadas.

La investigación de pecios y naufragios reales debe acompañar permanentemente este proceso. Busca sus fotografías, estudia sus escaneos y reconstrucciones, analiza sus daños y utiliza esas evidencias para cuestionar y mejorar nuestros modelos.

**PRIORIDAD ABSOLUTA: PROFUNDIDAD FÍSICA, EVIDENCIA CIENTÍFICA, COHERENCIA ENTRE SISTEMAS Y VALIDACIÓN REAL.**

No quiero que HUNDIMIENTO simplemente parezca realista.

Quiero que sus resultados estén fundamentados en modelos físicos, pruebas reproducibles y comparación con el comportamiento documentado de embarcaciones y naufragios reales.

Desarrolla todo lo anterior como una ampliación coherente de HUNDIMIENTO, respetando su arquitectura y todas las especificaciones previas.