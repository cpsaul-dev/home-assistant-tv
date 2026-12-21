@AGENTS.md

## Gestión de Secretos

Los secretos de este proyecto viven en Infisical y se inyectan como variables de entorno en tiempo de ejecución. Ni el código ni los agentes deben conocer sus valores. Estas reglas son obligatorias.

- **Prohibido** leer, imprimir, copiar o modificar archivos `.env` (y variantes `.env.*`), llaves privadas (`*.p12`, `*.jks`, `*.keystore`, `*.pem`, `*.key`) o certificados. Tampoco se muestran los valores de las variables inyectadas (`echo`, `env`, `printenv`, logs).
- Todo comando de desarrollo, test, build o migración se ejecuta envuelto con Infisical:
  `infisical run --env=dev -- <comando>`
  Ejemplos: `infisical run --env=dev -- ./gradlew :app:assembleRelease` (desde `runtime/`) e `infisical run --env=dev -- ./build-fixture.sh` (desde `runtime/shroot-probe/kirkwood/`).
- Si hace falta una variable de entorno nueva, documenta **solo su nombre** en `.env.example`, sin valor real, y avisa a Saúl para que la añada en Infisical.
- `.infisical.json` solo contiene el id del proyecto de Infisical y puede subirse a git.
