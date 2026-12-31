# TITANIC PHYSICS — MASTER DEVELOPMENT DIRECTIVE
## EL PROYECTO DEFINITIVO DE SIMULACIÓN NAVAL FÍSICA PARA MINECRAFT

**DOCUMENTO MAESTRO DE INVESTIGACIÓN, INGENIERÍA, RECONSTRUCCIÓN DE PECIOS REALES, DESTRUCCIÓN E IMPLEMENTACIÓN.**

---

# 0. MISIÓN: QUÉ ESTAMOS INTENTANDO CONSTRUIR

Quiero desarrollar uno de los mods de simulación naval más avanzados que se hayan creado para Minecraft.

No quiero un mod convencional de barcos.

No quiero que un barco sea simplemente una estructura que flota, se desplaza y se rompe cuando recibe suficiente daño.

Quiero desarrollar una simulación en la que una embarcación tenga una estructura física real, materiales con propiedades individuales, conexiones estructurales, geometría deformable, inundación, estabilidad, hidrodinámica, colisiones, fracturas, separación de secciones y formación de pecios.

La construcción debe conservar la identidad visual de Minecraft, pero la física debe ir muchísimo más allá de los bloques convencionales.

El objetivo es poder construir un barco como el RMS Titanic, ponerlo en el océano, observar cómo se comporta, someterlo a diferentes condiciones físicas, dañarlo, inundarlo, deformarlo, provocar su separación estructural y finalmente estudiar el pecio que queda en el fondo.

**Lo más importante de todo este proyecto es que el resultado físico sea coherente con la realidad.**

No quiero efectos visuales espectaculares que estén respaldados por una física incorrecta.

No quiero deformaciones de plastilina.

No quiero barcos que se estiren como goma.

No quiero inundaciones mediante porcentajes artificiales.

No quiero roturas predeterminadas.

No quiero que un barco se hunda porque un temporizador lo ha decidido.

Quiero que todos estos fenómenos surjan de la interacción entre los materiales, las fuerzas, la geometría, la estructura, el agua, el aire y el entorno.

La ambición es enorme. No debes reducirla silenciosamente porque sea difícil.

Sin embargo, tampoco debes fingir que es posible reproducir toda la física de un océano real con precisión absoluta y coste insignificante. Quiero máxima fidelidad científicamente justificable, modelos apropiados, aproximaciones declaradas y resultados verificables.

---

# 1. REGLAS INNEGOCIABLES DEL PROYECTO

Estas reglas se aplican a todas las fases.

1. Conserva todos los objetivos físicos que hemos establecido anteriormente.
2. No elimines características porque sean difíciles.
3. No sustituyas física por animaciones.
4. No sustituyas deformación por cambios de textura.
5. No utilices puntos de vida genéricos para representar materiales.
6. No utilices tiempos prefijados para hundimientos o roturas.
7. No asignes velocidades arbitrarias a los fragmentos.
8. No hagas que todos los materiales se comporten igual.
9. No utilices un único modelo mecánico para todas las estructuras.
10. No inventes propiedades materiales.
11. No inventes datos históricos.
12. No confundas escenas cinematográficas con evidencia histórica.
13. No declares una función implementada si solamente existe su interfaz.
14. No declares una función terminada porque compile.
15. No reduzcas el alcance sin documentar el motivo.
16. No dupliques motores físicos existentes.
17. No cambies arbitrariamente la arquitectura o las dependencias.
18. No destruyas funcionalidades que ya funcionan.
19. No realices modificaciones masivas sin copias de seguridad.
20. No ocultes los problemas técnicos: identifícalos y explica sus causas.

No quiero que respondas a este documento con promesas generales.

Quiero que lo conviertas en un proceso real de investigación, programación, experimentación y validación.

---

# 2. INVESTIGACIÓN OBLIGATORIA DE NAUFRAGIOS REALES

Esta es una de las partes más importantes de todo el proyecto.

**QUIERO QUE ESTUDIES NAUFRAGIOS REALES, PECIOS REALES, FOTOGRAFÍAS REALES, ESCANEOS 3D Y DOCUMENTACIÓN DE INGENIERÍA.**

No quiero que desarrolles la destrucción de un barco basándote únicamente en tu imaginación.

Quiero que observes cómo quedan realmente las estructuras navales después de sufrir daños, separarse, hundirse y entrar en contacto con el fondo marino.

Necesito una investigación visual y técnica.

## 2.1. RMS Titanic: nuestro principal caso de estudio

Estudia exhaustivamente el RMS Titanic.

Fuentes de partida:

- NOAA: https://sanctuaries.noaa.gov/maritime/titanic/expedition_results.html
- Woods Hole Oceanographic Institution: https://www.whoi.edu/oceanus/feature/the-quest-to-map-titanic/
- National Geographic: https://www.nationalgeographic.com/magazine/article/titanic-shipwreck-revealed-complete-mosaic-images-b
- Reconstrucción académica del hundimiento publicada en 2025: https://discovery.ucl.ac.uk/id/eprint/10219524/

Quiero que estudies:

**Proa:**
- Geometría conservada.
- Deformaciones.
- Estado de las cubiertas.
- Estado del casco.
- Aberturas.
- Superestructuras.
- Estructura inferior.
- Contacto con el fondo.
- Penetración en los sedimentos.
- Distribución de restos.

**Popa:**
- Destrucción estructural.
- Deformaciones globales.
- Colapso de cubiertas.
- Estado de los refuerzos.
- Fragmentación.
- Deformación de chapas.
- Estructuras internas expuestas.
- Restos de maquinaria.
- Distribución de los fragmentos.
- Estado final sobre el lecho marino.

**Campo de escombros:**
- Distribución espacial de los objetos.
- Separación entre fragmentos.
- Piezas grandes y pequeñas.
- Elementos estructurales.
- Restos de maquinaria.
- Objetos interiores.
- Geometría y orientación de los elementos.

No quiero estudiar solamente las dos grandes secciones.

Quiero observar el conjunto del pecio y comprender cómo se relacionan los restos individuales con la estructura original.

## 2.2. SS Thistlegorm

Fuente:

https://thethistlegormproject.com/3d-photogrammetry-survey/

Estudia su reconstrucción fotogramétrica.

Analiza:

- Geometría del casco.
- Estado de las cubiertas.
- Estructuras abiertas.
- Elementos desprendidos.
- Interior de las bodegas.
- Fragmentos de maquinaria y carga.
- Relación entre estructura y lecho marino.
- Distribución de objetos.
- Geometría del pecio en sus distintas regiones.

Presta especial atención a los modelos tridimensionales y a las fotografías superpuestas que permiten reconstruir la geometría real.

## 2.3. Costa Concordia

Investiga el informe técnico completo:

https://www.maritimeprofessional.com/news/costa-concordia-accident-report-published-234882

También:

https://cedre.fr/en/resources/incident-information-sheets/costa-concordia

Estudia:

- Daños por contacto con terreno rocoso.
- Aberturas del casco.
- Chapas deformadas.
- Estructura interior afectada.
- Compartimentos inundados.
- Deformaciones locales.
- Estabilidad con averías.
- Contacto prolongado con el fondo.
- Geometría final de la embarcación.
- Interacción entre casco y terreno.

Distingue claramente los daños producidos durante el accidente de los cambios posteriores durante las operaciones de salvamento.

## 2.4. Andrea Doria

Investiga su colisión y su pecio.

Busca documentación submarina, imágenes, vídeos de inspección y estudios sobre su geometría final.

Presta atención a:

- Daños en el casco.
- Grandes deformaciones.
- Estructuras interiores expuestas.
- Superestructuras.
- Inclinación.
- Cambios de geometría.
- Contacto con el fondo.
- Conservación de algunas estructuras y colapso de otras.

No inventes características que no puedas documentar.

## 2.5. Britannic

Investiga el pecio del HMHS Britannic.

Analiza:

- Geometría general.
- Estado de la proa.
- Estado de la popa.
- Posición final.
- Inundación de estructuras.
- Configuración de cubiertas.
- Daños y deformaciones observables.
- Distribución espacial de los elementos.
- Interacción con el lecho marino.

## 2.6. Otros pecios

No te limites a estos barcos.

Busca naufragios de distintas épocas, tamaños, materiales y causas.

Incluye cuando exista documentación suficiente:

- Buques de acero.
- Buques de hierro.
- Barcos de madera.
- Mercantes.
- Transatlánticos.
- Buques de guerra.
- Pecios fragmentados.
- Pecios parcialmente conservados.
- Embarcaciones que impactaron contra roca.
- Embarcaciones que se hundieron en sedimentos blandos.
- Embarcaciones que se separaron estructuralmente.

La selección de pecios debe servir para estudiar mecanismos físicos diferentes.

No quiero diez naufragios que se utilicen para demostrar exactamente el mismo fenómeno.

---

# 3. VER TAMBIÉN LA PELÍCULA TITANIC DE 1997

Y sí: quiero que estudies también la película Titanic de James Cameron, de 1997.

JAJAJA. Quiero que la veas como una referencia visual adicional para nuestro proyecto.

Pero hay una condición fundamental:

**LA PELÍCULA ES UNA REFERENCIA CINEMATOGRÁFICA, NO UNA FUENTE CIENTÍFICA.**

Quiero que examines especialmente las escenas de:

- Colisión con el iceberg.
- Primeros daños.
- Entrada progresiva de agua.
- Inclinación del barco.
- Pérdida de estabilidad.
- Deformación estructural.
- Separación del casco.
- Conexiones residuales.
- Movimiento relativo de las secciones.
- Comportamiento de la popa.
- Separación definitiva.
- Flotabilidad posterior de las secciones.
- Descenso submarino.
- Movimiento de las estructuras.

Para cada fenómeno quiero que compares:

1. Cómo lo representa la película.
2. Qué muestran los testimonios históricos.
3. Qué muestran las fotografías del pecio.
4. Qué dicen las investigaciones de ingeniería.
5. Qué partes son compatibles con la evidencia.
6. Qué partes son dramatizaciones.
7. Qué partes siguen siendo inciertas.

No quiero copiar una escena de la película como si fuera una secuencia física obligatoria.

Quiero identificar los comportamientos interesantes y determinar cómo podrían producirse físicamente.

Si no tienes acceso legítimo a la película completa, dilo claramente. No finjas haberla visto. Utiliza únicamente material audiovisual y referencias disponibles legítimamente, y especifica las limitaciones.

No reproduzcas diálogos, guiones ni fragmentos extensos de la película. El objetivo es analizar el comportamiento visual y físico.

---

# 4. METODOLOGÍA DE INVESTIGACIÓN COMPARATIVA

No basta con recopilar imágenes.

Quiero un sistema de comparación estructurado.

Para cada pecio seleccionado:

1. Identifica el barco original.
2. Consigue planos o documentación geométrica cuando existan.
3. Consigue imágenes del pecio.
4. Consigue levantamientos 3D cuando existan.
5. Identifica las deformaciones observables.
6. Identifica las zonas que han perdido material.
7. Analiza las conexiones y estructuras restantes.
8. Investiga los mecanismos físicos que pudieron generar el estado observado.
9. Separa hechos observados de hipótesis.
10. Construye un caso de referencia para Titanic Physics.

## 4.1. Clasificación de evidencia

Cada observación debe clasificarse como:

- Evidencia directa: fotografía, escaneo, medición o plano.
- Evidencia documental: informe técnico o testimonio documentado.
- Interpretación de ingeniería.
- Reconstrucción numérica.
- Hipótesis.
- Representación cinematográfica.

No mezcles estas categorías.

## 4.2. Comparación geométrica

Cuando existan modelos tridimensionales:

- Compara la geometría original y la geometría del pecio.
- Identifica regiones deformadas.
- Calcula diferencias de superficie.
- Compara perfiles.
- Compara curvaturas.
- Examina espesores cuando haya datos.
- Identifica superficies perdidas.
- Identifica regiones colapsadas.
- Examina la separación de secciones.
- Compara la distribución espacial de fragmentos.

No quiero que la comparación dependa únicamente de la apariencia de las imágenes.

Utiliza mediciones geométricas siempre que los datos lo permitan.

## 4.3. No confundir daños del accidente con evolución posterior

Este punto es especialmente importante.

Un pecio fotografiado después de décadas bajo el mar presenta una combinación de:

- Daños producidos durante el accidente.
- Daños producidos durante el hundimiento.
- Daños causados por el impacto con el fondo.
- Cambios posteriores durante su permanencia en el fondo marino.
- Alteraciones debidas al entorno.

Nuestro sistema principal debe representar la fase del accidente, hundimiento y asentamiento final.

No confundas corrosión de décadas, colonización biológica o deterioro posterior con deformaciones producidas durante el accidente.

Puedes estudiar esos efectos para interpretar correctamente las fotografías, pero no conviertas nuestro objetivo actual en una simulación de envejecimiento del pecio.

---

# 5. PRIORIDAD ABSOLUTA: SOLUCIONAR LA DEFORMACIÓN ACTUAL

El problema actual del mod es grave.

Cuando el barco se deforma, parece plastilina.

Hay estiramientos absurdos, piezas retorcidas, geometrías defectuosas y resultados que no se parecen a una estructura naval real.

Esta es la primera prioridad de implementación.

No quiero que continúes añadiendo sistemas de destrucción mientras el sistema básico de deformación sea incorrecto.

## 5.1. Auditoría del sistema actual

Examina todo el código relacionado con:

- Geometría.
- Mallas.
- Vértices.
- Caras.
- Triangulación.
- Transformaciones.
- Sistemas de coordenadas.
- Deformación.
- Elasticidad.
- Plasticidad.
- Contactos.
- Colisiones.
- Fracturas.
- Fragmentación.
- Actualización visual.
- Estado físico de las piezas.
- Interacción con Aeronautics y Sable, si corresponde.

Identifica la causa exacta de cada problema.

No quiero que reduzcas arbitrariamente la deformación.

No quiero que elimines efectos visuales y declares corregido el problema.

Necesito corregir el mecanismo que está produciendo deformaciones incorrectas.

## 5.2. Prohibido utilizar deformaciones arbitrarias de vértices

No quiero un sistema en el que cada vértice se desplace siguiendo una fórmula visual independiente.

La deformación debe respetar:

- Continuidad del material.
- Geometría.
- Condiciones de apoyo.
- Conexiones.
- Tensiones.
- Deformaciones.
- Propiedades físicas.
- Conservación de masa.
- Equilibrio de fuerzas.
- Contacto con otras estructuras.

Los desplazamientos deben proceder del modelo físico.

## 5.3. El acero no es plastilina

Distingue entre:

- Elasticidad.
- Fluencia.
- Plasticidad.
- Endurecimiento por deformación.
- Localización de deformación.
- Estricción.
- Pandeo.
- Arrugamiento.
- Desgarro.
- Fractura.
- Separación.

Una chapa de acero puede doblarse sin romperse.

También puede sufrir una deformación permanente.

Pero no puede estirarse ilimitadamente como si fuera una goma.

## 5.4. No existe un límite universal del 20 %

No utilices el 20 % de elongación como límite universal de rotura del acero.

La elongación de una probeta en un ensayo de tracción no es equivalente a un umbral de fractura universal para cada cara de una malla.

Los criterios de fallo deben depender de:

- Grado del material.
- Espesor.
- Estado de tensiones.
- Triaxialidad.
- Parámetro de Lode cuando corresponda.
- Velocidad de deformación.
- Temperatura cuando sea relevante.
- Geometría.
- Defectos.
- Condiciones de apoyo.
- Método de calibración.

Investiga modelos de plasticidad y fractura apropiados.

---

# 6. ARQUITECTURA GEOMÉTRICA DE ALTA CALIDAD

Quiero separar claramente la geometría de construcción, la geometría física y la geometría visual.

No tienen por qué ser exactamente la misma representación interna.

## 6.1. Construcción

El barco sigue construyéndose mediante bloques y piezas con estética Minecraft.

No quiero perder la facilidad de construcción.

## 6.2. Modelo físico

La estructura debe tener una representación adecuada para sus cálculos.

Evalúa:

- Elementos de lámina para chapas.
- Elementos de viga para refuerzos.
- Elementos sólidos para regiones locales.
- Conexiones mecánicas.
- Geometría deformable.
- Contactos.
- Fractura.

No conviertas todo el barco en una única malla genérica que se deforme indiscriminadamente.

## 6.3. Modelo visual

La representación visual debe seguir el estado físico.

Cuando una chapa se dobla, la geometría visible debe doblarse.

Cuando una conexión se rompe, la separación debe ser visible.

Cuando una estructura colapsa, debe ocupar una posición físicamente coherente.

Las texturas y los bloques deben conservar la estética de Minecraft.

No quiero que el barco se transforme en una superficie lisa que parezca otro videojuego.

## 6.4. Evitar defectos geométricos

Controla:

- Vértices duplicados.
- Elementos degenerados.
- Inversión de elementos.
- Normales incorrectas.
- Triángulos excesivamente distorsionados.
- Penetración entre superficies.
- Intersecciones.
- Agujeros visuales.
- Superficies desconectadas.
- Espesores imposibles.
- Escalados involuntarios.
- Pérdidas de geometría.

Cuando una malla alcance un estado geométrico inadecuado, investiga refinamiento, remallado o cambio de representación.

No permitas que la simulación continúe con una geometría inválida sin diagnosticarlo.

---

# 7. MODELOS DE MATERIALES Y MECÁNICA CONSTITUTIVA

Cada material debe disponer de propiedades físicas justificadas.

Investiga y modela:

- Densidad.
- Módulo de Young.
- Módulo de cortante.
- Coeficiente de Poisson.
- Límite elástico.
- Resistencia última.
- Curva tensión-deformación.
- Endurecimiento.
- Ductilidad.
- Tenacidad.
- Dureza.
- Tenacidad de fractura.
- Anisotropía.
- Sensibilidad a velocidad de deformación.
- Temperatura.
- Estado de daño.
- Deformación plástica acumulada.

Selecciona modelos apropiados para cada material.

Para el acero, investiga plasticidad J2/von Mises, endurecimiento isotrópico o cinemático cuando sea apropiado, y modelos de daño y fractura calibrados.

Para madera, utiliza propiedades anisotrópicas según la fibra.

Para vidrio, contempla fragilidad y fragmentación.

Para hielo, utiliza modelos específicos de fractura y trituración.

Para roca y sedimentos, utiliza modelos apropiados a sus propiedades.

No utilices una curva genérica para todos.

## 7.1. Titanic histórico

El Titanic era un buque de construcción histórica.

No debes asignarle automáticamente propiedades de acero naval moderno.

Investiga los materiales originales, sus características conocidas, sus remaches y sus métodos de construcción.

Distingue los valores documentados de los estimados.

Si no hay información suficiente, utiliza intervalos y análisis de sensibilidad, no números inventados.

---

# 8. ESTRUCTURA NAVAL COMPLETA

La estructura debe comportarse como un sistema integrado.

Representa:

- Quilla.
- Doble fondo.
- Planchas del casco.
- Cuadernas.
- Longitudinales.
- Mamparos.
- Cubiertas.
- Vigas.
- Columnas.
- Refuerzos.
- Superestructura.
- Soldaduras.
- Remaches.
- Otras conexiones existentes.

Investiga:

- Flexión longitudinal.
- Hogging.
- Sagging.
- Torsión.
- Cortante.
- Pandeo local.
- Pandeo global.
- Post-pandeo.
- Redistribución de cargas.
- Pérdida de rigidez.
- Resistencia residual.
- Colapso progresivo.

No quiero que cada pieza se comporte como un objeto aislado.

Una deformación local debe modificar las fuerzas que recibe el resto de la estructura cuando exista una conexión física que las transmita.

---

# 9. DAÑO MATERIAL, FRACTURA Y DESTRUCCIÓN

Quiero que cada pieza pueda conservar un historial de daño individual.

Incluye:

- Marcas.
- Arañazos.
- Abrasión.
- Abolladuras.
- Deformación elástica.
- Deformación plástica.
- Pandeo.
- Grietas.
- Microgrietas mediante modelos apropiados.
- Fractura dúctil.
- Fractura frágil.
- Desgarro.
- Perforación.
- Separación de material.
- Fragmentación.

Cada zona de una pieza puede tener un estado diferente.

## 9.1. Propagación de grietas

Investiga:

- Modos I, II y III.
- Modo mixto.
- Inicio de grietas.
- Propagación.
- Ramificación.
- Coalescencia.
- Desviación.
- Interacción con uniones.
- Concentraciones de tensión.
- Energía de fractura.

Estudia modelos cohesivos y métodos adecuados de fractura.

La evolución debe estar regularizada respecto de la malla cuando sea necesario.

## 9.2. Fractura y separación física

Cuando una pieza se rompa:

- Debe crearse una discontinuidad geométrica real.
- Deben aparecer superficies de fractura.
- Las partes deben separarse.
- Debe conservarse su masa.
- Debe conservarse correctamente el momento.
- Debe contabilizarse la energía disipada.
- Deben mantenerse los daños anteriores.
- Debe continuar la simulación de cada fragmento.

No quiero una textura de grieta encima de dos superficies que siguen unidas físicamente.

## 9.3. Conexiones

Las soldaduras, remaches y demás conexiones necesitan modelos independientes.

Para los remaches del Titanic, considera:

- Cortante.
- Aplastamiento.
- Deslizamiento.
- Deformación.
- Fallo del remache.
- Fallo de la chapa.
- Arrancamiento.
- Desgarro.
- Comportamiento colectivo de grupos de remaches.

No conviertas las conexiones en un simple enlace invisible.

---

# 10. DESTRUCCIÓN DE UN BARCO COMPLETO

Quiero que la destrucción pueda producirse a distintas escalas.

**Daño superficial:** arañazos y abolladuras.

**Deformación:** flexión, pandeo y arrugamiento.

**Daño estructural:** grietas, roturas de conexiones y pérdida de resistencia.

**Rotura parcial:** secciones y elementos que permanecen conectados.

**Rotura completa:** separación de grandes partes.

**Destrucción final:** colapso, fragmentación y deformación residual.

No quiero que todos los barcos terminen con la misma apariencia.

Una misma estructura puede producir resultados diferentes según:

- Materiales.
- Geometría.
- Espesor.
- Distribución de masa.
- Conexiones.
- Condiciones de inundación.
- Velocidades.
- Orientación.
- Contactos.
- Oleaje.
- Estado estructural anterior.

---

# 11. ROTURA PROGRESIVA Y CONEXIONES RESIDUALES

Este fenómeno es especialmente importante para reproducir el comportamiento observado y discutido del Titanic.

Una embarcación enorme puede comenzar a fracturarse sin separarse inmediatamente por completo.

Quiero que puedan existir:

- Chapas parcialmente separadas.
- Cubiertas todavía conectadas.
- Elementos del doble fondo que continúan soportando carga.
- Vigas deformadas.
- Refuerzos que mantienen continuidad.
- Conexiones debilitadas.
- Grandes movimientos relativos entre secciones.

Las partes pueden deformarse mientras continúan conectadas.

Cuando las últimas conexiones fallan, se convierten en cuerpos físicos independientes.

No utilices uniones invisibles ni bisagras rígidas artificiales para mantener dos secciones juntas.

Las conexiones deben tener propiedades y geometría.

## 11.1. Movimiento independiente

Cada sección conservará:

- Masa.
- Geometría.
- Centro de masa.
- Tensor de inercia.
- Velocidad.
- Velocidad angular.
- Estado de deformación.
- Daños.
- Agua interior.
- Aire atrapado.
- Propiedades materiales.

## 11.2. Flotabilidad residual

Una sección puede continuar flotando después de separarse.

Su comportamiento dependerá de:

- Volumen desplazado.
- Compartimentos estancos.
- Aberturas.
- Agua acumulada.
- Aire atrapado.
- Centro de gravedad.
- Estabilidad.
- Geometría.
- Presión.

No utilices temporizadores.

Una sección puede flotar, inclinarse, inundarse, volcar y hundirse según sus condiciones reales.

---

# 12. AGUA, INUNDACIÓN Y AIRE

Nuestro sistema de agua está cerca de completarse, según el estado actual del proyecto.

**No quiero que Claude se distraiga añadiendo características nuevas al agua mientras la deformación sigue defectuosa.**

Primero termina de estabilizar, comprobar y cerrar correctamente la implementación existente.

Después, integra las correcciones geométricas y estructurales con la inundación.

El sistema existente debe contemplar:

- Flujo a través de aberturas.
- Presión.
- Caudal.
- Velocidad.
- Turbulencia.
- Obstáculos.
- Chorros.
- Superficies libres.
- Movimiento del agua.
- Flujo entre compartimentos.
- Reflujo.
- Desbordamiento.
- Agua sobre cubiertas.
- Aire comprimido.
- Aire atrapado.
- Burbujas.
- Comunicación entre espacios.

La masa de agua debe conservarse.

El aire debe tener un comportamiento apropiado.

Las deformaciones deben modificar las aberturas y el agua debe producir cargas sobre las estructuras.

No quiero agua que aparezca artificialmente ni compartimentos que se llenen mediante porcentajes arbitrarios.

---

# 13. PRESIÓN DIFERENCIAL Y COLAPSO

Profundiza en la presión interior y exterior.

La presión hidrostática debe depender de las condiciones físicas del agua.

La presión del aire interior debe calcularse por separado.

La estructura debe responder a la presión diferencial.

Investiga:

- Flexión de paneles.
- Pandeo.
- Deformación de mamparos.
- Colapso local.
- Apertura de fallos.
- Igualación de presiones.
- Compresión del aire.
- Expansión.
- Aperturas que aparecen durante la deformación.

No hagas que el barco implosione automáticamente al alcanzar cierta profundidad.

El resultado debe depender del diseño estructural y de las presiones reales.

---

# 14. HIDROSTÁTICA Y ESTABILIDAD

El barco debe tener una respuesta física completa.

Calcula:

- Masa total.
- Distribución de masa.
- Centro de gravedad.
- Centro de carena.
- Volumen desplazado.
- Empuje.
- Calado.
- Asiento.
- Escora.
- Estabilidad inicial.
- Altura metacéntrica.
- Curvas GZ.
- Estabilidad dinámica.
- Efecto de superficies libres.
- Reserva de flotabilidad.
- Estabilidad con averías.

La masa del agua interior debe incorporarse correctamente.

No contabilices dos veces el agua y el desplazamiento.

Cuando una sección se desprenda, su masa y su estado deben separarse del barco principal.

---

# 15. OCÉANO, OLEAJE E HIDRODINÁMICA

El agua exterior debe tener una representación física adecuada.

Profundiza en:

- Densidad.
- Viscosidad.
- Temperatura.
- Salinidad.
- Presión.
- Corrientes.
- Velocidad.
- Turbulencia.
- Capas límite.
- Separación del flujo.
- Vórtices.
- Estelas.
- Resistencia hidrodinámica.
- Masa añadida.
- Oleaje.
- Slamming.
- Agua embarcada.
- Presiones transitorias.
- Cavitación cuando corresponda.

Selecciona modelos científicos adecuados.

Considera Navier-Stokes, FVM, SPH, VOF, RANS, URANS y LES cuando corresponda.

No intentes simular el océano completo mediante un método excesivamente costoso si existen aproximaciones justificadas.

---

# 16. COLISIONES UNIVERSALES

El sistema debe funcionar para cualquier material y cuerpo.

Incluye:

- Barco contra hielo.
- Barco contra roca.
- Barco contra otro barco.
- Barco contra pecio.
- Barco contra fondo.
- Fragmentos entre sí.
- Estructuras interiores.
- Objetos parcialmente sumergidos.

Calcula:

- Contacto.
- Área de contacto.
- Presión.
- Impulso.
- Momento.
- Deformación.
- Fricción.
- Energía absorbida.
- Fractura.
- Desprendimiento.
- Contactos secundarios.

El hielo debe tener propiedades propias.

Las rocas deben comportarse de forma diferente.

Los sedimentos deben responder según sus propiedades.

No utilices un sistema de colisión genérico que destruya cualquier objeto de la misma manera.

---

# 17. DESCENSO SUBMARINO Y FRAGMENTOS

Cuando una sección o fragmento se desprenda, debe seguir participando en la simulación.

Cada cuerpo conservará masa, geometría, densidad, centro de gravedad, inercia, velocidad y rotación.

Su movimiento dependerá de:

- Gravedad.
- Flotabilidad.
- Arrastre.
- Masa añadida.
- Corrientes.
- Profundidad.
- Geometría.
- Orientación.
- Distribución de masa.

Una chapa no se moverá igual que una viga o un casco completo.

Los fragmentos pueden colisionar, rotar, deformarse de nuevo y llegar al fondo con orientaciones diferentes.

---

# 18. IMPACTO Y ASENTAMIENTO EN EL FONDO MARINO

El fondo tendrá propiedades propias.

Contempla:

- Arena.
- Lodo.
- Arcilla.
- Grava.
- Roca.
- Sedimentos mixtos.

Calcula:

- Penetración.
- Compactación.
- Fricción.
- Resistencia al corte.
- Distribución de cargas.
- Deslizamiento.
- Rotación.
- Deformación del suelo.
- Deformación del pecio.
- Enterramiento parcial.
- Formación de depresiones.
- Nubes de sedimentos.

No quiero un pecio colocado artificialmente sobre una superficie plana.

Su geometría final debe surgir de toda la simulación previa.

El alcance termina con el estado final de asentamiento. No necesitamos añadir corrosión de décadas ni evolución biológica del pecio.

---

# 19. VALIDACIÓN CIENTÍFICA Y VISUAL

Todo sistema importante debe compararse con resultados de referencia.

Quiero una validación de varios niveles.

**Nivel 1: pruebas analíticas.**

Problemas sencillos con soluciones conocidas.

**Nivel 2: pruebas experimentales.**

Probetas, paneles, chapas, conexiones y estructuras.

**Nivel 3: pruebas estructurales.**

Paneles reforzados, vigas, cajas y estructuras navales.

**Nivel 4: pruebas de interacción.**

Deformación con inundación, colisión con presión, estabilidad con superficies libres.

**Nivel 5: casos históricos.**

Titanic, Costa Concordia, Thistlegorm y otros pecios documentados.

## 19.1. Comparaciones cuantitativas

Cuando existan datos suficientes, compara:

- Desplazamientos.
- Deformaciones.
- Curvaturas.
- Espesores.
- Geometría.
- Áreas dañadas.
- Dimensiones de aberturas.
- Posiciones de fragmentos.
- Orientaciones.
- Configuración final.
- Energía y cargas cuando existan datos experimentales o reconstrucciones fiables.

Presenta diferencias y errores.

## 19.2. Comparaciones visuales

Crea imágenes lado a lado:

- Fotografía real.
- Escaneo o reconstrucción de referencia.
- Resultado de Titanic Physics.

Utiliza perspectivas comparables cuando sea posible.

No quiero una comparación en la que una imagen esté tomada desde arriba y otra desde un ángulo completamente distinto.

Compara las formas, los perfiles y las deformaciones.

## 19.3. Registro de incertidumbre

No todos los naufragios tienen información suficiente.

Cuando falten datos:

- Identifica lo que se observa.
- Identifica lo que se desconoce.
- Explica las hipótesis.
- Ofrece intervalos de propiedades cuando corresponda.
- Realiza análisis de sensibilidad.
- No inventes la respuesta histórica.

---

# 20. HERRAMIENTAS DE DIAGNÓSTICO

Quiero que el motor disponga de herramientas técnicas para observar qué está ocurriendo.

Desarrolla o mejora una visualización de:

- Tensiones.
- Deformaciones principales.
- Deformación plástica.
- Espesor.
- Curvaturas.
- Pandeo.
- Grietas.
- Daño.
- Fracturas.
- Conexiones.
- Fuerzas.
- Momentos.
- Contactos.
- Penetración.
- Velocidad.
- Aceleración.
- Energía.
- Presión.
- Caudal.
- Estado de inundación.

Quiero poder seleccionar una pieza y conocer su estado físico.

También quiero registrar el historial de evolución.

Cuando sea posible, permite:

- Pausar.
- Avanzar paso a paso.
- Reproducir.
- Revisar estados anteriores.
- Inspeccionar eventos.
- Comparar simulaciones.

No necesitas guardar todos los datos a máxima frecuencia indefinidamente. Diseña un registro eficiente.

---

# 21. PRUEBAS ESPECÍFICAS OBLIGATORIAS PARA LA DEFORMACIÓN

No quiero pasar a otras fases hasta que estas pruebas funcionen.

### TEST A: chapa de acero bajo tracción

Comprueba la respuesta elástica, la fluencia, la plasticidad y el comportamiento hasta el criterio de fallo.

Compara con una curva material documentada.

### TEST B: chapa bajo compresión

Comprueba flexión, arrugamiento y pandeo.

No debe estirarse ni convertirse en una superficie de goma.

### TEST C: chapa sometida a flexión

Comprueba la distribución de deformaciones a través del espesor.

### TEST D: panel reforzado

Comprueba la interacción entre chapa y rigidizadores.

### TEST E: unión remachada

Comprueba deslizamiento, transferencia de carga, deformación y posibles modos de fallo.

### TEST F: grieta y fractura

Comprueba inicio, propagación y separación física.

### TEST G: casco deformable

Comprueba que la deformación local se transmite correctamente a las estructuras conectadas.

### TEST H: colapso de cubierta

Comprueba que diferentes elementos pueden perder estabilidad y colapsar sin deformaciones arbitrarias.

### TEST I: separación de secciones

Comprueba que las partes conservan su movimiento y estado físico.

### TEST J: impacto contra el fondo

Comprueba la deformación localizada de la región de contacto, la reacción del suelo y los efectos sobre el resto del casco.

Cada prueba debe tener criterios de aceptación medibles.

---

# 22. REQUISITOS NUMÉRICOS Y CONSERVACIÓN

Controla:

- Conservación de masa.
- Conservación de momento lineal.
- Conservación de momento angular.
- Balance de energía.
- Energía elástica.
- Energía plástica.
- Energía de fractura.
- Energía de fricción.
- Energía transferida al agua.
- Energía transferida al fondo.

Evita:

- Explosiones numéricas.
- Vibraciones artificiales.
- Elementos invertidos.
- Penetraciones.
- Pérdida de masa.
- Energía gratuita.
- Energía desaparecida.
- Errores de contacto.
- Inestabilidad de malla.
- Resultados dependientes arbitrariamente de la resolución.

Investiga solvers implícitos y explícitos según el fenómeno, subpasos adaptativos, refinamiento local y regularización de fractura.

No uses el método más complejo en todas partes si otro ofrece una solución adecuada con menor coste.

---

# 23. ARQUITECTURA E INTEGRACIÓN

Todo debe integrarse en el proyecto existente.

Antes de modificar:

- Examina la arquitectura.
- Identifica los sistemas reales.
- Comprueba qué funciona.
- Localiza código duplicado.
- Localiza errores.
- Identifica dependencias.
- Comprueba cómo se transfieren estados físicos.

No crees un segundo sistema de deformación si ya hay uno que puede corregirse.

No crees dos motores de agua.

No sustituyas la plataforma sin una justificación técnica demostrable.

Conserva las dependencias actuales y la compatibilidad establecida.

No elimines nada de lo especificado anteriormente.

---

# 24. RENDIMIENTO

Quiero una simulación avanzada, pero eficiente.

Investiga:

- Multithreading.
- Job systems.
- SIMD.
- GPU.
- BVH.
- Broad phase.
- Narrow phase.
- Memoria.
- Object pooling.
- Refinamiento adaptativo.
- LOD físico.
- Modelos de orden reducido.
- Actualización de regiones activas.
- Gestión de fragmentos.
- Reutilización de geometría.

No elimines física fundamental para ganar rendimiento.

La precisión debe distribuirse inteligentemente.

Una región que sufre una fractura necesita más detalle que una región intacta en reposo.

El LOD no debe romper la continuidad física ni crear resultados diferentes arbitrariamente.

---

# 25. METODOLOGÍA DE DESARROLLO

No quiero que intentes implementar todo en una sola respuesta.

Quiero un proyecto de ingeniería continuo.

## FASE 1 — AUDITORÍA

Examina el repositorio completo.

Entrega un informe con:

- Arquitectura actual.
- Problemas encontrados.
- Sistemas existentes.
- Sistemas incompletos.
- Sistemas no implementados.
- Errores críticos.
- Dependencias.
- Riesgos de integración.

No inventes estados.

## FASE 2 — INVESTIGACIÓN DE PECIOS

Construye la biblioteca de referencias de Titanic, Thistlegorm, Costa Concordia, Andrea Doria, Britannic y otros casos bien documentados.

Estudia la película de Titanic de 1997 como referencia visual secundaria.

Entrega comparaciones y un catálogo de fenómenos físicos observados.

## FASE 3 — RECONSTRUCCIÓN DE LA DEFORMACIÓN

Esta es la primera prioridad de programación.

Corrige el efecto plastilina.

Implementa o reconstruye la representación mecánica adecuada.

Haz que las chapas, refuerzos y estructuras respondan correctamente.

No añadas más características de destrucción hasta superar los primeros tests.

## FASE 4 — DESTRUCCIÓN Y FRACTURA

Profundiza en daño, plasticidad, grietas, conexiones, fractura y separación.

Valida cada mecanismo.

## FASE 5 — INTEGRACIÓN ESTRUCTURAL

Comprueba la respuesta del casco completo y el colapso progresivo.

## FASE 6 — AGUA E INUNDACIÓN

El sistema de agua existente está cerca de terminarse.

En esta fase primero estabiliza y valida lo que ya hay. No lo reescribas ni añadas características innecesarias.

Después integra los cambios estructurales y comprueba su interacción.

## FASE 7 — ESTABILIDAD Y HUNDIMIENTO

Comprueba masa, flotabilidad, estabilidad, secciones desprendidas y movimiento.

## FASE 8 — HIDRODINÁMICA Y PECIOS

Comprueba oleaje, descenso, fragmentos, impacto contra el fondo y asentamiento.

## FASE 9 — ACOPLAMIENTO COMPLETO

Integra todos los sistemas y ejecuta escenarios completos.

## FASE 10 — VALIDACIÓN Y OPTIMIZACIÓN

Compara resultados con referencias, corrige errores y realiza pruebas de rendimiento.

No avances porque una fase tenga muchas líneas de código.

Avanza cuando supere criterios de aceptación.

---

# 26. SISTEMA OBLIGATORIO DE ESTADOS DE IMPLEMENTACIÓN

Mantén una tabla permanente de seguimiento.

Cada característica tendrá uno de estos estados:

1. No implementada.
2. Prototipo.
3. Parcialmente implementada.
4. Implementada pero sin validar.
5. Validada mediante pruebas aisladas.
6. Validada en integración.

No utilices etiquetas ambiguas como «hecho», «casi terminado» o «funcional» sin especificar qué pruebas lo justifican.

Si una función que antes figuraba como terminada no supera las pruebas, baja su categoría y explica el motivo.

---

# 27. ENTREGA DE CADA FASE

En cada entrega quiero:

**A. Diagnóstico**

Qué problema existía y por qué.

**B. Investigación**

Qué modelos, estudios o referencias se han consultado.

**C. Diseño técnico**

Qué solución se ha elegido y por qué.

**D. Código**

Qué archivos se han modificado y qué hace cada cambio.

**E. Pruebas**

Qué se ha comprobado realmente.

**F. Resultados**

Datos, errores, comparaciones y capturas.

**G. Limitaciones**

Qué no funciona todavía y por qué.

**H. Siguiente fase**

Qué falta para completar el objetivo.

No quiero solamente documentación ni solamente código. Quiero ambos.

---

# 28. PROTECCIÓN DEL PROYECTO

Antes de modificaciones importantes:

- Crea una copia de seguridad.
- Conserva una versión que compile.
- Trabaja mediante cambios pequeños.
- Ejecuta pruebas después de cada modificación.
- Comprueba regresiones.
- Registra errores.
- Identifica la modificación que causa cada fallo.
- No sustituyas grandes módulos sin una razón técnica.

No entregues archivos sin verificar.

No afirmes que has probado Minecraft si no has ejecutado realmente el entorno.

Si no puedes probar una característica en el juego, distingue claramente las pruebas automatizadas de las pruebas reales en Minecraft.

---

# 29. OBJETIVO FINAL: UNA SIMULACIÓN NAVAL COMPLETA

Quiero que todo lo anterior termine funcionando como una única simulación.

Imagina un Titanic construido dentro de Minecraft.

Su estructura tiene masas, materiales, espesores y conexiones.

Su maquinaria tiene masa e inercia.

El barco responde al agua y al oleaje.

Una colisión modifica las chapas.

Las chapas transmiten cargas.

Las conexiones se deforman.

Las grietas se propagan.

El casco pierde resistencia.

El agua entra por las aberturas.

El aire se comprime y escapa.

La distribución de masa cambia.

La estabilidad evoluciona.

El casco se deforma progresivamente.

Las secciones pueden permanecer conectadas mientras se mueven de forma diferente.

Finalmente, las conexiones residuales fallan.

Las secciones se separan.

Cada una conserva su propia física.

Una puede permanecer flotando mientras la otra desciende.

Ambas reciben fuerzas hidrodinámicas.

Los fragmentos se desprenden.

El agua sigue interactuando con las estructuras.

Finalmente, los cuerpos alcanzan el fondo y se deforman al contactar con el sedimento.

El resultado es un pecio único cuya geometría es consecuencia de todo lo ocurrido.

No existe una animación que decida dónde tiene que romperse el barco.

No existe un temporizador que determine cuándo debe hundirse.

No existe un modelo prefabricado de pecio.

Todo emerge de los modelos físicos, dentro de los límites de la aproximación numérica.

---

# 30. INSTRUCCIÓN FINAL: NO QUIERO QUE TE QUEDES EN LA TEORÍA

Esta es mi exigencia más importante.

No quiero recibir otra respuesta en la que enumeres veinte cosas que podrías implementar y después añadas una versión superficial de tres.

Quiero que investigues, audites y construyas.

No reduzcas los requisitos.

No finjas que has terminado.

No escondas limitaciones.

No abandones soluciones técnicas porque la primera implementación resulte difícil.

Cuando un problema sea demasiado complejo, investiga otros métodos, compara alternativas y justifica una solución viable.

Si existe un impedimento técnico real, explícame exactamente cuál es y qué necesitaríamos cambiar.

La prioridad actual es corregir la deformación y la destrucción defectuosas. El sistema de agua se debe estabilizar y cerrar con pruebas, pero no debe distraer de esa prioridad.

Después avanzaremos por sistemas completos hasta conseguir que todos funcionen juntos.

**QUIERO QUE INVESTIGUES EL MUNDO REAL, NO SOLAMENTE EL CÓDIGO.**

**QUIERO QUE EXAMINES LOS PECIOS REALES, NO SOLAMENTE MODELOS DE OTROS VIDEOJUEGOS.**

**QUIERO QUE COMPARES LA PELÍCULA TITANIC CON EL TITANIC HISTÓRICO Y QUE SEPAS DISTINGUIR ENTRE AMBOS.**

**QUIERO QUE LAS DEFORMACIONES SE PAREZCAN A LAS DEFORMACIONES DE LOS BARCOS REALES, NO A LAS DE PLASTILINA.**

**QUIERO QUE EL PECIO FINAL PUEDA COMPARARSE CON FOTOGRAFÍAS Y ESCANEOS REALES.**

Y SOBRE TODO:

# NO QUIERO EL MOD MÁS GRANDE SOBRE EL PAPEL. QUIERO UNO DE LOS MEJORES MODS DE SIMULACIÓN NAVAL QUE SE PUEDAN CONSTRUIR REALMENTE.

Quiero ambición, investigación, ingeniería, código, pruebas y resultados demostrables.

Empieza por la auditoría completa y la investigación comparativa. Después presenta el diagnóstico y comienza inmediatamente la reconstrucción del sistema de deformación actual.