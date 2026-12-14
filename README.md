# Foro Usuarios

Microservicio REST para registro, autenticación y gestión de cuentas de un foro. Aplicación Spring Boot independiente con puerto predeterminado **8081**.

## Funcionamiento

El servicio permite registrar cuentas, iniciar sesión, consultar la identidad autenticada y gestionar cuentas y roles. Cada usuario gestiona su cuenta; un administrador también puede listar y gestionar otras cuentas y cambiar roles. La eliminación desactiva la cuenta y bloquea su autenticación. Las rutas protegidas sin token devuelven 401, incluida `/`.

Esta aplicación tiene su propio repositorio Git y se compila por separado. La integración con `foro-contenido` se realiza exclusivamente mediante HTTP a través de `/api/auth/me`. No requiere código fuente, JAR, tablas ni configuración de otro proyecto para compilarse o iniciarse.

## Requisitos

- JDK 17; `JAVA_HOME` apunta a su instalación.
- Maven Wrapper incluido: descarga Maven 3.9.14 en su primer uso. Se requiere acceso a Maven Central si las herramientas o dependencias no están en la caché del equipo.
- Spring Boot 3.5.16. Las versiones transitivas se administran mediante sus BOM, incluido Oracle JDBC.

Ejecutar los comandos desde la raíz de este repositorio. PowerShell:

```powershell
java -version
.\mvnw.cmd -version
.\mvnw.cmd clean verify
```

En Linux o macOS usar `sh ./mvnw clean verify`, con JDK 17 disponible.

## Ejecución local

Antes de iniciar, definir `JWT_SECRET_BASE64` con una clave aleatoria de al menos 32 bytes codificada en Base64. Es obligatoria para todos los perfiles de ejecución y no tiene valor predeterminado. Para generar una clave en esta terminal sin mostrarla:

```powershell
$taskJwtKey = New-Object byte[] 32
$taskRng = [Security.Cryptography.RandomNumberGenerator]::Create()
$taskRng.GetBytes($taskJwtKey)
$env:JWT_SECRET_BASE64 = [Convert]::ToBase64String($taskJwtKey)
$taskRng.Dispose()
```

Mantener la misma clave entre reinicios si se desea conservar la validez de los tokens todavía vigentes. Cambiarla invalida los tokens anteriores. Para las pruebas Maven se utiliza exclusivamente una clave de fixture bajo `src/test/resources`, que no se incluye en el JAR.

```powershell
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=local'
```

El perfil `local` usa H2 en memoria en modo Oracle. Hibernate crea y elimina el esquema local; los datos se pierden al detener la aplicación. La consola H2 está deshabilitada. Para conservar los datos entre reinicios, usar el perfil `oracle`.

El perfil predeterminado es `local`. Si el entorno ya define `SPRING_PROFILES_ACTIVE`, ese valor prevalece; usar el perfil explícito mostrado para evitar confusiones. No activar `local` y `oracle` simultáneamente.

Después de `clean verify`, iniciar el JAR desde una terminal con `JWT_SECRET_BASE64` definida:

```powershell
java -jar target/foro-usuarios-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
```

El puerto es configurable con `PORT` o `--server.port=8083`. Para un puerto libre asignado automáticamente, usar `--server.port=0` y consultar la línea `Tomcat started on port ...` del registro de arranque.

## Perfil Oracle

Configurar por entorno `ORACLE_URL`, `ORACLE_USERNAME`, `ORACLE_PASSWORD` y `JWT_SECRET_BASE64`. El usuario debe pertenecer al esquema propio de usuarios; esta aplicación no consulta tablas de contenido. La URL puede incluir la ruta externa del Wallet mediante `TNS_ADMIN` según la configuración de la instancia.

```powershell
$env:ORACLE_URL = 'jdbc:oracle:thin:@SERVICIO?TNS_ADMIN=C:/Oracle/Wallet_Foro'
$env:ORACLE_USERNAME = 'FORO_USUARIOS'
$taskCredential = Get-Credential -UserName $env:ORACLE_USERNAME -Message 'Credenciales del esquema de usuarios'
$env:ORACLE_PASSWORD = $taskCredential.GetNetworkCredential().Password
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=oracle'
# Al detener la aplicación:
Remove-Item Env:ORACLE_PASSWORD
```

Los valores de servicio, ruta y usuario del ejemplo son marcadores y deben ajustarse. Las variables no tienen credenciales predeterminadas. Spring Boot no carga `.env` automáticamente.

Antes de iniciar con Oracle, crear USUARIOS mediante [database/01_estructura.sql](database/01_estructura.sql) y aplicar la migración aditiva [database/04_recuperacion.sql](database/04_recuperacion.sql) como propietario del esquema. No volver a crear tablas existentes; el helper de recuperación verifica la estructura. Oracle usa `ddl-auto=validate` y no ejecuta SQL automáticamente.

## Registro de usuarios

POST `http://localhost:8081/api/auth/registro`, con Content-Type `application/json`:

```json
{
  "nombre": "Ana Pérez",
  "correo": "ana@example.test",
  "password": "ClaveSoloEjemplo123!"
}
```

Contraseña ilustrativa para pruebas locales. Respuesta: 201, cabecera Location `/api/usuarios/{id}` y JSON con id, nombre, correo y rol. El ID es generado por la base y el rol es siempre USUARIO al registrarse. La cuenta se consulta mediante GET `/api/usuarios/{id}` con su token o el de un administrador; `/api/auth/me` consulta la identidad del token presentado.

Reglas de entrada:

- Nombre obligatorio, hasta 100 caracteres; se quitan espacios exteriores.
- Correo obligatorio y válido, hasta 254 caracteres; se quitan espacios exteriores y se convierte a minúsculas antes de validar y guardar. La unicidad se exige también mediante una restricción de base de datos para cubrir solicitudes simultáneas.
- Contraseña obligatoria, entre 8 y 64 unidades UTF16, máximo 72 bytes UTF8; mayúscula, minúscula, número y símbolo, sin espacios. No se recorta ni normaliza; las tildes y emojis pueden ocupar más de un byte. BCrypt genera un hash con salt diferente por cuenta. Las mismas reglas se aplican a cambio de contraseña; login admite claves históricas.
- Solo se aceptan nombre, correo y password como cadenas de texto. Campos desconocidos como rol, id, activo o passwordHash producen 400.

Un correo repetido produce 409. JSON malformado, tipos incorrectos y validaciones incumplidas producen 400. Los errores usan `application/problem+json`, con status, title y detail; los de validación incluyen errors por campo. No se devuelven la contraseña ni su hash.

Ejemplo PowerShell con el servidor iniciado:

```powershell
$taskBody = @{ nombre = 'Ana Pérez'; correo = 'ana@example.test'; password = 'ClaveSoloEjemplo123!' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri 'http://localhost:8081/api/auth/registro' `
    -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($taskBody))
```

## Inicio de sesión e identidad

POST `http://localhost:8081/api/auth/login`, con correo y password como cadenas JSON. Responde 200 con accessToken, tokenType `Bearer`, expiresIn `900` y usuario (id, nombre, correo y rol).

```powershell
$taskLoginBody = @{ correo = 'ana@example.test'; password = 'ClaveSoloEjemplo123!' } | ConvertTo-Json
$taskLogin = Invoke-RestMethod -Method Post -Uri 'http://localhost:8081/api/auth/login' `
    -ContentType 'application/json' -Body $taskLoginBody
Invoke-RestMethod -Uri 'http://localhost:8081/api/auth/me' `
    -Headers @{ Authorization = "Bearer $($taskLogin.accessToken)" }
```

El correo se normaliza como en el registro; la contraseña se compara exactamente. Cuenta inexistente, inactiva o contraseña incorrecta devuelven el mismo error 401. Los datos de entrada inválidos producen 400.

POST registro, login, recuperacion y restablecer son públicos e ignoran un Bearer obsoleto. Las demás rutas requieren `Authorization: Bearer <token>`. La API no usa sesiones, cookies de autenticación, formulario de login ni HTTP Basic. Los errores de autenticación usan ProblemDetail y `WWW-Authenticate: Bearer`.

El JWT utiliza HS256, issuer `foro-usuarios`, audiencia `foro-api`, sujeto igual al ID de usuario y vigencia de 900 segundos, con tolerancia temporal de 30 segundos. Firma inválida, vencimiento, ausencia de claims obligatorios o identificador inválido producen 401.

Cada petición autenticada consulta la cuenta en la base. Una cuenta inactiva o eliminada deja de autorizar con sus tokens anteriores; un cambio de rol se refleja en la siguiente petición. `/api/auth/me` devuelve solo id, nombre, correo y rol. No hay refresh token. El JWT incluye una marca HMAC-SHA256 derivada del hash vigente, con separación de dominio: cambiar contraseña revoca todos los tokens anteriores sin exponer hash o clave. Los tokens previos a esta versión, sin marca, requieren un nuevo login.

## Cambio personal de contraseña

PUT /api/auth/password requiere Bearer y JSON con passwordActual/passwordNuevo. Verifica la clave actual bajo bloqueo y guarda un nuevo hash BCrypt. Responde 204 sin cuerpo y exige iniciar sesión de nuevo. Clave actual incorrecta o nueva igual a vigente devuelve 400 con errors.passwordActual/passwordNuevo, sin revocar la sesión válida. Campos desconocidos/tipos incorrectos o nueva clave que incumpla reglas producen 400. Nunca acepta un ID o rol en esta operación.

La suite actual tiene 119 pruebas aprobadas, incluida recuperación por enlace. La comprobación con Oracle acredita además persistencia del cambio de clave y consumo único del enlace tras reinicios. La [guía de la candidata de Semana 8](https://github.com/felsalasc/foro-frontend/blob/semana8-2026-12-13-rc1/docs/semana8/README.md) reúne los componentes y el alcance de la evidencia.

## Recuperación por enlace

POST /api/auth/recuperacion {correo} devuelve 202 sin cuerpo: confirma admisión a cola, sin revelar existencia ni prometer entrega terminada. El trabajo genera un token aleatorio de 32 bytes con vencimiento 15 minutos, guarda solo SHA256 en RECUPERACIONES_PASSWORD y entrega un mensaje privado local. Un enlace por cuenta cada 60 segundos;10 solicitudes por IP real/minuto y executor 2 hilos/cola 32.429 limita solicitudes;503 indica indisponibilidad conocida antes de admitir. Fallos posteriores registran mensaje sin datos y revierten DB.

POST /api/auth/restablecer {token,passwordNuevo} devuelve 204 al consumirlo atómicamente con la nueva clave. Vencido/usado/alterado/cuenta incompatible produce 400 genérico; nueva clave inválida produce 400 por campo sin consumir el enlace. Cambio de correo/clave o baja invalida la fila en su transacción. Se conserva el bloqueo usuario->recuperación, lectura refrescada, consumo único y revocación JWT.

Para la demostración local, configurar APP_RECOVERY_OUTBOX con un directorio privado, APP_RECOVERY_FRONTEND_URL=http://127.0.0.1:4200 y SERVER_ADDRESS=127.0.0.1 antes de iniciar. El adaptador de archivos exige loopback/origen fijo, ACL propietario y ningún endpoint de lectura. Sin configuración devuelve 503. El propietario lee su mensaje local para abrir el enlace. Este canal no es SMTP por Internet; la futura publicación requiere una entrega para usuarios remotos. La documentación EXAMEN conserva el resultado detallado para el paquete de la asignatura.

## Gestión de cuentas y roles

Todas estas rutas requieren token. Las respuestas de cuenta incluyen solo id, nombre, correo y rol.

| Operación | Permiso | Resultado |
|---|---|---|
| GET /api/usuarios | Administrador | 200, lista de cuentas activas ordenada por ID |
| GET /api/usuarios/{id} | Propietario o administrador | 200, cuenta activa |
| PUT /api/usuarios/{id} | Propietario o administrador | 200, cuenta actualizada |
| DELETE /api/usuarios/{id} | Propietario o administrador | 204 sin cuerpo, cuenta desactivada |
| PUT /api/usuarios/{id}/rol | Administrador | 200, rol actualizado |

PUT de cuenta requiere nombre y correo; password solo admite ausencia o null y conserva el hash. Cualquier valor no nulo produce 400: el cambio se realiza exclusivamente por /api/auth/password verificando la clave actual, también para un administrador. No se aceptan rol, activo o id en la edición general. Los correos se normalizan y su unicidad se conserva al editar.

Ejemplo de cambio de rol: `{"rol":"ADMINISTRADOR"}` o `{"rol":"USUARIO"}`. Los valores numéricos, desconocidos o nulos producen 400. Una petición sin permiso devuelve 403; una cuenta inexistente o inactiva, 404; un correo duplicado o intento de quitar el último administrador activo, 409.

No se permite desactivar al último administrador activo ni cambiarlo a USUARIO. Las operaciones que pueden quitar ese privilegio bloquean primero las filas de administradores activos en orden de ID y hacen el recuento después; la actualización del destino también usa bloqueo y lectura actualizada.

DELETE conserva la fila con ACTIVO=0 para preservar la autoría histórica del foro. La cuenta deja de aparecer en el listado ordinario, no se consulta por ID y sus tokens reciben 401. Su correo permanece reservado: no se permite registrar otra cuenta con el mismo correo.

## Crear el primer administrador

El registro público siempre crea USUARIO. Para crear el primer administrador, habilitar explícitamente el inicializador en el servidor, con JWT_SECRET_BASE64 ya definida:

```powershell
$env:BOOTSTRAP_ADMIN_ENABLED = 'true'
$env:BOOTSTRAP_ADMIN_NOMBRE = 'Administrador'
$env:BOOTSTRAP_ADMIN_CORREO = 'admin@example.test'
$taskAdminCredential = Get-Credential -UserName $env:BOOTSTRAP_ADMIN_CORREO -Message 'Contraseña del primer administrador'
$env:BOOTSTRAP_ADMIN_PASSWORD = $taskAdminCredential.GetNetworkCredential().Password
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=local'
# Después de detener el servidor:
Remove-Item Env:BOOTSTRAP_ADMIN_PASSWORD
Remove-Item Env:BOOTSTRAP_ADMIN_ENABLED
```

Para Oracle usar su perfil y las variables de conexión correspondientes. El inicializador está deshabilitado por defecto y requiere nombre, correo y contraseña válidos al habilitarlo. Si ya existe un administrador activo, no crea otro ni modifica contraseñas; si no hay administradores y el correo pertenece a una cuenta existente, se detiene sin promoverla. Las credenciales no se imprimen.

Ejecutar la inicialización con una instancia a la vez: los arranques simultáneos con el mismo correo pueden competir por la restricción de unicidad y uno fallar. En Oracle basta inicializar una vez porque los datos persisten. En H2 se pierde la base al detenerla, de modo que hay que inicializar de nuevo en cada arranque donde se necesite un administrador.

## Pruebas

```powershell
.\mvnw.cmd test
.\mvnw.cmd clean verify
```

Las pruebas cubren registro, autenticación JWT, validación JSON, permisos, gestión de cuentas y roles, baja lógica, inicialización del administrador y protección del último administrador ante operaciones concurrentes.

Las pruebas de integración utilizan H2 y los perfiles `local` y `test`; no necesitan Oracle ni el servicio de contenido. La clave JWT de pruebas está en los recursos de test y no se incluye en el JAR. No utilizarla como clave de ejecución.

Los informes se generan en `target/surefire-reports/`. `clean verify` genera el JAR ejecutable en `target/`.

## Base de datos y archivos locales

- [Estructura Oracle](database/01_estructura.sql): crea la tabla USUARIOS y sus restricciones.
- [Consultas de verificación](database/03_verificacion.sql): permite revisar los datos y la estructura sin consultar hashes de contraseñas.

El repositorio excluye compilados, cachés, variables de entorno, credenciales, Wallet y certificados. Mantener estos archivos fuera del control de versiones.
