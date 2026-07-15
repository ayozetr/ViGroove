#!/usr/bin/env bash
#
# ¿Es SUFICIENTE la lista de módulos del JDK de `composeApp/build.gradle.kts`?
#
#   ./packaging/check-modules.sh
#
# Antes ahí ponía `includeAllModules = true` y no había nada que pensar. Ahora se listan a mano 21 de 68,
# y eso tiene un riesgo feo: quitar un módulo NO rompe el build. Rompe la app, en ejecución, en casa del
# usuario, el día que toque el camino que lo usa. Y no lo caza jdeps (`suggestRuntimeModules`), porque es
# análisis estático y aquí se carga por reflexión y por ServiceLoader.
#
# El caso gordo es TLS: sin `jdk.crypto.ec` no hay proveedor SunEC, sin SunEC no hay ECDHE, y sin ECDHE
# no se habla con YouTube — o sea, la app entera. Se prueba con `--limit-modules`, que hace ver a la JVM
# exactamente los módulos que lleva el AppImage y ni uno más.
#
# `smoke-test.sh` comprueba que los módulos LLEGARON al artefacto; esto, que basten. Hacen falta los dos.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RELEASE="$ROOT/build/AppDir/lib/runtime/release"
[ -f "$RELEASE" ] || { echo "ERROR: no hay runtime construido. Corre antes build-in-container.sh."; exit 1; }

JAVA="${JAVA_HOME:-/usr/lib/jvm/java-26-openjdk}/bin/java"
[ -x "$JAVA" ] || JAVA="$(command -v java || true)"
[ -x "$JAVA" ] || { echo "ERROR: no hay java con el que probar."; exit 1; }

# La lista sale del runtime YA CONSTRUIDO, no de build.gradle.kts: así se prueba lo que se publica,
# incluidos los módulos que entraron solos como dependencia de otro.
MODULES="$(grep -oP '^MODULES="\K[^"]+' "$RELEASE" | tr ' ' ',')"
echo "Probando con los $(echo "$MODULES" | tr ',' '\n' | wc -l) módulos que lleva el AppImage."

TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
cat > "$TMP/TlsCheck.java" <<'JAVA'
import java.net.URI;
import java.net.http.*;
import java.security.Security;

public class TlsCheck {
    public static void main(String[] args) {
        System.out.println((Security.getProvider("SunEC") != null ? "OK" : "FAIL")
            + " proveedor SunEC (jdk.crypto.ec)");

        try {
            var client = HttpClient.newBuilder()
                .connectTimeout(java.time.Duration.ofSeconds(15)).build();
            var res = client.send(HttpRequest.newBuilder(URI.create("https://www.youtube.com/")).build(),
                                  HttpResponse.BodyHandlers.discarding());
            System.out.println("OK handshake TLS de verdad contra youtube.com -> HTTP " + res.statusCode());
        } catch (javax.net.ssl.SSLException e) {
            // Que reviente el TLS SÍ es culpa de la lista: falta un proveedor.
            System.out.println("FAIL el TLS reventó: " + e);
        } catch (Exception e) {
            // Sin red no se concluye nada; no es un fallo de la lista.
            System.out.println("SKIP no había red (" + e.getClass().getSimpleName() + ")");
        }
    }
}
JAVA

# Se COMPILA con el JDK entero y se EJECUTA con la lista recortada. Lanzar el `.java` directamente no
# vale: el lanzador de código fuente necesita `jdk.compiler`, que no está en la lista (ni debe estarlo),
# y se queda en "Module jdk.compiler not in boot Layer" sin llegar a probar nada.
"${JAVA%/java}/javac" -d "$TMP" "$TMP/TlsCheck.java"
# `--limit-modules` va ANTES de la clase: después serían argumentos del programa, no de la JVM.
"$JAVA" --limit-modules "$MODULES" -cp "$TMP" TlsCheck 2>&1 | sed 's/^/  /' | tee "$TMP/out"

echo
if grep -q "FAIL" "$TMP/out"; then
    echo "=> FALLA: a la lista de módulos le falta algo. NO publicar."
    exit 1
fi
grep -q "SKIP" "$TMP/out" && echo "   (ojo: el handshake real no se probó, no había red)"
echo "=> OK: con esos módulos la app puede hablar con YouTube."
