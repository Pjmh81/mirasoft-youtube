# Motor de YouTube de MiraSoft IPTV

Cada 6 horas compila el último [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor), lo prueba contra YouTube y lo publica aquí si cambió. Las apps lo recogen solas.

No usa claves ni secretos. La app solo confía en esta dirección y comprueba la huella (SHA-256) de lo que baja. Por eso, quien pueda escribir en este repositorio puede cambiar el motor: no des acceso a nadie más.

Debe ser público, porque las apps no pueden leer de uno privado. No contiene datos personales.

## RClone con TeraBox

Cada 6 horas mira si hay una versión nueva de [RClone](https://github.com/rclone/rclone). Si la hay, la compila con el módulo TeraBox (de [x1arch/rclone](https://github.com/x1arch/rclone)) y la publica en la versión «rclone» de esta misma página. Hay versiones para Android (MiraSoft Box), para Windows y Debian (MiraSoft Drive) y para el Servidor ASP. Las apps la bajan solas, comprueban su huella y la prueban antes de usarla.

El módulo soporta varias cuentas de TeraBox a la vez y busca solo la dirección que le corresponde a cada una.
