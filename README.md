# PermaSafio4 Title Screen (Fabric 1.21.1, cliente)

Reemplaza la pantalla de título por una réplica de la de DEDsafio4 con el logo "PermaSafio4".
No requiere Fabric API (solo Fabric Loader).

## Compilar
1. JDK 21 y Gradle 8.10+ (o copia `gradlew` + carpeta `gradle/` de un proyecto Fabric 1.21.1 / el generador de fabricmc.net/develop).
2. `gradle build`  (o `./gradlew build`)
3. El .jar queda en `build/libs/permatitle-1.0.0.jar` (NO el `-sources`) -> carpeta `mods/`.
Si falla por versiones, usa las que da https://fabricmc.net/develop para 1.21.1 (plugin fabric-loom y loader_version).

## Personalizar
- Fondo: `src/main/resources/assets/permatitle/textures/gui/title/background.png` (1920x1080).
- Logo: `.../title/logo.png` (PNG con transparencia; si cambias el tamaño ajusta LOGO_W y LOGO_H en PermaTitleScreen.java).
- JUGAR conecta directo a `permasafio4.holy.gg` (constantes `SERVER_NAME` / `SERVER_IP` en PermaTitleScreen.java).
- Cada PNG tiene un .mcmeta con blur=true para que se escale suave (sin dientes de sierra); no lo borres.
- Botones: `btn_play.png`, `btn_options.png`, `btn_exit.png` (+ `_hover`), 560x96.
- Fondo: `background.png` (1919x980, tu captura sin logo ni botones). Si lo cambias de tamaño ajusta BG_W y BG_H.

## Si falla la compilación en GitHub
En `PermaTitleScreen.connectToServer()`:
- Si dice que `startConnecting` no acepta 6 argumentos, quita el último `, null`.
- Si dice que `ServerData.Type` no existe, cambia `ServerData.Type.OTHER` por `false`.

## Integrar en tu mod Fabric existente
Copia PermaTitleScreen.java y mixin/MinecraftMixin.java (ajusta package y MODID), la carpeta assets/permatitle/,
y registra el mixin en tu fabric.mod.json / .mixins.json (entrada "client": ["MinecraftMixin"]).
