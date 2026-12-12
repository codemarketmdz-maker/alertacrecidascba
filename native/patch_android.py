"""Se ejecuta en GitHub Actions después de `npx cap add android`.
Copia el código nativo, agrega permisos/servicio al manifiesto, fija la versión y configura la firma."""
import os, re, shutil, pathlib

app = pathlib.Path("android/app")
src = app / "src/main"
pkg = src / "java/ar/alertacrecidascba/app"
pkg.mkdir(parents=True, exist_ok=True)
for f in ["MainActivity.java", "MonitorPlugin.java", "MonitorService.java", "BootReceiver.java"]:
    shutil.copy(f"native/{f}", pkg / f)
(src / "res/drawable").mkdir(parents=True, exist_ok=True)
shutil.copy("native/ic_stat.xml", src / "res/drawable/ic_stat.xml")

# ---- AndroidManifest.xml ----
man = src / "AndroidManifest.xml"
t = man.read_text(encoding="utf-8")
perms = [
    "android.permission.INTERNET",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
    "android.permission.RECEIVE_BOOT_COMPLETED",
    "android.permission.WAKE_LOCK",
    "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
]
add = "".join(f'    <uses-permission android:name="{p}" />\n' for p in perms if p not in t)
t = t.replace("<application", add + "    <application", 1)
componentes = """
        <service
            android:name=".MonitorService"
            android:exported="false"
            android:foregroundServiceType="specialUse">
            <property
                android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="Monitoreo preventivo de crecidas de rios y alertas de tormenta" />
        </service>
        <receiver android:name=".BootReceiver" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.BOOT_COMPLETED" />
                <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
            </intent-filter>
        </receiver>
"""
if ".MonitorService" not in t:
    t = t.replace("</application>", componentes + "    </application>", 1)
man.write_text(t, encoding="utf-8")

# ---- build.gradle: versión y firma ----
g = app / "build.gradle"
s = g.read_text(encoding="utf-8")
s = re.sub(r"versionCode\s+\d+", "versionCode " + os.environ.get("VERSION_CODE", "1"), s, count=1)
s = re.sub(r'versionName\s+"[^"]*"', 'versionName "' + os.environ.get("VERSION_NAME", "1.0") + '"', s, count=1)
if os.environ.get("KEYSTORE_PATH") and "signingConfigs" not in s:
    firma = """    signingConfigs {
        release {
            storeFile file(System.getenv("KEYSTORE_PATH"))
            storePassword System.getenv("KEYSTORE_PASSWORD")
            keyAlias System.getenv("KEY_ALIAS")
            keyPassword System.getenv("KEY_PASSWORD") ?: System.getenv("KEYSTORE_PASSWORD")
        }
    }
"""
    s = re.sub(r"(\n\s*)buildTypes\s*\{", "\n" + firma + r"\1buildTypes {", s, count=1)
    s = re.sub(r"(buildTypes\s*\{\s*release\s*\{)", r"\1\n            signingConfig signingConfigs.release", s, count=1)
g.write_text(s, encoding="utf-8")
print("Parche nativo aplicado")
