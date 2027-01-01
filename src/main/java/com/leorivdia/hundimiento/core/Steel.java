package com.leorivdia.hundimiento.core;

/**
 * De que esta hecha una chapa y como responde. Aqui no hay ningun «se rompe al estirarse tanto»: lo que aguanta depende de su espesor, de lo que mide el trozo
 * sobre el que se mide, de si la estiran, la aprietan o la cortan, y de lo deprisa que se haga.
 *
 * Cada numero dice de donde sale. Los que no salen de un ensayo publicado llevan escrito «estimado».
 */
public class Steel {
    public final String name;
    /** Modulo de Young, limite elastico y curva de endurecimiento K (e0 + e)^n, en pascales. */
    public final double young, yield, strength, power, start;
    /** Cowper y Symonds: cuanto sube el limite elastico con la rapidez. */
    public final double rate, rateQ;
    /** Estiramiento repartido y estiramiento de la estriccion, del criterio de Germanischer Lloyd. */
    public final double spread, neck;
    /** Kilos por metro cubico. */
    public final double density;
    /** Si se parte sin avisar en vez de estirarse. */
    public final boolean brittle;

    /**
     * Una potencia ya calculada. Durante un golpe se piden cientos de millones y se llevaban la mitad del tiempo: aqui estan apuntadas 64 por cada vez que se dobla el numero, y entre
     * una y otra se sigue la recta. Se aparta de la de verdad menos de una parte en cien mil.
     */
    private static final class Power {
        private static final int LOW = 1023 - 40, HIGH = 1023 + 24;
        private final double p;
        private final double[] known;

        Power(double p) {
            this.p = p;
            known = new double[((HIGH - LOW) << 6) + 1];
            for (int k = 0; k < known.length; k++) known[k] = Math.pow(Double.longBitsToDouble((long) LOW + (k >> 6) << 52 | (long) (k & 63) << 46), p);
        }

        double at(double x) {
            long bits = Double.doubleToRawLongBits(x);
            int k = (int) (bits >> 46) - (LOW << 6);
            if (k < 0 || k >= known.length - 1) return Math.pow(x, p);
            double part = (bits & (1L << 46) - 1) * 0x1p-46;
            return known[k] + part * (known[k + 1] - known[k]);
        }
    }

    private final Power harden, quicken;

    public Steel(String name, double young, double yield, double strength, double power, double rate, double rateQ, double spread, double neck, double density, boolean brittle) {
        this.name = name;
        this.young = young;
        this.yield = yield;
        this.strength = strength;
        this.power = power;
        this.rate = rate;
        this.rateQ = rateQ;
        this.spread = spread;
        this.neck = neck;
        this.density = density;
        this.brittle = brittle;
        // El principio de la curva pasa justo por el limite elastico.
        start = power > 0 ? Math.pow(yield / strength, 1 / power) : 0;
        harden = new Power(power);
        quicken = new Power(1 / rateQ);
    }

    /**
     * Chapa del casco del Titanic. Limite elastico 193,1 MPa, resistencia 417,1 MPa y 29 % en una probeta de 25 mm: Felkins, Leighly y Jankovic, JOM 50 (1998). La curva
     * K (e0 + e)^n es la que da esa resistencia con n = 0,2, el exponente habitual del acero suave. La rapidez, C = 40,4 y q = 5: Cowper y Symonds (1957), recogido por Ko y
     * otros (2018). Estiramiento de rotura 0,056 + 0,54 t/l: Germanischer Lloyd, medido en costados de barcos chocados.
     */
    public static final Steel TITANIC = new Steel("acero del Titanic", 206e9, 193.1e6, 703e6, 0.2, 40.4, 5, 0.056, 0.54, 7850, false);
    /** Acero naval corriente de hoy, S235: limite 284 MPa, K = 730 MPa y n = 0,2, los medidos por Ridwan y otros (2022). */
    public static final Steel MILD = new Steel("acero suave", 206e9, 284e6, 730e6, 0.2, 40.4, 5, 0.056, 0.54, 7850, false);
    /** Madera de pino a lo largo de la veta: rigida para lo que pesa, y se parte casi sin ceder. Estimado con valores corrientes de madera estructural. */
    public static final Steel WOOD = new Steel("madera", 11e9, 35e6, 35e6, 0, 0, 1, 0.004, 0.02, 550, true);

    /** Aluminio naval 5083 soldado: 70 GPa, cede a 125 MPa y rompe a 275. Valores de manual para la zona soldada, que es la que falla. */
    public static final Steel ALUMINIUM = new Steel("aluminio 5083", 70e9, 125e6, 420e6, 0.19, 0, 1, 0.05, 0.35, 2660, false);
    /** Fibra de vidrio con poliester, tejido y manta: rigida para lo que pesa y sin aviso. Valores de manual. */
    public static final Steel GRP = new Steel("fibra de vidrio", 14e9, 160e6, 160e6, 0, 0, 1, 0.006, 0.01, 1700, true);
    /** Fibra de carbono con epoxi, en capas cruzadas. Valores de manual. */
    public static final Steel CARBON = new Steel("fibra de carbono", 60e9, 550e6, 550e6, 0, 0, 1, 0.003, 0.005, 1550, true);

    /**
     * El mismo acero para una malla que ya ve las cuadernas, de unos centimetros. Lo de Germanischer Lloyd esta medido sobre costados enteros y ya cuenta con que la chapa se
     * estira mas junto a cada refuerzo; aqui eso sale solo, y lo que falta es lo que da una probeta: el estiramiento repartido, igual al exponente n, y la estriccion. Con esos
     * numeros salen los ensayos de Alsos y Amdahl (2009) y los de Applied Sciences 11, 3774 (2021): ver Panel.
     */
    public Steel fine() {
        return brittle ? this : new Steel(name, young, yield, strength, power, rate, rateQ, Math.max(spread, power), 0.30, density, false) {
            @Override
            public double crease() {
                return Steel.this.crease();
            }

            // Con esta malla los pliegues se ven, y salen solos cuando la chapa se hace inestable: rebajarle ademas lo que aguanta apretada seria contarlos dos veces.
            @Override
            public double crest(double thick, double b) {
                return 1;
            }

            @Override
            public double fold(double thick, double b) {
                return 1;
            }
        };
    }

    /** La tension con la que sigue cediendo cuando ya se ha estirado e de forma permanente. */
    public double flow(double e) {
        return power <= 0 ? yield : strength * harden.at(start + Math.max(0, e));
    }

    /** Lo que se endurece por ir deprisa. speed, en estiramiento por segundo. */
    public double hurry(double speed) {
        return rate <= 0 || speed <= 0 ? 1 : 1 + quicken.at(speed / rate);
    }

    /**
     * Lo que se dana por cada radian que se dobla en seco. La chapa naval corriente tiene que poder doblarse 180 grados sobre un mandril de tres veces su espesor sin agrietarse: la
     * cara de fuera se estira un 25 %, la tercera parte de lo que aguanta tan de cerca. El acero del Titanic en agua a dos bajo cero estaba por debajo de su temperatura de
     * transicion (32 a 56 grados, Felkins 1998) y se agrietaba al doblarse: tres veces y media mas, estimado.
     */
    public double crease() {
        return brittle ? 2.5 : this == TITANIC ? 0.35 : 0.1;
    }

    /**
     * Lo que se puede estirar, tirando de ella en una sola direccion, un trozo de chapa de ese espesor medido sobre esa longitud. Cuanto mas largo es el trozo, menos: la
     * estriccion ocupa siempre lo mismo, unas pocas veces el espesor, y se reparte entre mas metros.
     */
    public double reach(double thick, double long_) {
        return spread + neck * thick / long_;
    }

    /** Desde que parte de ese estiramiento empieza la estriccion: hasta ahi no hay dano, solo chapa mas larga. */
    public double onset(double thick, double long_) {
        return spread / reach(thick, long_);
    }

    /**
     * Cuanto dano hace un mismo estiramiento segun como este tirada la chapa. Cada tira mira solo lo que se estira en su direccion, y una chapa se estriccia cuando ese estiramiento
     * llega a un limite que casi no cambia con lo que tiren de ella de lado: es la forma de las curvas de limite de Hill y de Bressan y Williams, que Alsos y otros (2008) usan para
     * chapa de barco. Si la cortan, cuenta la tension mayor (Cockcroft y Latham); y si la aprietan, nada. mean es la presion media y most la tension mayor, las dos en veces la
     * equivalente.
     */
    public static double hurt(double mean, double most) {
        return mean <= -1 / 3.0 ? 0 : mean >= 1 / 3.0 ? 1 : Math.max(0, most);
    }

    // ---------------------------------------------------------------- apretada

    /** Esbeltez de la chapa entre dos refuerzos separados b. */
    private double slender(double thick, double b) {
        return b / thick * Math.sqrt(yield / young);
    }

    /** Parte de su limite elastico que aguanta apretada antes de pandearse: formula de Paik para chapa entre refuerzos. */
    public double crest(double thick, double b) {
        double k = slender(thick, b);
        return k <= 1.5 ? -0.032 * k * k * k * k + 0.002 * k * k + 1 : k <= 3 ? 1.274 / k : 1.248 / (k * k) + 0.283;
    }

    /** Parte que sigue aguantando mientras se va plegando como un acordeon: Simonsen, para chapa que se aplasta de canto. */
    public double fold(double thick, double b) {
        return Math.min(0.9 * crest(thick, b), 14.76 / 4 * Math.pow(thick / b, 2 / 3.0));
    }

    /** Medio pliegue: lo que mide cada cara de una arruga. Simonsen. */
    public static double leaf(double thick, double b) {
        return 0.671 * Math.pow(b, 2 / 3.0) * Math.pow(thick, 1 / 3.0);
    }
}
