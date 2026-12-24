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

## 3. Publicar
Ver `PLAYSTORE.md`.
