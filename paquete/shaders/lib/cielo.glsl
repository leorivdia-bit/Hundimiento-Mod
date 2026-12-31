// El cielo y las luces, segun lo alto que esta el sol. Todo en luz de verdad.
uniform vec3 sunPosition;
uniform vec3 upPosition;
uniform float rainStrength;

vec3 haciaSol() { return normalize(sunPosition); }
float altoSol() { return dot(normalize(sunPosition), normalize(upPosition)); }

float deDia(float h) { return smoothstep(-0.10, 0.22, h); }
float ocaso(float h) { return exp(-pow((h - 0.03) / 0.16, 2.0)) * (1.0 - 0.8 * rainStrength); }

// Lo que da el sol, o la luna de noche.
vec3 luzDirecta(float h) {
    vec3 sol = mix(vec3(1.55, 0.62, 0.22), vec3(1.52, 1.34, 1.09), smoothstep(0.02, 0.42, h)) * smoothstep(-0.02, 0.12, h);
    vec3 luna = vec3(0.055, 0.080, 0.140) * smoothstep(-0.02, 0.12, -h);
    return (sol + luna) * (1.0 - 0.88 * rainStrength);
}

// Lo que llega de todo el cielo a la vez.
vec3 luzCielo(float h) {
    vec3 dia = vec3(0.30, 0.43, 0.66), tarde = vec3(0.50, 0.38, 0.52), noche = vec3(0.030, 0.043, 0.080);
    vec3 c = mix(noche, dia, deDia(h));
    c = mix(c, tarde, 0.70 * ocaso(h));
    return mix(c, vec3(brillo(c)) * vec3(0.92, 0.98, 1.06), 0.7 * rainStrength);
}

// dir y sol van en los mismos ejes; alto es lo que mira hacia arriba dir.
vec3 cielo(vec3 dir, vec3 sol, float alto, float h) {
    float dia = deDia(h), tarde = ocaso(h), cerca = max(dot(dir, sol), 0.0), up = max(alto, 0.0);
    vec3 cenit = mix(vec3(0.004, 0.007, 0.022), vec3(0.055, 0.205, 0.70), dia), borde = mix(vec3(0.014, 0.024, 0.058), vec3(0.30, 0.56, 0.93), dia);
    cenit = mix(cenit, vec3(0.10, 0.13, 0.36), 0.55 * tarde);
    // Al ponerse el sol, el horizonte arde por su lado y se queda violeta por el otro.
    borde = mix(borde, mix(vec3(0.40, 0.25, 0.44), vec3(1.35, 0.52, 0.16), pow(0.5 + 0.5 * dot(dir, sol), 2.2)), 0.85 * tarde);
    vec3 c = mix(borde, cenit, 1.0 - exp(-4.2 * up));
    c += mix(vec3(1.0, 0.45, 0.15), vec3(1.0, 0.88, 0.68), dia) * (0.20 * pow(cerca, 10.0) + 0.55 * pow(cerca, 80.0)) * smoothstep(-0.12, 0.05, h);
    vec3 gris = vec3(brillo(borde)) * vec3(0.80, 0.86, 0.94) * 0.62;
    c = mix(c, gris, 0.88 * rainStrength);
    // Por debajo del horizonte se apaga despacio.
    return c * mix(1.0, 0.72, smoothstep(0.0, -0.5, alto));
}
