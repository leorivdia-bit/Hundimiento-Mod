// La superficie del mar: varias olas pequenas que se cruzan. No mueve los vertices, asi que el agua sigue donde el juego cree que esta.
float ola(vec2 p, float t) {
    float h = 0.0;
    h += 0.50 * ruido(p * vec2(0.55, 0.80) + vec2(t * 0.42, t * 0.20));
    h += 0.27 * ruido(p * vec2(1.35, 1.10) + vec2(-t * 0.50, t * 0.46));
    h += 0.15 * ruido(p * vec2(2.90, 2.50) + vec2(t * 0.80, -t * 0.66));
    h += 0.08 * ruido(p * 6.1 + vec2(-t * 1.2, t * 1.0));
    return h;
}

vec3 normalAgua(vec2 p, float t, float lejos) {
    const float e = 0.09;
    // De lejos las olas pequenas se funden: si no, el mar entero parpadea.
    float fuerza = 0.115 * OLAS / (1.0 + lejos * 0.018);
    float a = ola(p, t), b = ola(p + vec2(e, 0.0), t), c = ola(p + vec2(0.0, e), t);
    return normalize(vec3((a - b) / e * fuerza, 1.0, (a - c) / e * fuerza));
}

// La red de luz que se ve en el fondo de una piscina.
float causticas(vec2 p, float t) {
    float s = 0.0, k = 1.0;
    vec2 q = p * 0.62;
    for (int i = 0; i < 3; i++) {
        q += vec2(sin(q.y * 1.7 + t * 0.55), cos(q.x * 1.5 - t * 0.48)) * 0.55;
        float d = abs(ruido(q * k + float(i) * 7.3 + t * 0.12) - 0.5) * 2.0;
        s += pow(1.0 - d, 7.0) / k;
        k *= 1.7;
    }
    return s;
}
