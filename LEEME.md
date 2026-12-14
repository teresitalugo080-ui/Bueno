# Control BT

## Cómo funciona
1. `assets/index.html` es la web: dibuja los botones y junta su estado en 7 bytes.
2. `MainActivity.kt` es el puente: la web llama a `window.Android.send(...)`.
3. `HidGamepad.kt` registra el celular como control Bluetooth (HID) y envía los bytes.

El otro celular lee el "descriptor HID" al emparejarse, por eso entiende que es un control
y no necesita instalar nada.

| Byte | Contenido |
|------|-----------|
| 0-1  | 16 botones (1 bit cada uno) |
| 2    | Cruceta: 0 arriba, 2 derecha, 4 abajo, 6 izquierda, 8 suelta |
| 3-4  | Joystick izquierdo X, Y |
| 5-6  | Joystick derecho X, Y |

## Crear el APK
- **GitHub:** sube todo el contenido de esta carpeta a un repositorio (incluida `.github`).
  En la pestaña Actions, abre "Crear APK" y descarga `ControlBT-apk`.
- **Android Studio:** abre la carpeta y usa Build > Build APK(s).

## Conectar
1. Instala el APK en el celular que será el control (Android 9+) y acepta los permisos.
2. Espera el mensaje "Listo" y toca **Hacerme visible**.
3. En el otro celular: Ajustes > Bluetooth, y empareja con el primero.
4. Si no se conecta solo, toca **Conectar** y elige el otro celular.

Si ya estaban emparejados antes de abrir la app, olvida el dispositivo en ambos y empareja de nuevo.
Mantén la app abierta mientras juegas.
