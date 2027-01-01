package com.leorivdia.hundimiento;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    public static final ModConfigSpec SERVER, CLIENT;

    public static final ModConfigSpec.DoubleValue VIDA, VEJEZ, VELOCIDAD, CAUDAL, FUGA_DE_AIRE, DENSIDAD_HUNDIDO, AMORTIGUACION, OLEAJE, RESISTENCIA, DEFORMACION, HELICES, MAQUINAS, AVERIAS;
    public static final ModConfigSpec.BooleanValue ARMAZON, CASCO_SE_EMPAPA, FLOTACION_RAPIDA, PUERTAS_CEDEN, CHOQUES, ROMPE_TERRENO, SE_PARTE, IMPLOSIONES, RESBALA, LASTRE,
            NAVEGACION, SE_DOBLA, SIN_ENERGIA, PUERTAS_BLOQUEADAS, HUMO, CALDERAS, POLVORA, RESTOS;
    public static final ModConfigSpec.IntValue MAX_CELDAS, MAX_ESCOMBROS;

    public static final ModConfigSpec.BooleanValue SUPERFICIE, OCULTAR_MAR, FONDO_LISO, CASCO_CURVO, CHORROS, PROFUNDIDAD, MAR_CLARO, SONIDO, ESTELA, PARTICULAS, TEMBLOR;
    public static final ModConfigSpec.DoubleValue VOLUMEN;
    public static final ModConfigSpec.IntValue DISTANCIA;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        VELOCIDAD = b.comment("Velocidad de la inundacion. 1 = tiempo real; 5 = cinco veces mas rapido.")
                .defineInRange("velocidad", 1.0, 0.0, 100.0);
        CAUDAL = b.comment("Coeficiente de descarga de los huecos. En barcos reales ronda 0.6.")
                .defineInRange("coeficienteDeDescarga", 0.6, 0.05, 1.0);
        FUGA_DE_AIRE = b.comment("Segundos que tarda en escapar por rendijas el aire atrapado. 0 = salas hermeticas.")
                .defineInRange("fugaDeAire", 10.0, 0.0, 100000.0);
        CASCO_SE_EMPAPA = b.comment("Si es verdadero, un casco de madera inundado se empapa y acaba hundiendose.",
                        "Si es falso, la madera inundada se queda flotando a ras de agua.")
                .define("cascoSeEmpapa", true);
        DENSIDAD_HUNDIDO = b.comment("Densidad de un casco empapado e inundado del todo, comparada con la del agua.")
                .defineInRange("densidadCascoEmpapado", 1.12, 1.0, 3.0);
        AMORTIGUACION = b.comment("Freno del agua al balanceo y al cabeceo.")
                .defineInRange("amortiguacion", 1.0, 0.0, 10.0);
        OLEAJE = b.comment("Balanceo por el oleaje, mayor con lluvia y tormenta. 0 = mar en calma. Los barcos grandes apenas lo notan.")
                .defineInRange("oleaje", 1.0, 0.0, 5.0);
        NAVEGACION = b.comment("Un barco alargado corta el agua de proa y se agarra a ella de costado: conserva la inercia, no derrapa al girar",
                        "y se tumba un poco hacia fuera de la curva. Nunca va mas despacio que con el freno normal de Sable.")
                .define("navegacionRealista", true);
        HELICES = b.comment("Cuanto mas empuja una helice de Create Aeronautics dentro del agua que en el aire. Una helice de barco que se queda fuera del agua,",
                        "por ejemplo al levantarse la popa, casi no empuja. Los timones sumergidos tambien hacen mas fuerza. 0 = todo como sin este mod.")
                .defineInRange("empujeDeHelicesBajoElAgua", 1.5, 0.0, 10.0);
        MAQUINAS = b.comment("Velocidad de los barcos que se llevan con el timon. Con 1, la de los barcos de verdad de su tamano: uno de 30 bloques corre a unos 9 nudos y uno de 200 a mas de 20.")
                .defineInRange("velocidadConTimon", 1.0, 0.2, 4.0);
        AVERIAS = b.comment("Averias que pasan solas en las calderas y las carboneras: una valvula que se atasca, carbon que se calienta, polvo que se prende con un golpe. Con 1 son raras, como en la realidad; con 0 no pasan nunca.")
                .defineInRange("averiasAlAzar", 1.0, 0.0, 200.0);
        PUERTAS_BLOQUEADAS = b.comment("Con agua detras, la presion no deja abrir puertas ni trampillas a mano.")
                .define("puertasBloqueadasPorElAgua", true);
        PUERTAS_CEDEN = b.comment("Las puertas, trampillas y ventanas cerradas aguantan un tiempo con agua a un lado: primero filtran, luego crujen",
                        "y al final revientan. Cuanta mas presion, antes; las de metal aguantan bastante mas que las de madera.")
                .define("puertasYVentanasCeden", true);
        LASTRE = b.comment("Reparte el lastre para que un barco algo desigual flote derecho, como se hace en la realidad.",
                        "Solo escora si la diferencia de peso es enorme o si le entra agua.")
                .define("lastreAutomatico", true);
        FLOTACION_RAPIDA = b.comment("Calcula la flotacion de los bloques por grupos en lugar de uno a uno como hace Sable.",
                        "Imprescindible para barcos enormes. Los cambios se aplican al volver a entrar en el mundo.")
                .define("flotacionRapida", true);
        MAX_CELDAS = b.comment("Tamano maximo de la caja que envuelve al barco, en millones de bloques.")
                .defineInRange("maximoMillonesDeCeldas", 150, 1, 150);
        CHOQUES = b.comment("Los choques abollan, agrietan y rompen el casco segun la energia del golpe.")
                .define("choques", true);
        RESISTENCIA = b.comment("Resistencia de los cascos. 2 = el doble de duros, 0.5 = la mitad.")
                .defineInRange("resistencia", 1.0, 0.05, 100.0);
        ROMPE_TERRENO = b.comment("Los barcos tambien rompen el terreno contra el que chocan: apartan la arena y arrancan roca y hielo.")
                .define("rompeElTerreno", true);
        SE_PARTE = b.comment("Un barco largo se parte en dos si el agua o un golpe lo doblan mas de lo que aguanta.")
                .define("sePartenEnDos", true);
        SE_DOBLA = b.comment("Al partirse, las dos mitades siguen un rato unidas por el fondo o por la cubierta, como una bisagra,",
                        "y la que se hunde tira de la otra hasta que la chapa se desgarra.")
                .define("seDoblaAntesDePartirse", true);
        SIN_ENERGIA = b.comment("Al inundarse la sala de maquinas se apagan los motores, las calderas y los hornos, y el barco se queda a oscuras.")
                .define("seQuedaSinEnergia", true);
        HUMO = b.comment("Un incendio a bordo llena de humo las salas, y el humo sube por escaleras y escotillas y no deja ver ni respirar.")
                .define("humoDeIncendios", true);
        CALDERAS = b.comment("Una caldera de Create en marcha puede reventar si el agua fria llega a sus quemadores.")
                .define("calderasRevientan", true);
        POLVORA = b.comment("Un barril o un cofre con polvora, TNT o cohetes estalla si lo rodean las llamas o si algo revienta a su lado.")
                .define("polvoraExplota", true);
        RESTOS = b.comment("Donde se hunde un barco quedan un rato tablas flotando y, si llevaba maquinas, una mancha de aceite. Solo se ven: no dan tirones.")
                .define("restosEnLaSuperficie", true);
        VIDA = b.comment("Rapidez con la que los pecios se cubren de algas y corales. 0 = no crece nada.")
                .defineInRange("vidaEnLosPecios", 1.0, 0.0, 50.0);
        VEJEZ = b.comment("Horas de juego que tarda un pecio en coger el color de los que llevan un siglo en el fondo: oxido, limo y lodo. 0 = no cambia de color.")
                .defineInRange("horasHastaElOxido", 3.0, 0.0, 1000.0);
        RESBALA = b.comment("En una cubierta muy inclinada la gente, los animales y los objetos resbalan cuesta abajo. Agachado se aguanta mas.")
                .define("resbalarEnCubierta", true);
        IMPLOSIONES = b.comment("Las salas cerradas con aire revientan hacia dentro por la presion cuando bajan demasiado.")
                .define("implosiones", true);
        MAX_ESCOMBROS = b.comment("Trozos sueltos en movimiento a la vez. Los que sobran van directos al fondo, sin perderse.")
                .defineInRange("trozosSueltosALaVez", 40, 0, 5000);
        ARMAZON = b.comment("Calcula el golpe contra el fondo con un armazon: cada bloque, unido a sus vecinos por chapa que cede, se pliega y se parte. Apagado, se usan los dobleces de antes.")
                .define("armazon", true);
        DEFORMACION = b.comment("Cuanto se deforman el casco y el fondo marino cuando el barco toca fondo. 0 = nada, 2 = el doble.")
                .defineInRange("deformacionAlTocarFondo", 1.0, 0.0, 5.0);
        SERVER = b.build();

        b = new ModConfigSpec.Builder();
        SUPERFICIE = b.comment("Dibujar el agua dentro del barco.").define("aguaInterior", true);
        CASCO_CURVO = b.comment("El casco se dibuja siguiendo la curva del barco. Sin esto, con los bloques a la vista; el relieve y los dibujos son los mismos.").define("cascoCurvo", false);
        FONDO_LISO = b.comment("El fondo del mar se ve como una superficie seguida, sin escalones. Los bloques son los de siempre.").define("fondoLiso", true);
        OCULTAR_MAR = b.comment("No dibujar el mar dentro de las salas secas.").define("ocultarMar", true);
        CHORROS = b.comment("Dibujar los chorros de agua que entran por los huecos.").define("chorros", true);
        MAR_CLARO = b.comment("Mar transparente: bajo el agua se ve lejos y con luz a cualquier profundidad, para poder mirar bien los barcos. Quitado, el mar es como el de verdad: turbio y negro en el fondo.").define("marTransparente", false);
        PROFUNDIDAD = b.comment("Bajo el agua, el color cambia con la profundidad como en el mar de verdad: azul claro arriba y casi negro en el abismo.").define("colorSegunLaProfundidad", true);
        SONIDO = b.comment("Las explosiones lejanas se oyen mas tarde de lo que se ven, y bajo el agua el sonido llega apagado.").define("sonidoRealista", true);
        ESTELA = b.comment("Dibujar la estela y las olas de proa de los barcos que navegan.").define("estela", true);
        PARTICULAS = b.comment("Salpicaduras, burbujas y espuma.").define("particulas", true);
        TEMBLOR = b.comment("La camara tiembla cerca de un boquete por el que entra mucha agua y en medio de una corriente.").define("temblorDeCamara", true);
        VOLUMEN = b.comment("Volumen de los sonidos de inundacion.").defineInRange("volumen", 0.6, 0.0, 1.0);
        DISTANCIA = b.comment("Distancia maxima a la que se dibuja el agua interior, en bloques.")
                .defineInRange("distancia", 256, 32, 1024);
        CLIENT = b.build();
    }

    private Config() {
    }
}
