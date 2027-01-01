# HUNDIMIENTO
# MASTER DEVELOPMENT DOCUMENT
## SIMULADOR UNIVERSAL DE CONSTRUCCIÓN NAVAL, NAVEGACIÓN, FÍSICA, DESTRUCCIÓN Y FORMACIÓN DE PECIOS

---

# 0. IDENTIDAD Y VISIÓN DEL PROYECTO

El proyecto se llama **HUNDIMIENTO**.

No es un mod dedicado al Titanic, a un barco histórico concreto ni a una única categoría de embarcaciones.

Es un mod de Minecraft cuyo objetivo es permitir construir, controlar, navegar, dañar, inundar, deformar, hundir y estudiar embarcaciones de prácticamente cualquier clase y época.

Quiero desarrollar una simulación naval extremadamente avanzada, con una gran variedad de piezas de construcción, interiores, maquinaria funcional, controles de navegación y una física muy superior a la de los sistemas convencionales de bloques.

La simulación debe abarcar el ciclo físico completo de una embarcación:

1. Construcción.
2. Instalación de estructuras y sistemas interiores.
3. Funcionamiento.
4. Navegación.
5. Interacción con el océano.
6. Colisiones.
7. Daños.
8. Deformación.
9. Inundación.
10. Pérdida de estabilidad.
11. Hundimiento.
12. Rotura estructural.
13. Separación de secciones.
14. Descenso submarino.
15. Fragmentación.
16. Impacto contra el fondo marino.
17. Formación del pecio final.

**El objetivo es que cada comportamiento sea una consecuencia de la física del barco, sus materiales, su geometría, sus sistemas y las condiciones ambientales.**

No quiero una colección de efectos visuales que simulen estos acontecimientos.

Quiero una simulación física integrada que pueda reproducirlos mediante modelos científicos y aproximaciones de ingeniería justificadas.

La construcción debe continuar teniendo la identidad visual de Minecraft, pero la física no debe estar limitada a la geometría cúbica.

---

# 1. ENFOQUE EXACTO: QUÉ DEBE CONTENER HUNDIMIENTO

## 1.1. Construcción naval

El mod debe permitir construir embarcaciones completas mediante una gran variedad de bloques, piezas y componentes navales.

Debe incluir:

- Cascos.
- Chapas.
- Cubiertas.
- Estructuras interiores.
- Mamparos.
- Cuadernas.
- Refuerzos.
- Ventanas.
- Escotillas.
- Puertas.
- Elementos decorativos.
- Equipamiento interior.
- Componentes de maquinaria.
- Elementos de propulsión.
- Sistemas eléctricos.
- Componentes de dirección.

La construcción debe ser relativamente sencilla y agradable.

No quiero que el jugador tenga que convertirse en ingeniero para colocar cada pieza.

La dificultad técnica debe estar en la simulación física, no en hacer que construir resulte innecesariamente complicado.

## 1.2. Navegación y funcionamiento

Los barcos deben poder navegar y controlarse.

Quiero:

- Dirección.
- Timón.
- Hélices.
- Propulsión.
- Control de velocidad.
- Control de potencia.
- Respuesta de aceleración.
- Maniobras.
- Resistencia del agua.
- Instrumentos de navegación.
- Puente de mando.
- Controles de máquinas.
- Sonidos funcionales.

El objetivo es controlar realmente una embarcación, no construir un decorado.

## 1.3. Física naval

Esta es la parte más importante del proyecto.

Todos los barcos tendrán una física que dependa de:

- Geometría.
- Materiales.
- Masa.
- Distribución de masa.
- Estructura.
- Conexiones.
- Propulsión.
- Superficie mojada.
- Flotabilidad.
- Estabilidad.
- Oleaje.
- Corrientes.
- Viento.
- Presión.
- Daños.
- Inundación.
- Estado estructural.

## 1.4. Destrucción, inundación y pecios

El mod debe permitir que los barcos sufran daños físicos reales dentro de los límites de la simulación.

No quiero barcos que simplemente pierdan bloques.

Quiero chapa que se deforme, estructuras que colapsen, conexiones que fallen, compartimentos que se inunden, secciones que se separen y fragmentos que conserven sus propiedades físicas.

## 1.5. Qué NO quiero desarrollar

No dediques tiempo ni recursos a sistemas que no forman parte del objetivo.

Quedan fuera del alcance principal:

- Cartografía.
- Mapas de navegación.
- GPS y sistemas de rutas.
- Planificación de viajes.
- Economía.
- Comercio.
- Misiones.
- Pesca.
- Gestión de puertos.
- Simulación de necesidades de pasajeros.
- Inteligencia artificial de tripulaciones.
- Gestión hotelera.
- Sistemas de saneamiento.
- Ascensores.
- Grúas.
- Sistemas secundarios de mantenimiento.
- Minijuegos.
- Progresión artificial.

No añadas características solamente porque otros mods las tengan.

La carga transportada sí puede afectar físicamente a la masa y estabilidad si el jugador coloca objetos o materiales dentro del barco. Pero no necesitamos un juego independiente de logística y gestión comercial.

El objetivo es la embarcación, su funcionamiento y su física.

---

# 2. REQUISITOS GENERALES DE DESARROLLO

Todas las decisiones deben respetar estas condiciones.

1. No eliminar características que ya hemos definido.
2. No reducir silenciosamente los objetivos.
3. No modificar propiedades físicas para conseguir resultados visualmente atractivos.
4. No utilizar masa artificial para alterar la dinámica sin documentarlo.
5. No utilizar rigideces artificialmente reducidas.
6. No introducir energía durante los contactos.
7. No ignorar el coeficiente de Poisson.
8. No utilizar un límite de deformación universal para todos los materiales.
9. No declarar una característica terminada sin pruebas.
10. No sustituir física por animaciones.
11. No utilizar texturas para ocultar geometría incorrecta.
12. No hacer que todos los materiales tengan el mismo comportamiento.
13. No hacer que todas las embarcaciones compartan una geometría o resistencia universal.
14. No crear sistemas duplicados.
15. No cambiar las dependencias sin justificación.
16. No destruir las funciones que ya están implementadas correctamente.
17. No implementar todo de golpe.
18. No ocultar problemas de rendimiento.
19. No inventar fuentes, propiedades materiales o datos experimentales.
20. No confundir predicciones con resultados validados.

Si encuentras una limitación técnica, explica el problema y estudia alternativas antes de eliminar una característica.

---

# 3. INVESTIGACIÓN CIENTÍFICA PERMANENTE

Quiero que la investigación acompañe todo el desarrollo.

No quiero que busques información únicamente al principio.

Cada fase deberá identificar qué modelos físicos necesita y estudiar las fuentes correspondientes.

## 3.1. Ingeniería naval

Investiga:

- Arquitectura naval.
- Hidrostática.
- Estabilidad.
- Hidrodinámica.
- Resistencia al avance.
- Propulsión.
- Maniobrabilidad.
- Seakeeping.
- Diseño estructural.
- Ingeniería de materiales.
- Estructuras reforzadas.
- Inundación.
- Resistencia de cascos.
- Fatiga.
- Vibraciones.
- Mecánica de fractura.

## 3.2. Investigación estructural

Consulta:

- IACS Common Structural Rules.
- Reglas de clasificación aplicables de DNV.
- ABS.
- Lloyd's Register.
- Reglas y recomendaciones de sociedades de clasificación.
- Ensayos de materiales.
- Publicaciones de mecánica de estructuras.
- Investigaciones de resistencia última.
- Estudios de pandeo de paneles navales.
- Estudios de colapso de cascos.

Fuentes iniciales:

- https://iacs.org.uk/resolutions/common-structural-rules/csr-for-bulk-carriers-and-oil-tankers/
- https://iacs.org.uk/resolutions/common-structural-rules

No apliques las reglas de un tipo de barco a todos los demás. Comprueba siempre su ámbito.

## 3.3. Estabilidad y seguridad naval

Investiga los documentos de IMO relativos a:

- SOLAS.
- Chapter II-1.
- Subdivision and Damage Stability.
- 2008 Intact Stability Code.
- Estabilidad intacta.
- Estabilidad con averías.
- Superficies libres.
- Pérdida de flotabilidad.
- Integridad estanca.

Fuentes:

- https://www.imo.org/en/ourwork/safety/pages/damagestability.aspx
- https://www.imo.org/en/ourwork/safety/pages/shipdesignandstability-default.aspx

No conviertas las normas reglamentarias en fórmulas universales para todas las embarcaciones. Úsalas como referencias técnicas dentro de su ámbito.

## 3.4. Hidrodinámica y ensayos navales

Investiga las recomendaciones de ITTC:

- Resistencia.
- Propulsión.
- Hélices.
- Maniobrabilidad.
- Seakeeping.
- Ensayos de modelos.
- Escalado de resultados.
- Comparación entre modelos y embarcaciones reales.

Fuentes:

- https://www.ittc.info/
- https://ittc.info/media/11750/75-01-01-01.pdf
- https://www.ittc.info/media/11864/75-02-06-01.pdf

## 3.5. Mecánica de materiales

Investiga:

- Ensayos de tracción.
- Ensayos de compresión.
- Ensayos de flexión.
- Ensayos de impacto.
- Ensayos de fractura.
- Ensayos de fatiga.
- Ensayos de soldaduras.
- Ensayos de remaches.
- Ensayos de placas.
- Ensayos de vigas.
- Curvas tensión-deformación.

Utiliza estándares experimentales aplicables, como ASTM E8/E8M e ISO 6892-1 para tracción metálica, sin confundir los resultados de una probeta con la respuesta directa de una estructura naval completa.

## 3.6. Documentación científica de naufragios

Investiga:

- Fotografía submarina.
- Sonar.
- Fotogrametría.
- Escaneos tridimensionales.
- Modelos geométricos.
- Arqueología marítima.
- Informes oficiales.
- Estudios de estabilidad.
- Reconstrucciones de accidentes.

Todo resultado importante debe tener trazabilidad.

---

# 4. INVESTIGACIÓN DE NAUFRAGIOS Y PECIOS REALES

Esta parte es obligatoria durante todo el desarrollo.

Quiero que utilices pecios reales para comprender cómo quedan las estructuras después de diferentes accidentes.

No centres toda la investigación en el Titanic.

Estudia barcos diferentes y utiliza cada uno como referencia de distintos fenómenos.

## 4.1. Titanic

Fuentes:

- https://sanctuaries.noaa.gov/maritime/titanic/expedition_results.html
- https://www.whoi.edu/press-room/news-release/whoi-team-uses-advanced-imaging-data-to-bring-a-new-view-of-titanic-to-the-world/

Estudia la geometría de proa y popa, la separación de secciones, los daños, las cubiertas, el campo de restos y la configuración final.

## 4.2. Britannic

Investiga:

- Posición final.
- Geometría.
- Estructura.
- Inundación.
- Orientación.
- Estado de las secciones.
- Configuración del pecio.

## 4.3. Andrea Doria

Investiga:

- Colisión.
- Deformación.
- Daños.
- Estado del casco.
- Inundación.
- Geometría final.

## 4.4. Costa Concordia

Investiga:

- Contacto con terreno rocoso.
- Daños del casco.
- Inundación.
- Estabilidad.
- Apoyo sobre el fondo.
- Deformación.
- Estado final.

Distingue los daños originales de las modificaciones producidas durante las operaciones posteriores.

## 4.5. SS Thistlegorm

Fuente:

- https://thethistlegormproject.com/wreck-survey/

Utiliza su documentación fotogramétrica para estudiar:

- Casco.
- Cubiertas.
- Bodegas.
- Estructuras interiores.
- Fragmentos.
- Maquinaria.
- Geometría de restos.
- Relación con el fondo marino.

## 4.6. Investigación adicional

Selecciona otros pecios según las necesidades de cada fase.

Incluye barcos:

- De madera.
- De hierro.
- De acero.
- Mercantes.
- Transatlánticos.
- Buques de guerra.
- Petroleros.
- Portacontenedores.
- Embarcaciones pequeñas.

## 4.7. Comparación de evidencias

Para cada naufragio distingue:

- Fotografías reales.
- Escaneos.
- Planos originales.
- Informes.
- Testimonios.
- Reconstrucciones.
- Hipótesis.

No presentes una interpretación como un hecho demostrado.

## 4.8. Titanic (1997)

Estudia también la película Titanic de James Cameron como referencia audiovisual secundaria.

Analiza las escenas de colisión, inundación, inclinación, rotura, flotabilidad residual y hundimiento.

Compara cada comportamiento con la documentación histórica y la ingeniería.

La película no es evidencia científica ni debe copiarse como una secuencia física obligatoria.

Si no puedes examinar la película completa, dilo. No finjas haberla visto.

---

# 5. CONSTRUCCIÓN NAVAL Y NUEVOS BLOQUES

Esta parte es fundamental para la identidad del mod.

Quiero una gran variedad de bloques, piezas y elementos para construir barcos de diferentes tipos y épocas.

No quiero que las embarcaciones estén limitadas a cubos convencionales.

## 5.1. Cascos

Desarrolla piezas para construir:

- Proas.
- Popas.
- Fondos.
- Pantoques.
- Costados.
- Quillas.
- Transiciones curvas.
- Planchas exteriores.
- Superficies inclinadas.
- Superficies curvas.
- Elementos de terminación.

Debe existir una gran variedad de geometrías para construir cascos de diferentes formas.

## 5.2. Estructura interior

Incluye piezas para:

- Cuadernas.
- Longitudinales.
- Baos.
- Bularcamas.
- Vigas.
- Columnas.
- Mamparos.
- Refuerzos.
- Doble fondo.
- Estructuras de cubiertas.

## 5.3. Cubiertas y superestructuras

Incluye:

- Cubiertas.
- Escaleras.
- Pasarelas.
- Barandillas.
- Puertas.
- Ventanas.
- Escotillas.
- Portillos.
- Marcos.
- Revestimientos.
- Elementos de unión.
- Escotillas estancas.
- Acabados exteriores.

## 5.4. Interiores

Quiero variedad estética y funcional para:

- Cabinas.
- Habitaciones.
- Pasillos.
- Salas.
- Escaleras.
- Puentes.
- Salas de máquinas.
- Salas eléctricas.
- Espacios técnicos.
- Mobiliario básico.
- Decoración histórica.
- Decoración moderna.

No quiero que todos los barcos parezcan idénticos.

## 5.5. Materiales y estilos

Incluye piezas para:

- Acero histórico.
- Acero moderno.
- Hierro.
- Madera.
- Aluminio.
- Vidrio.
- Hormigón.
- Materiales compuestos.

La apariencia debe corresponder al material y a la época.

## 5.6. Bloques funcionales y decorativos

Distingue entre:

- Bloques estructurales.
- Bloques funcionales.
- Componentes mecánicos.
- Elementos decorativos.

No todo elemento decorativo necesita un modelo físico completo.

Sin embargo, ningún elemento que contribuya de manera significativa a la masa, estabilidad o estructura debe ignorarse arbitrariamente.

## 5.7. Facilidad de construcción

Quiero un sistema de construcción intuitivo.

Investiga:

- Colocación de piezas.
- Orientación.
- Rotación.
- Conexiones.
- Variantes de formas.
- Herramientas de construcción.
- Colocación rápida.
- Copia de patrones.
- Visualización de conexiones.
- Prevención de errores de ensamblaje.

No quiero que construir un barco sea una tarea insoportable.

## 5.8. Apariencia Minecraft

Conserva la identidad visual del juego.

Puedes utilizar geometría personalizada y modelos no cúbicos cuando sea necesario, pero el resultado debe integrarse visualmente con Minecraft.

No conviertas el mod en otro videojuego.

---

# 6. MAQUINARIA Y SISTEMAS INTERNOS

Quiero sistemas interiores funcionales, pero centrados en aquello que realmente hace funcionar al barco.

No quiero sistemas secundarios innecesarios.

## 6.1. Propulsión

Investiga y desarrolla diferentes arquitecturas según la clase de embarcación:

- Máquinas de vapor alternativas.
- Motores diésel.
- Turbinas de vapor.
- Motores eléctricos.
- Ejes.
- Reductores.
- Hélices.
- Sistemas de transmisión.

No todos los barcos deben utilizar la misma propulsión.

## 6.2. Calderas y vapor

Para embarcaciones de vapor:

- Combustión.
- Producción de vapor.
- Presión.
- Temperatura.
- Expansión.
- Rendimiento.
- Consumo energético.
- Máquinas alternativas.
- Turbinas.
- Condensación cuando corresponda.

El funcionamiento debe ser físicamente coherente, sin necesidad de simular cada proceso microscópico.

## 6.3. Electricidad

Incluye:

- Generadores.
- Producción eléctrica.
- Distribución.
- Circuitos.
- Interruptores.
- Cuadros.
- Consumo.
- Fallos de alimentación.
- Iluminación.

## 6.4. Iluminación

Las luces deben depender del sistema eléctrico correspondiente.

Una pérdida de alimentación debe producir consecuencias reales.

## 6.5. Sonidos

Implementa sonidos dinámicos para:

- Maquinaria.
- Motores.
- Vapor.
- Hélices.
- Vibraciones.
- Golpes estructurales.
- Agua.
- Alarmas.
- Fallos mecánicos.

No quiero sonidos arbitrarios. Su comportamiento debe estar relacionado con los estados físicos y mecánicos cuando sea posible.

## 6.6. Sistemas ya existentes

Conserva y mejora:

- Dirección.
- Timón.
- Puente.
- Instrumentos.
- Sonidos.

No dupliques sistemas que ya funcionan.

---

# 7. NAVEGACIÓN Y MANEJO DE EMBARCACIONES

Quiero que navegar sea una parte real del mod.

No quiero cartografía, GPS, rutas comerciales ni mapas de navegación.

Quiero controles y comportamiento físico de la embarcación.

## 7.1. Control

Implementa o mejora:

- Timón.
- Dirección.
- Control de motores.
- Control de revoluciones.
- Control de potencia.
- Inversión de marcha.
- Aceleración.
- Desaceleración.
- Frenado hidrodinámico.
- Maniobras.
- Control desde el puente.

## 7.2. Maniobrabilidad

Investiga:

- Radio de giro.
- Avance.
- Deriva.
- Respuesta del timón.
- Retardo de respuesta.
- Inercia.
- Guiñada.
- Balance.
- Cabeceo.
- Efectos de la velocidad.
- Interacción entre hélice y timón.
- Maniobrabilidad a poca velocidad.

## 7.3. Instrumentos

Incluye instrumentos útiles:

- Velocidad.
- Profundidad.
- Rumbo.
- Revoluciones.
- Temperatura.
- Presión.
- Nivel de combustible.
- Estado de los sistemas.
- Ángulo del timón.
- Indicaciones de máquinas.

No añadas interfaces de cartografía ni planificación de rutas.

## 7.4. Respuesta realista del barco

El barco no debe girar como un coche.

Debe tener masa, inercia, respuesta hidrodinámica y comportamiento propio de su geometría.

---

# 8. FASES COMPLETAS DE DESARROLLO

Todas las fases deben desarrollarse de forma incremental.

## FASE 1 — AUDITORÍA Y VALIDACIÓN DE MATERIALES

Esta es la fase actual.

No continúes con nuevas características hasta corregir las propiedades físicas y validar el prototipo.

### Problemas ya descubiertos

Debes registrar expresamente:

- Rigidez elástica reducida a la mitad en determinadas chapas.
- Rigidez reducida a un tercio en otras regiones.
- Modelo global del barco con acero hasta 14 veces más blando.
- Masa escalada de los fragmentos por factores 12 y 4.
- Error de actualización: la medición de deformación se realizaba antes de aplicar el movimiento real de la roca.
- Omisión del coeficiente de Poisson en la rigidez de placas.
- Energía artificial durante los contactos.
- Fractura dependiente de la resolución de malla.
- Peso mínimo artificial por pieza.
- Posibles errores de unidades y transformaciones.
- Posible diferencia entre masa visual y masa física.

No asumas que esta lista contiene todos los errores.

Realiza una auditoría global del código.

### Auditoría de parámetros

Busca todos los factores y aproximaciones que puedan modificar:

- Densidad.
- Masa.
- Inercia.
- Módulo de Young.
- Módulo de cortante.
- Poisson.
- Espesor.
- Rigidez.
- Resistencia.
- Fricción.
- Amortiguamiento.
- Restitución.
- Presión.
- Viscosidad.
- Caudales.
- Energía.
- Criterios de fractura.

Documenta ubicación, motivo, efecto y decisión.

### Ensayos

Repite las pruebas con propiedades físicas justificadas y masa real.

Incluye:

- Tracción.
- Compresión.
- Flexión.
- Pandeo.
- Placas.
- Vigas.
- Cuadernas.
- Conexiones.
- Fractura.
- Colisión.

### Criterio de aceptación

La fase solo se completa cuando las pruebas fundamentales tienen:

- Resultados repetibles.
- Unidades coherentes.
- Balances energéticos.
- Conservación de masa.
- Convergencia numérica suficiente.
- Comparaciones experimentales.
- Limitaciones documentadas.

## FASE 2 — CASCO CURVADO EN 3D

Construye una sección tridimensional de casco naval.

Incluye:

- Chapas curvas.
- Espesor.
- Cuadernas.
- Longitudinales.
- Baos.
- Bularcamas.
- Mamparos.
- Doble fondo.
- Refuerzos.
- Conexiones.

Valida flexión, torsión, presión, pandeo, deformación localizada y fractura.

Compara con referencias de ingeniería naval.

No pases al barco completo sin demostrar que esta geometría funciona.

## FASE 3 — ESTRUCTURA NAVAL COMPLETA

Integra los distintos elementos en una estructura resistente.

Investiga:

- Caminos de transmisión de cargas.
- Integridad estructural.
- Flexión longitudinal.
- Hogging.
- Sagging.
- Torsión.
- Cortante.
- Redistribución de esfuerzos.
- Fallos locales y globales.
- Resistencia última.
- Resistencia residual.
- Colapso progresivo.

Demuestra que la estructura completa responde correctamente.

## FASE 4 — BLOQUES Y SISTEMA DE CONSTRUCCIÓN NAVAL

Desarrolla el catálogo de bloques y componentes establecido.

Quiero:

- Variedad.
- Estética.
- Facilidad de construcción.
- Compatibilidad entre piezas.
- Variantes históricas y modernas.
- Geometría personalizada.
- Herramientas de construcción.
- Ensamblaje correcto.

Mantén separadas la construcción visual y la representación física cuando sea necesario.

## FASE 5 — COLISIONES UNIVERSALES

Desarrolla un sistema aplicable a todo tipo de contacto.

Incluye:

- Barco contra roca.
- Barco contra hielo.
- Barco contra otro barco.
- Barco contra pecio.
- Barco contra fondo.
- Fragmentos entre sí.
- Contactos internos.

Calcula:

- Área de contacto.
- Presión.
- Impulso.
- Fuerza.
- Fricción.
- Energía.
- Deformación.
- Transferencia de momento.
- Colisiones posteriores.

No todos los materiales deben presentar la misma respuesta.

## FASE 6 — DESTRUCCIÓN Y FRACTURA AVANZADAS

Profundiza en:

- Daños superficiales.
- Abolladuras.
- Plasticidad.
- Pandeo.
- Arrugamiento.
- Grietas.
- Fractura dúctil.
- Fractura frágil.
- Desgarros.
- Perforaciones.
- Remaches.
- Soldaduras.
- Fragmentación.
- Colapso progresivo.

La geometría debe reflejar el daño físico.

Las roturas deben ser consecuencia del estado material, las cargas y la estructura.

## FASE 7 — PROPULSIÓN Y SISTEMAS MECÁNICOS

Desarrolla los sistemas de propulsión de las distintas embarcaciones.

Incluye las diferentes tecnologías contempladas en el apartado 6.

Valida:

- Potencia.
- Par.
- Revoluciones.
- Transmisión.
- Empuje.
- Resistencia.
- Consumo energético.
- Inercia.
- Vibraciones.
- Interacción con el agua.

Cada tecnología debe tener su comportamiento correspondiente.

## FASE 8 — NAVEGACIÓN Y MANIOBRABILIDAD

Integra los controles, el puente, el timón, los instrumentos y los sistemas de propulsión.

Valida:

- Respuesta de dirección.
- Radio de giro.
- Inercia.
- Aceleración.
- Velocidad.
- Maniobras.
- Respuesta al oleaje.
- Diferencias entre distintos cascos.

No introduzcas cartografía ni planificación de viajes.

## FASE 9 — INUNDACIÓN Y DINÁMICA INTERIOR

Primero estabiliza y cierra mediante pruebas el sistema de agua que ya existe.

Después integra:

- Aberturas.
- Presión.
- Caudal.
- Flujo entre compartimentos.
- Aire comprimido.
- Ventilación.
- Burbujas.
- Superficies libres.
- Sloshing.
- Agua sobre cubiertas.
- Golpes hidráulicos cuando sean físicamente aplicables.
- Cargas sobre estructuras.

El agua debe modificar la estructura y la estructura debe modificar el flujo.

## FASE 10 — HIDROSTÁTICA Y ESTABILIDAD

Integra:

- Masa.
- Centro de gravedad.
- Centro de carena.
- Volumen desplazado.
- Calado.
- Asiento.
- Escora.
- Altura metacéntrica.
- Curvas GZ.
- Estabilidad intacta.
- Estabilidad con averías.
- Superficies libres.
- Reserva de flotabilidad.

El comportamiento debe ser específico de la embarcación.

## FASE 11 — OCÉANO, OLEAJE Y AMBIENTE

Desarrolla los efectos ambientales relevantes:

- Oleaje.
- Corrientes.
- Viento.
- Temperatura.
- Salinidad.
- Densidad.
- Presión.
- Turbulencia.
- Slamming.
- Agua embarcada.
- Vibraciones.
- Hielo.
- Icebergs.
- Contacto con arrecifes y rocas.

Investiga:

- Resonancia del balance.
- Balance paramétrico.
- Pérdida de estabilidad en olas.
- Surf-riding.
- Broaching.
- Cargas de olas.
- Interacción entre viento, corrientes y oleaje.

No todos los fenómenos necesitan el mismo nivel de detalle ni la misma frecuencia de cálculo.

## FASE 12 — ROTURA PROGRESIVA Y SECCIONES INDEPENDIENTES

Simula:

- Pérdida de continuidad estructural.
- Conexiones residuales.
- Movimiento entre secciones.
- Flexión relativa.
- Torsión.
- Fractura.
- Separación.
- Conservación del estado dinámico.

Cada sección debe mantener:

- Masa.
- Inercia.
- Geometría.
- Daños.
- Velocidad.
- Rotación.
- Agua.
- Aire.

## FASE 13 — DESCENSO SUBMARINO Y FRAGMENTOS

Simula:

- Gravedad.
- Flotabilidad.
- Arrastre.
- Masa añadida.
- Corrientes.
- Presión.
- Burbujas.
- Rotación.
- Fragmentación.
- Colisiones submarinas.
- Flotabilidad residual.

Cada fragmento debe tener una geometría y un comportamiento propio.

## FASE 14 — IMPACTO Y FORMACIÓN DEL PECIO

Incluye:

- Arena.
- Lodo.
- Arcilla.
- Grava.
- Roca.
- Penetración.
- Compactación.
- Fricción.
- Deslizamiento.
- Aplastamiento.
- Deformación.
- Enterramiento.
- Asentamiento.
- Distribución final de restos.

No utilices una posición final predeterminada.

## FASE 15 — INTEGRACIÓN UNIVERSAL, VALIDACIÓN Y OPTIMIZACIÓN

Integra todos los sistemas.

Ejecuta escenarios completos desde la navegación hasta el asentamiento del pecio.

Comprueba:

- Conservación.
- Estabilidad.
- Convergencia.
- Precisión.
- Rendimiento.
- Compatibilidad.
- Regresiones.
- Reproducibilidad.

El resultado debe ser una versión estable, funcional y documentada de HUNDIMIENTO.

---

# 9. FÍSICA DE MATERIALES

Desarrolla modelos específicos para:

## Acero

- Elasticidad.
- Plasticidad.
- Endurecimiento.
- Ductilidad.
- Fractura.
- Fatiga.
- Sensibilidad a velocidad.
- Anisotropía cuando corresponda.

Distingue aceros históricos y modernos.

## Hierro

Distingue propiedades y comportamiento del material utilizado.

## Madera

- Dirección de fibra.
- Anisotropía.
- Humedad.
- Flexión.
- Compresión.
- Tracción.
- Fractura.
- Astillamiento.
- Conexiones.

## Aluminio

- Plasticidad.
- Ductilidad.
- Fatiga.
- Deformación.
- Fractura.

## Vidrio

- Fractura.
- Rotura.
- Templado.
- Laminado.
- Fragmentación.

## Hormigón y materiales compuestos

Incluye los modelos apropiados de compresión, tracción, refuerzo, delaminación y fallo entre capas cuando correspondan.

Ningún material debe utilizar propiedades inventadas.

---

# 10. MOTOR DE DEFORMACIÓN Y REPRESENTACIÓN

Quiero una arquitectura híbrida:

**Construcción:** bloques y piezas reconocibles de Minecraft.

**Física:** representación adecuada de materiales, chapas, vigas, conexiones, contactos y estructuras.

**Visualización:** geometría que siga el estado físico calculado.

No utilices el desplazamiento arbitrario de vértices para simular una deformación.

Evalúa:

- FEM.
- Elementos de lámina.
- Elementos de viga.
- Elementos sólidos.
- Modelos cohesivos.
- Plasticidad.
- Remallado.
- Refinamiento adaptativo.
- Modelos reducidos.

La selección de métodos debe responder a las necesidades de cada elemento.

Evita el efecto plastilina, los estiramientos infinitos y los elementos degenerados.

Controla espesores, normales, triangulación, contactos e intersecciones.

La representación visual no debe modificar la simulación física.

---

# 11. MOTOR DEL AGUA

El agua interior y exterior deben ser coherentes.

Investiga:

- Navier-Stokes.
- Métodos de volúmenes finitos.
- VOF.
- SPH.
- RANS.
- URANS.
- LES.
- Modelos reducidos.

No implementes todos indiscriminadamente.

Selecciona las técnicas apropiadas.

El sistema debe contemplar:

- Flujo.
- Presión.
- Viscosidad.
- Densidad.
- Turbulencia.
- Superficies libres.
- Movimiento de aire.
- Burbujas.
- Cavitación.
- Chorros.
- Corrientes.
- Estelas.
- Arrastre.
- Masa añadida.

Conserva masa y momento.

No dupliques agua entre compartimentos y entorno exterior.

---

# 12. SISTEMAS FÍSICOS ADICIONALES DENTRO DEL ALCANCE

Quiero que investigues con más profundidad detalles que suelen quedar olvidados dentro de los sistemas existentes:

- Vibraciones estructurales.
- Vibraciones inducidas por motores y hélices.
- Fatiga por cargas repetidas.
- Movimiento de objetos interiores.
- Distribución de peso.
- Desplazamiento de masas no fijadas.
- Efectos térmicos sobre materiales.
- Dilatación y contracción cuando sean relevantes.
- Cargas de viento.
- Interacción con hielo.
- Interacción entre cuerpos cercanos.
- Transferencia de energía por impactos secundarios.
- Efectos de presión sobre estructuras cerradas.
- Cambios de geometría durante el hundimiento.
- Interacción entre sedimentos y estructuras.

No conviertas estos fenómenos en minijuegos o sistemas independientes.

Deben complementar la física naval existente.

---

# 13. ARQUITECTURA E INTEGRACIÓN CON MINECRAFT

Antes de realizar cambios, estudia el proyecto existente.

Respeta:

- Minecraft 1.21.1.
- NeoForge.
- Create Aeronautics.
- Sable.
- Las versiones y dependencias que utiliza actualmente el proyecto.

No cambies de loader, plataforma o sistema de física sin una razón técnica demostrable y sin explicar las consecuencias.

Comprueba:

- Ensamblaje.
- Masa de las contraptions.
- Geometría.
- Colisiones.
- Actualización de mallas.
- Estado de las piezas.
- Compatibilidad con el mundo.
- Persistencia.
- Guardado.
- Carga.
- Separación de cuerpos.
- Recuperación después de errores.

Si alguna función necesita modificar la arquitectura actual, documenta las alternativas.

No rompas el funcionamiento que ya existe.

---

# 14. SISTEMA DE VALIDACIÓN UNIVERSAL

Quiero que HUNDIMIENTO disponga de una batería permanente de pruebas.

## Materiales

Tracción, compresión, flexión, fractura y fatiga.

## Estructuras

Chapas, paneles reforzados, vigas, cuadernas y secciones completas.

## Navegación

Resistencia, propulsión, maniobrabilidad y respuesta dinámica.

## Hidráulica

Flujo, presión, caudal, aire y conservación.

## Estabilidad

Flotabilidad, superficies libres y estabilidad con averías.

## Colisiones

Contacto, transferencia de energía, deformación y fractura.

## Pecios

Movimiento submarino, impacto con el fondo y asentamiento.

## Escenarios completos

Combinaciones de varios sistemas en una misma simulación.

Para cada prueba documenta:

- Geometría.
- Material.
- Parámetros.
- Condiciones iniciales.
- Método.
- Resultado de referencia.
- Resultado calculado.
- Error.
- Sensibilidad de malla.
- Limitaciones.

Distingue siempre calibración y validación independiente.

---

# 15. AUDITORÍA PERMANENTE DE ERRORES Y APROXIMACIONES

Los problemas encontrados anteriormente deben servir como advertencia para todo el proyecto.

## 15.1. Rigideces artificiales

Busca cualquier reducción artificial del módulo de Young, módulo de cortante, rigidez de flexión, rigidez de conexiones o resistencia.

No deben existir multiplicadores ocultos que conviertan el acero en un material diferente.

## 15.2. Masa artificial

No utilices factores de masa para presentar resultados como si fueran físicamente reales.

Si se utiliza escalado de masa exclusivamente como técnica de estabilización numérica, documenta su efecto y compara con masa real.

Los resultados dinámicos finales deben utilizar masa física real o demostrar que la aproximación conserva las magnitudes relevantes.

## 15.3. Coeficiente de Poisson

Comprueba su uso en las formulaciones de placas y sólidos.

No omitas términos que modifiquen la respuesta mecánica.

## 15.4. Orden de actualización

Asegúrate de que las fuerzas, movimientos, deformaciones y criterios de fractura utilicen estados coherentes del mismo paso de simulación.

No midas una deformación antes de aplicar un movimiento que ya se ha producido.

## 15.5. Conservación energética

Impide energía artificial durante:

- Contactos.
- Rebotes.
- Separación de chapas.
- Fragmentación.
- Fractura.
- Cambios de cuerpo.
- Acoplamiento entre fluidos y estructuras.

No elimines universalmente el rebote. Utiliza modelos de contacto apropiados.

## 15.6. Dependencia de malla

Investiga la regularización de fractura, la longitud característica y los modelos cohesivos.

Un resultado no debe cambiar radicalmente por una pequeña modificación de la resolución.

## 15.7. Pesos mínimos artificiales

Evita límites de masa arbitrarios que alteren la dinámica de fragmentos pequeños.

## 15.8. Auditoría universal

Aplica estas comprobaciones también a:

- Agua.
- Aire.
- Propulsión.
- Navegación.
- Colisiones.
- Estabilidad.
- Fragmentos.
- Fondo marino.

No basta con corregir los errores conocidos. Hay que buscar otros similares.

---

# 16. HERRAMIENTAS DE DIAGNÓSTICO Y RENDIMIENTO

Desarrolla herramientas para visualizar:

- Geometría.
- Tensiones.
- Deformaciones.
- Espesor.
- Pandeo.
- Fracturas.
- Conexiones.
- Presión.
- Caudales.
- Velocidades.
- Fuerzas.
- Momentos.
- Energía.
- Masa.
- Centro de gravedad.
- Centro de carena.
- Contactos.
- Estado de inundación.

Permite seleccionar piezas y examinar su estado.

Implementa registros temporales y reproducción cuando resulte viable.

Para el rendimiento investiga:

- Multithreading.
- Job systems.
- SIMD.
- GPU.
- BVH.
- Broad phase.
- Narrow phase.
- Reutilización de memoria.
- Object pooling.
- Refinamiento adaptativo.
- LOD físico.
- Modelos reducidos.
- Actualización local.
- Gestión de fragmentos.

No elimines física fundamental para ganar FPS.

Optimiza después de establecer una referencia de precisión y rendimiento.

---

# 17. INVESTIGACIÓN AUTOMÁTICA DE DETALLES FÍSICOS QUE FALTEN

Quiero que durante todo el proyecto sigas buscando fenómenos que todavía no hemos contemplado.

No quiero que te limites a las listas anteriores.

Para cada sistema pregúntate:

- ¿Qué ocurre antes del fenómeno?
- ¿Qué ocurre durante?
- ¿Qué ocurre después?
- ¿Qué sucede a escalas pequeñas?
- ¿Qué sucede a escala global?
- ¿Qué otros materiales intervienen?
- ¿Qué otras estructuras reciben cargas?
- ¿Qué consecuencias tiene sobre el agua?
- ¿Qué consecuencias tiene sobre la estabilidad?
- ¿Qué cambia en la geometría?
- ¿Qué se conserva?
- ¿Qué se pierde?
- ¿Qué observamos en barcos reales?
- ¿Qué modelo científico permite estudiarlo?

Identifica microfenómenos, interacciones y efectos secundarios.

No inventes mil características repetidas para alcanzar una cifra. La calidad y la diferenciación física son más importantes que la cantidad.

Registra cada hallazgo y explica si merece implementación dentro del enfoque de HUNDIMIENTO.

---

# 18. ESTADOS DE IMPLEMENTACIÓN

Mantén una tabla para todas las características:

1. No implementada.
2. Prototipo.
3. Parcialmente implementada.
4. Implementada sin validar.
5. Validada mediante pruebas aisladas.
6. Validada en integración.

No utilices la palabra terminado sin pruebas que lo justifiquen.

Una clase, una interfaz o un efecto visual no demuestran que exista un sistema funcional.

---

# 19. MÉTODO OBLIGATORIO DE TRABAJO

Antes de cada fase:

1. Audita el código relevante.
2. Estudia las referencias científicas.
3. Define qué debe conseguirse.
4. Diseña los ensayos.
5. Define los criterios de aceptación.
6. Implementa.
7. Prueba.
8. Corrige.
9. Integra.
10. Documenta.

No pases a una nueva fase dependiente si la anterior presenta errores fundamentales.

No trabajes en múltiples grandes sistemas incompatibles simultáneamente.

Mantén una copia de seguridad antes de cambios importantes.

Conserva las pruebas anteriores para detectar regresiones.

---

# 20. ENTREGABLES

Para cada fase entrega:

- Diagnóstico.
- Bibliografía consultada.
- Datos experimentales utilizados.
- Diseño técnico.
- Archivos modificados.
- Código.
- Resultados.
- Curvas.
- Comparaciones.
- Capturas de Minecraft.
- Vídeos.
- Pruebas.
- Errores encontrados.
- Limitaciones.
- Estado actualizado.

No afirmes haber ejecutado Minecraft si no lo has ejecutado.

No afirmes haber visto un pecio, una película o un documento si no has podido acceder a él.

No afirmes que una simulación coincide con un ensayo si no tienes los datos para comprobarlo.

---

# 21. CRITERIO DE CALIDAD FINAL

HUNDIMIENTO debe conseguir que:

- Los barcos puedan construirse con facilidad y variedad.
- Sus piezas tengan una identidad visual convincente.
- Los interiores y sistemas básicos funcionen.
- Los controles de navegación sean adecuados.
- La maquinaria responda físicamente.
- Los materiales tengan propiedades individuales.
- Las estructuras transmitan cargas.
- Las deformaciones sean coherentes.
- Las colisiones tengan consecuencias reales.
- Las roturas sean progresivas.
- El agua se comporte como un fluido.
- El aire tenga efectos físicos.
- La estabilidad dependa de la embarcación.
- Las secciones puedan separarse.
- Los fragmentos tengan masa e inercia.
- El hundimiento sea una consecuencia física.
- Los pecios tengan geometría propia.
- El impacto con el fondo sea realista.
- Los resultados puedan compararse con investigación real.

Todo debe funcionar de manera integrada.

No quiero barcos que parezcan realistas únicamente en una captura.

Quiero que se comporten de forma físicamente coherente durante toda la simulación.

---

# 22. INSTRUCCIÓN FINAL

Este documento define el alcance y la dirección de HUNDIMIENTO.

No debes interpretarlo como una orden para implementar todo de una vez.

Debes utilizarlo como referencia permanente durante el desarrollo.

No conviertas HUNDIMIENTO en un mod de cartografía, economía, misiones o simulación de vida.

No centres el proyecto en el Titanic.

No centres el proyecto en una sola clase de barco.

No centres la física en una única estructura.

Quiero un motor universal de construcción, funcionamiento, navegación y simulación naval.

La investigación de naufragios reales, pecios y experimentos debe orientar continuamente el desarrollo.

La película Titanic de 1997 puede utilizarse como referencia cinematográfica secundaria, pero los resultados físicos deben fundamentarse en ingeniería, datos experimentales y documentación real.

La construcción debe seguir siendo Minecraft.

La física debe ser mucho más avanzada que la física de bloques convencional.

**QUIERO UN MOD EN EL QUE PUEDA CONSTRUIR UN BARCO, NAVEGAR CON ÉL, SOMETERLO A CUALQUIER CONDICIÓN FÍSICA, VER CÓMO SE DEFORMA, SE DESTRUYE, SE INUNDA, SE HUNDE Y TERMINA CONVERTIDO EN UN PECIO CUYA GEOMETRÍA SEA EL RESULTADO DE TODO LO QUE LE HA OCURRIDO.**

No quiero un proyecto que prometa mil características.

Quiero un proyecto en el que cada característica importante funcione de verdad.

Empieza por auditar el estado actual de HUNDIMIENTO, conserva lo que ya funciona y continúa con la Fase 1 hasta conseguir una base física validada.

Después avanza por las fases descritas, sin abandonar ningún requisito y sin fingir resultados.