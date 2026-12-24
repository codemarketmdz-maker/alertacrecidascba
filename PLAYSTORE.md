# Publicar en Google Play

## 1. Compilar
Cargá los secretos de firma (ver README) y ejecutá Actions → "Compilar para Play Store". Subí el `.aab` a Play Console; el `.apk` es para probar en tu celular. Activá "Play App Signing".
Quien tenga instalado el APK anterior de GitHub debe desinstalarlo antes de instalar la versión de Play.

## 2. Cuenta
Cuenta de desarrollador (pago único de USD 25) y verificación de identidad. Si es personal y creada después de nov. 2023: prueba cerrada con 12 testers durante 14 días antes de pasar a producción.

## 3. Política de privacidad
Play exige una URL pública: en GitHub: Settings → Pages → Deploy from a branch → `main`, carpeta `/docs`. El enlace queda `https://USUARIO.github.io/REPOSITORIO/privacidad.html`.

## 4. Formularios de "Contenido de la app"
- Anuncios: No. Acceso a la app: sin restricciones. Público: 13 años o más.
- Apps de gobierno: No.
- Seguridad de los datos: la ubicación se procesa en el dispositivo; revisá las conexiones externas listadas en la política antes de declarar.
- Servicio en primer plano (specialUse), texto sugerido: "Monitorea cada 10 minutos la lluvia río arriba y los avisos del SMN, muestra el estado en una notificación fija y alerta del riesgo de crecida repentina. El usuario puede desactivarlo en la app. No puede diferirse porque el agua puede llegar en 30 minutos." Piden un video mostrando cómo se activa y la notificación.

## 5. Ficha
Título: alertacrecidasCBA
Descripción corta: Avisos de crecidas en ríos y playas de Córdoba. App independiente, no oficial.
Descripción completa:
alertacrecidasCBA te avisa cuando llueve en las sierras y un río puede crecer, aunque donde estés haya sol.
• Estado de 12 ríos y playas de Córdoba
• Notificaciones de alerta, con la app cerrada
• Mapa y pronóstico
App independiente y gratuita. No representa a ningún organismo del gobierno. Es un indicador de riesgo orientativo: ante peligro seguí a Defensa Civil.
Fuentes: https://www.smn.gob.ar/alertas · https://www.ina.gob.ar · https://open-meteo.com

Gráficos: `play/icono-512.png`, `play/grafico-1024x500.png` y al menos 2 capturas de pantalla del celular.

## 6. Pendiente de revisar
- Open-Meteo gratuito es solo para uso no comercial. Si CodeMarket usa la app para promocionarse, consultales o contratá un plan.
- Los servidores de mapas de OpenStreetMap tienen límites de uso; con muchos usuarios conviene otro proveedor.
