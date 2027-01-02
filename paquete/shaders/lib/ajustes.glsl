// Lo que se puede tocar desde el menu del paquete.
#define SOMBRAS
#define FILTRO 2 // [1 2 3]
#define REFLEJOS 2 // [0 1 2 3]
#define OCLUSION 2 // [0 1 2]
#define BRILLO 1.0 // [0.0 0.5 0.75 1.0 1.25 1.5 2.0]
#define COLOR 1.0 // [0.0 0.5 0.75 1.0 1.25 1.5 2.0]
#define LUZ 1.0 // [0.7 0.8 0.9 1.0 1.1 1.2 1.3]
#define OLAS 1.0 // [0.0 0.5 0.75 1.0 1.25 1.5 2.0]
#define CAUSTICAS
//#define MAR_CLARO
#define VIENTO
#define CHARCOS
#define BORDES
#define NEBLINA 1.0 // [0.0 0.5 1.0 1.5 2.0]

const int shadowMapResolution = 2048; // [1024 1536 2048 3072 4096]
const float shadowDistance = 112.0; // [64.0 80.0 96.0 112.0 144.0 192.0 256.0]
