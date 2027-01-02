// Reune todas las luces sobre una superficie. lm: luz de antorchas y de cielo, de 0 a 1; ao: lo encajonada que esta la esquina.
uniform float nightVision;
uniform float screenBrightness;
uniform bool hasSkylight;
uniform bool hasCeiling;
uniform vec3 fogColor;
uniform vec3 shadowLightPosition;
uniform int isEyeInWater;

// Lo hondo que esta la camara. El mod oscurece el azul del mar un 2,2 % por bloque: del color que trae se saca la profundidad.
float hondura(float h) {
    return clamp(-log(max(fogColor.b, 0.0001) / (0.644 * mix(0.04, 1.0, deDia(h)))) / 0.022, 0.0, 400.0);
}

vec3 luzAntorcha(float b) {
    // Naranja cerca del fuego, y se apaga hacia un ambar oscuro.
    return vec3(1.00, 0.68, 0.38) * (1.9 * pow(b, 4.5) + 0.42 * b * b);
}

// red: el dibujo de la luz del sol al pasar por las olas, 1 si no hay.
vec3 iluminar(vec3 albedo, vec3 normalVista, vec3 pie, vec3 normalMundo, vec2 lm, float ao, float traslucido, float red) {
    float h = altoSol(), cieloLm = lm.y * lm.y;
    vec3 total = vec3(0.0);
    if (hasSkylight) {
        // Lo que deja pasar el agua que hay por encima cuando se bucea: el rojo se va el primero.
#ifdef MAR_CLARO
        float hondo = isEyeInWater == 1 ? min(max(0.0, hondura(h) - pie.y), 14.0) : 0.0;
#else
        float hondo = isEyeInWater == 1 ? min(max(0.0, hondura(h) - pie.y), 30.0) : 0.0;
#endif
        vec3 queda = exp(-hondo * vec3(0.110, 0.030, 0.019));
        float cara = dot(normalVista, normalize(shadowLightPosition)), da = clamp(cara, 0.0, 1.0);
        da = mix(da, 0.55 + 0.35 * abs(cara), traslucido);
        vec3 sol = luzDirecta(h);
        sol = mix(sol, vec3(brillo(sol)), 0.35 * deDia(h)) * da * mix(1.0, 0.80, deDia(h));
        float mojado = 0.0;
#ifdef SOMBRAS
        if (da > 0.001) sol *= sombra(pie, normalMundo, clamp(cara, 0.0, 1.0), isEyeInWater == 1, mojado);
        // Fuera del alcance del mapa de sombras, y dentro de las cuevas, decide la luz del cielo que ya calcula el juego.
        if (isEyeInWater != 1) sol *= smoothstep(0.02, 0.35, lm.y + mojado);
#else
        sol *= isEyeInWater == 1 ? 1.0 : smoothstep(0.80, 0.97, lm.y);
#endif
        // Con la profundidad las lineas de luz tambien se emborronan.
        if (isEyeInWater == 1) sol *= vec3(0.80, 0.95, 1.0) * queda * mix(1.0, red, exp(-hondo * 0.045));
        else if (mojado > 0.0) sol *= mix(vec3(1.0), exp(-(1.0 - lm.y) * 15.0 * vec3(0.16, 0.050, 0.030)), mojado);
        total += sol * (0.65 + 0.35 * ao);
        vec3 delCielo = luzCielo(h) * cieloLm;
        // Dentro del agua la claridad viene de todas partes, y se apaga igual que el sol.
#ifdef MAR_CLARO
        if (isEyeInWater == 1) delCielo = luzCielo(h) * (0.62 + 0.38 * cieloLm) * queda;
#else
        if (isEyeInWater == 1) delCielo = luzCielo(h) * (0.10 + 0.90 * cieloLm) * queda;
#endif
        total += delCielo * (0.72 + 0.28 * normalMundo.y) * ao;
        // Un poco de rebote del suelo, para que las paredes en sombra no se queden muertas.
        total += luzDirecta(h) * queda * 0.075 * cieloLm * (0.6 - 0.4 * normalMundo.y) * ao;
    } else total += (luz(fogColor) * 1.6 + vec3(0.36, 0.26, 0.22)) * (0.8 + 0.2 * normalMundo.y) * ao;
    total += luzAntorcha(lm.x) * mix(1.0, 0.75, cieloLm * deDia(h)) * (0.45 + 0.55 * ao);
    total += (0.0055 + 0.010 * screenBrightness) * ao;
    total += nightVision * vec3(0.26, 0.30, 0.34) * ao;
    // Al aire libre, sin quemar los claros: que en una pared blanca al sol se siga viendo su dibujo, como en el juego sin paquete.
    if (isEyeInWater != 1) total *= 0.76;
    return albedo * total * LUZ;
}
