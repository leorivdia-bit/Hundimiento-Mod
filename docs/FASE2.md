# TITANIC PHYSICS — FASE 2: RECONSTRUCCIÓN Y VALIDACIÓN DE UNA SECCIÓN DE CASCO NAVAL CURVADO EN 3D

## OBJETIVO PRINCIPAL

Hemos avanzado en el prototipo de chapas, deformación, fractura y conexiones.

Ahora quiero dar el siguiente paso: abandonar los paneles planos de prueba y construir una sección estructural naval tridimensional, curvada y reforzada, que reproduzca mucho mejor la estructura real de un casco.

**NO QUIERO PASAR TODAVÍA AL TITANIC COMPLETO.**

Quiero demostrar primero que nuestro motor puede representar y deformar correctamente una sección realista del casco de un barco.

Esta será la segunda gran fase del desarrollo de Titanic Physics.

El objetivo es construir una sección de casco que incluya:

- Chapa exterior curvada.
- Curvatura longitudinal.
- Curvatura transversal.
- Cuadernas.
- Longitudinales.
- Baos.
- Bularcamas.
- Mamparos.
- Refuerzos.
- Conexiones.
- Uniones entre chapas.
- Regiones estructurales de transición.

No quiero que estas piezas sean simples elementos decorativos colocados detrás de una chapa.

Todas deben formar parte de un sistema estructural integrado y transmitir cargas de acuerdo con sus conexiones y propiedades físicas.

La sección debe poder deformarse en tres dimensiones sin parecer plastilina, sin estiramientos arbitrarios y sin perder su geometría material.

---

# 1. CONDICIÓN PREVIA: CERRAR LA FASE ANTERIOR

Antes de empezar esta fase, comprueba los resultados de las cinco pruebas anteriores:

1. Deformación de cuadernas.
2. Transmisión de cargas por las cubiertas.
3. Pandeo y formación de pliegues.
4. Resistencia y fallo de conexiones.
5. Independencia entre representación gráfica y simulación física.

También comprueba:

- Balance energético.
- Conservación de masa.
- Independencia respecto de la malla.
- Comportamiento con masa real.
- Ausencia de penetraciones.
- Ausencia de geometrías degeneradas.

Si alguna prueba fundamental sigue fallando, no la ocultes ni la declares completada.

Corrige primero los problemas que puedan comprometer la siguiente fase.

No quiero construir una estructura tridimensional compleja sobre una base física incorrecta.

El factor de masa utilizado para las pruebas dinámicas debe ser 1.

---

# 2. INVESTIGACIÓN DE CASCOS NAVALES REALES

Antes de construir la sección de prueba, investiga cómo están construidos realmente los cascos navales.

No inventes una estructura genérica.

Estudia documentación de ingeniería naval y fotografías de barcos reales.

Utiliza especialmente:

- Titanic.
- Britannic.
- Olympic.
- SS Thistlegorm.
- Otros buques históricos con planos estructurales disponibles.
- Documentación de construcción naval.
- Secciones transversales de cascos.
- Planos de cuadernas.
- Disposición de longitudinales.
- Estructuras de doble fondo.
- Sistemas de refuerzo.

Quiero observar especialmente:

**Geometría exterior:**
- Curvatura del fondo.
- Curvatura de los costados.
- Transición entre fondo y costado.
- Pantoque.
- Regiones próximas a la quilla.
- Cambios de sección.
- Diferencias de curvatura.

**Estructura interior:**
- Cuadernas.
- Bularcamas.
- Longitudinales.
- Baos.
- Mamparos.
- Refuerzos.
- Doble fondo.
- Conexiones entre elementos.

**Uniones:**
- Solapamientos.
- Remaches.
- Soldaduras cuando correspondan.
- Conexiones entre chapas.
- Conexiones entre chapa y cuaderna.
- Conexiones entre refuerzos.

El Titanic debe ser una referencia histórica importante, pero no debes inventar dimensiones ni características que no estén documentadas.

Distingue planos originales, reconstrucciones y estimaciones.

---

# 3. CONSTRUCCIÓN DE LA SECCIÓN DE CASCO

Quiero una sección tridimensional suficientemente grande como para que los efectos estructurales puedan desarrollarse correctamente.

No construyas solamente una pequeña placa curvada.

Debe incluir varias cuadernas, varios longitudinales y distintas regiones de chapa.

La geometría debe representar una sección reconocible de un casco naval.

## 3.1. Chapa exterior curvada

La chapa debe tener:

- Espesor físico definido.
- Curvatura transversal.
- Curvatura longitudinal.
- Propiedades materiales.
- Masa.
- Rigidez.
- Resistencia.
- Estado de deformación.
- Historial de daño.

Quiero que pueda deformarse en cualquier dirección física relevante.

No quiero que la deformación se limite a un único plano.

Debe conservar su geometría superficial y espesor de manera coherente.

## 3.2. Cuadernas

Cada cuaderna debe ser un elemento estructural independiente.

Debe disponer de:

- Geometría propia.
- Sección transversal.
- Masa.
- Rigidez.
- Material.
- Condiciones de apoyo.
- Conexiones con el casco.

Debe poder experimentar:

- Flexión.
- Torsión.
- Tracción.
- Compresión.
- Pandeo.
- Deformación permanente.
- Fractura.
- Pérdida de conexiones.

La chapa exterior debe interactuar mecánicamente con las cuadernas.

## 3.3. Longitudinales

Los longitudinales deben contribuir a la rigidez longitudinal de la estructura.

Quiero que transmitan cargas entre diferentes cuadernas.

Contempla:

- Flexión.
- Compresión.
- Tracción.
- Torsión.
- Pandeo.
- Fallos de conexiones.
- Pérdida de continuidad.
- Redistribución de cargas.

Una deformación de una cuaderna debe poder afectar a los longitudinales conectados.

Y una deformación longitudinal también debe modificar el comportamiento de otras cuadernas.

## 3.4. Baos y bularcamas

Representa correctamente sus funciones estructurales.

Quiero que participen en la distribución de cargas y en la rigidez del conjunto.

No deben deformarse independientemente de las piezas a las que están conectados.

## 3.5. Doble fondo y mamparos

Incluye regiones de doble fondo y al menos un mamparo transversal de prueba cuando la geometría lo permita.

Comprueba cómo modifican:

- Rigidez.
- Distribución de cargas.
- Caminos estructurales.
- Deformación.
- Resistencia global.
- Respuesta a cargas locales.

No los conviertas en paredes rígidas infinitamente resistentes.

---

# 4. GEOMETRÍA Y REPRESENTACIÓN FÍSICA

Quiero que la geometría física sea independiente de la cuadrícula de construcción de Minecraft cuando sea necesario.

La apariencia debe conservar la estética del juego, pero la física debe disponer de suficiente resolución.

## 4.1. Geometría de referencia

Conserva una geometría de referencia sin deformar.

Todas las deformaciones deben calcularse respecto a esa configuración material.

Distingue:

- Coordenadas materiales.
- Coordenadas actuales.
- Deformaciones.
- Desplazamientos.
- Rotaciones.
- Curvaturas.

Evita deformaciones acumulativas incorrectas y errores de transformación.

## 4.2. Espesor

El espesor debe ser una propiedad física.

No quiero que sea simplemente una distancia visual entre dos superficies.

Debe influir en:

- Masa.
- Rigidez.
- Flexión.
- Pandeo.
- Resistencia.
- Deformación.
- Fractura.

Durante la deformación, conserva la masa y calcula los cambios geométricos mediante un modelo constitutivo apropiado.

## 4.3. Calidad geométrica

Controla:

- Elementos degenerados.
- Elementos invertidos.
- Curvaturas incorrectas.
- Autocolisiones.
- Interpenetraciones.
- Pérdida de continuidad.
- Espesores imposibles.
- Distorsión excesiva.
- Errores de normales.
- Intersecciones entre refuerzos.

Si una región de la malla se vuelve demasiado distorsionada, investiga remallado o refinamiento adaptativo.

No permitas que un problema geométrico se convierta en una deformación visual absurda.

---

# 5. MODELO MECÁNICO DE LA ESTRUCTURA COMPLETA

La sección debe funcionar como una estructura integrada.

Investiga la combinación de:

- Elementos de lámina.
- Elementos de viga.
- Elementos sólidos.
- Modelos de conexión.
- Plasticidad.
- Contacto.
- Fractura.

Selecciona cada representación según la geometría y función estructural.

No conviertas todo el casco en una malla genérica de elementos idénticos.

## 5.1. Interacción chapa-cuaderna

Quiero que la chapa transmita cargas a las cuadernas mediante sus conexiones.

La cuaderna debe modificar el comportamiento de la chapa.

Por ejemplo:

- Una región entre cuadernas puede deformarse más que una región reforzada.
- Una cuaderna puede limitar determinadas deformaciones.
- Una cuaderna puede sufrir flexión.
- Una cuaderna puede perder rigidez.
- Una conexión puede fallar y cambiar el comportamiento del panel.
- Una deformación localizada puede redistribuir cargas a las cuadernas vecinas.

## 5.2. Interacción chapa-longitudinal

Investiga cómo los longitudinales modifican la respuesta de los paneles.

Contempla:

- Flexión entre refuerzos.
- Pandeo de paneles.
- Pandeo de refuerzos.
- Post-pandeo.
- Redistribución de cargas.
- Deformación conjunta.
- Pérdida de conexiones.

## 5.3. Interacción de toda la estructura

No quiero que cada región se resuelva como un objeto aislado.

La estructura debe transmitir fuerzas entre sus componentes conectados.

Una carga localizada debe poder generar una respuesta en otras partes de la sección.

---

# 6. PRUEBAS MECÁNICAS OBLIGATORIAS

No quiero limitarme a una prueba de perforación.

Necesitamos comprobar diferentes comportamientos de la sección tridimensional.

## TEST A. Estructura sin carga

Comprueba que la sección conserve su geometría inicial.

No debe haber deformaciones espontáneas, vibraciones artificiales ni desplazamientos sin causa.

## TEST B. Flexión transversal

Aplica una carga conocida y estudia la respuesta de la chapa y los refuerzos.

Comprueba la distribución de tensiones y deformaciones.

## TEST C. Flexión longitudinal

Comprueba cómo las cargas se transmiten entre cuadernas mediante los longitudinales.

## TEST D. Torsión

Somete la estructura a un momento torsor controlado.

Observa:

- Distribución de deformaciones.
- Respuesta de las chapas.
- Flexión de cuadernas.
- Respuesta de longitudinales.
- Tensiones en conexiones.

## TEST E. Presión distribuida

Aplica una distribución de carga normal a una superficie curva.

Comprueba si la respuesta estructural coincide con los resultados de referencia.

## TEST F. Deformación localizada

Repite una prueba de contacto sobre la superficie curva.

Comprueba:

- Abolladura.
- Flexión local.
- Transmisión de cargas.
- Respuesta de refuerzos.
- Geometría de la superficie.

No introduzcas criterios de fractura nuevos sin calibrarlos.

## TEST G. Pandeo

Comprueba cómo responde una estructura curva cuando aparecen cargas de compresión.

Investiga los modos de pandeo de paneles curvos y reforzados.

## TEST H. Fractura localizada

Repite un caso de fractura con una carga controlada.

Comprueba cómo afecta a las estructuras vecinas.

## TEST I. Fallo de conexiones

Haz que una conexión de prueba pierda su capacidad resistente.

Comprueba la redistribución de cargas y el movimiento relativo de las piezas.

## TEST J. Colapso estructural

Combina varios mecanismos anteriores.

Comprueba si la sección puede perder progresivamente su capacidad resistente sin comportamientos artificiales.

---

# 7. VALIDACIÓN CIENTÍFICA

Cada prueba debe tener una referencia adecuada.

Utiliza:

- Soluciones analíticas cuando sean aplicables.
- Ensayos experimentales.
- Publicaciones de ingeniería naval.
- Resultados de FEM de referencia.
- Datos de materiales.
- Ensayos de paneles curvos.
- Ensayos de estructuras reforzadas.

No utilices una solución analítica de una viga recta como validación definitiva de una estructura naval curva y compleja.

Para cada ensayo documenta:

- Geometría.
- Espesor.
- Material.
- Condiciones de apoyo.
- Cargas.
- Resultados experimentales.
- Resultados calculados.
- Diferencias.
- Error relativo.
- Sensibilidad a la malla.

## 7.1. Convergencia numérica

Utiliza diferentes resoluciones.

Comprueba:

- Desplazamientos.
- Tensiones.
- Deformaciones.
- Cargas críticas.
- Fuerza máxima.
- Energía.
- Inicio de fractura.
- Geometría final.

Presta especial atención a los resultados posteriores al pandeo y a la fractura.

No aceptes una estructura que produzca resultados radicalmente diferentes al cambiar ligeramente la malla.

No confundas convergencia numérica con concordancia experimental: ambas deben comprobarse independientemente.

## 7.2. Calibración y validación

Separa los ensayos utilizados para calibrar parámetros de aquellos utilizados para validar el modelo.

No ajustes el modelo y después presentes el mismo ensayo como prueba independiente.

No modifiques las propiedades materiales sin una justificación experimental.

---

# 8. REPRESENTACIÓN VISUAL DENTRO DE MINECRAFT

Quiero poder inspeccionar esta sección dentro del propio juego.

La representación debe conservar:

- Estética Minecraft.
- Materiales reconocibles.
- Espesor de chapa.
- Refuerzos.
- Cuadernas.
- Longitudinales.
- Conexiones.
- Geometría deformada.

Cuando se produzca una deformación, quiero que la representación visual siga el estado físico.

Cuando se rompa una conexión, quiero que se vea la separación.

Cuando aparezca una fractura, quiero que las dos superficies queden físicamente separadas.

No quiero deformaciones visuales independientes de la geometría utilizada para las colisiones.

Crea una herramienta de diagnóstico que permita activar y desactivar la visualización física sin modificar el resultado de la simulación.

---

# 9. COMPARACIÓN VISUAL CON ESTRUCTURAS NAVALES REALES

Utiliza fotografías y planos de estructuras de barcos reales.

Quiero especialmente comparaciones con:

- Secciones estructurales del Titanic.
- Fotografías de construcción de buques históricos.
- Estructuras interiores de pecios.
- Cuadernas expuestas.
- Planchas deformadas.
- Estructuras del doble fondo.
- Paneles reforzados.

Distingue entre una fotografía de construcción y una fotografía de un pecio.

No utilices una fotografía histórica para inventar propiedades geométricas que no puedan observarse.

Quiero que compares:

1. Geometría.
2. Distribución de refuerzos.
3. Curvatura.
4. Proporciones.
5. Espesores documentados.
6. Conexiones.
7. Formas de deformación.

---

# 10. RENDIMIENTO

No quiero que esta fase convierta el proyecto en una simulación imposible de ejecutar.

Analiza:

- Coste por elemento.
- Coste de las mallas.
- Coste de los contactos.
- Coste de las conexiones.
- Frecuencia de actualización.
- Subpasos.
- Paralelización.
- Memoria.
- Geometría dinámica.
- Actualización localizada.

Utiliza simplificaciones físicas solamente cuando su error esté controlado.

No elimines las interacciones esenciales entre chapa y refuerzos para ganar rendimiento.

---

# 11. CRITERIOS DE FINALIZACIÓN

Esta fase solo se considerará terminada cuando se cumplan estas condiciones:

1. Existe una sección de casco realmente curvada y tridimensional.
2. Contiene chapa exterior y refuerzos estructurales.
3. La chapa y los refuerzos están físicamente acoplados.
4. Las deformaciones se producen en tres dimensiones.
5. No existe el efecto plastilina.
6. La geometría conserva propiedades coherentes.
7. Las conexiones transmiten cargas correctamente.
8. Las pruebas estáticas y dinámicas tienen resultados documentados.
9. La respuesta muestra convergencia numérica suficiente.
10. Los resultados se comparan con referencias independientes.
11. La representación visual coincide con el estado físico.
12. Se ha probado dentro de Minecraft.
13. Se han comprobado rendimiento y estabilidad.

No declares la fase terminada porque la sección se vea bien.

Debe superar las pruebas físicas.

---

# 12. ENTREGABLES

Cuando termines esta fase quiero:

**A.** La sección de casco tridimensional de prueba.

**B.** La geometría física y su representación visual.

**C.** Las propiedades materiales y estructurales utilizadas.

**D.** Las diez pruebas documentadas.

**E.** Curvas de fuerza-desplazamiento.

**F.** Mapas de tensiones y deformaciones.

**G.** Comparaciones con resultados de referencia.

**H.** Pruebas de convergencia de malla.

**I.** Capturas y vídeos dentro de Minecraft.

**J.** Informe de errores y limitaciones.

**K.** Lista de archivos modificados.

**L.** Estado actualizado de las características del proyecto.

---

# INSTRUCCIÓN FINAL

No quiero pasar al Titanic entero todavía.

Quiero conseguir primero una sección naval curvada, con chapa, cuadernas, longitudinales, refuerzos y conexiones, que pueda soportar cargas, deformarse, pandearse y fracturarse sin perder su coherencia geométrica.

La física debe estar respaldada por ingeniería naval, no por animaciones.

Quiero que esta sección sea una representación suficientemente fiel de una estructura naval real como para servir de base al resto del casco.

Si esta fase funciona correctamente, habremos demostrado que el motor puede pasar de paneles planos a estructuras navales tridimensionales complejas.

**No avances a la siguiente fase hasta que esta estructura haya superado sus pruebas.**

Empieza auditando la fase anterior y diseñando la geometría de esta nueva sección.