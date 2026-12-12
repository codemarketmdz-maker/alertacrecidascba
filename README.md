# alertacrecidasCBA

## 1. Reemplazar los archivos del repositorio
Borrá del repositorio: `index.html` (el de la raíz), `background.js` y la carpeta `runners/` si existe.
Subí el contenido de esta carpeta (respetando las carpetas `www/`, `native/`, `assets/` y `.github/workflows/`).

## 2. Firma de la app (una sola vez)
La firma permite que cada versión nueva se instale **encima** de la anterior.
En tu computadora (necesitás Java instalado):

    keytool -genkeypair -v -keystore alertacrecidas.jks -alias alertacrecidas -keyalg RSA -keysize 2048 -validity 10000

Convertí el archivo a texto:
- Windows (PowerShell): `[Convert]::ToBase64String([IO.File]::ReadAllBytes("alertacrecidas.jks"))`
- Mac/Linux: `base64 -w0 alertacrecidas.jks`

En GitHub: Settings → Secrets and variables → Actions → New repository secret:
- `KEYSTORE_BASE64`: el texto largo de arriba
- `KEYSTORE_PASSWORD`: la contraseña que elegiste
- `KEY_ALIAS`: `alertacrecidas`
- `KEY_PASSWORD`: (opcional) si es distinta de la anterior

**Guardá `alertacrecidas.jks` y la contraseña en un lugar seguro.** Si se pierden, no se puede actualizar la app instalada.

## 3. Compilar y publicar
Cada push a `main` (o "Run workflow" en Actions) compila el APK, lo firma y lo publica en **Releases**.
El repositorio tiene que ser **público** para que la app pueda consultar si hay versión nueva.

## 4. Instalar y probar en el celular
1. Instalá el APK. Al abrir la app, aceptá el permiso de **notificaciones**.
2. Capas → Monitoreo permanente → "Permitir que funcione con el celular en reposo" → **Permitir**.
3. "Enviar notificación de prueba": tiene que llegar con sonido.
4. Deberías ver una notificación fija: verde "Todo en calma" o el aviso de alerta.
5. En Xiaomi, Samsung, Huawei u Oppo: Ajustes → Apps → alertacrecidasCBA → Batería → "Sin restricciones" / "Permitir actividad en segundo plano".
