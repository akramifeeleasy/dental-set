#!/usr/bin/env bash
# ساخت APK «دنتال ست» بدون Gradle: aapt2 + javac + d8 + apksigner
# استفاده: bash android/build.sh
#
# ابزارها بیرون از پروژه نگه داشته می‌شوند. مسیرها با متغیر محیطی قابل تغییرند:
#   DSB_JDK = پوشهٔ JDK 17
#   DSB_BT  = پوشهٔ Android build-tools (مثلاً .../build-tools/34.0.0)
#   DSB_AJ  = مسیر android.jar از platform 34
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

export JAVA_HOME="${DSB_JDK:-/tmp/dsb/jdk/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="${DSB_BT:-/tmp/dsb/sdk/build-tools/android-14}"
AJ="${DSB_AJ:-/tmp/dsb/sdk/platforms/android-34/android.jar}"
APP="$ROOT/android/app"
APK_DIR="$ROOT/releases"
OUT="$APK_DIR/dentalset-1.02.apk"

mkdir -p "$APK_DIR"
cd "$APP"
rm -rf build
mkdir -p build/gen build/classes build/dex build/assets/fonts

# ۱) صفحهٔ وب داخل اپ (همان فایل نسخهٔ وب)
# - فونت از CDN به فونت داخلی برنامه تغییر می‌کند تا بدون اینترنت هم درست نمایش داده شود.
# - کلید فعال‌سازی از فایل HTML حذف می‌شود؛ بررسی کد فقط در کد نیتیو انجام می‌شود.
SRC="$ROOT/files/index.html"
DST="build/assets/index.html"
sed -e 's|https://cdn.jsdelivr.net/gh/rastikerdar/vazirmatn@v33.003/Vazirmatn-font-face.css|fonts/vazirmatn.css|g' \
    -e 's|const ACTIVATION_SECRET = "[^"]*";|const ACTIVATION_SECRET = "";|g' \
    "$SRC" > "$DST"
grep -q 'fonts/vazirmatn.css' "$DST"
grep -q 'const ACTIVATION_SECRET = "";' "$DST"

# فونت‌ها (Vazirmatn) داخل assets
FONT_SRC="${DSB_FONTS:-/tmp/dsb/fonts}"
if [ ! -d "$FONT_SRC" ]; then
  mkdir -p "$FONT_SRC"
  for w in Regular Medium SemiBold Bold ExtraBold; do
    curl -sL -o "$FONT_SRC/Vazirmatn-$w.woff2" \
      "https://cdn.jsdelivr.net/gh/rastikerdar/vazirmatn@v33.003/fonts/webfonts/Vazirmatn-$w.woff2"
  done
fi
cp "$FONT_SRC"/Vazirmatn-*.woff2 build/assets/fonts/
cat > build/assets/fonts/vazirmatn.css <<'CSS'
@font-face{font-family:Vazirmatn;src:url('Vazirmatn-Regular.woff2') format('woff2');font-weight:400;font-style:normal;font-display:swap}
@font-face{font-family:Vazirmatn;src:url('Vazirmatn-Medium.woff2') format('woff2');font-weight:500;font-style:normal;font-display:swap}
@font-face{font-family:Vazirmatn;src:url('Vazirmatn-SemiBold.woff2') format('woff2');font-weight:600;font-style:normal;font-display:swap}
@font-face{font-family:Vazirmatn;src:url('Vazirmatn-Bold.woff2') format('woff2');font-weight:700;font-style:normal;font-display:swap}
@font-face{font-family:Vazirmatn;src:url('Vazirmatn-ExtraBold.woff2') format('woff2');font-weight:800;font-style:normal;font-display:swap}
CSS

# ۲) منابع و مانیفست (assets از build/assets خوانده می‌شود)
"$BT/aapt2" compile --dir src/main/res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$AJ" \
  --manifest AndroidManifest.xml -A build/assets \
  build/res.zip --java build/gen --auto-add-overlay

# ۳) کد جاوا
find src/main/java build/gen -name '*.java' > build/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJ" -d build/classes @build/sources.txt

# ۴) dex
(cd build/classes && jar cf ../classes.jar .)
"$BT/d8" --lib "$AJ" --min-api 23 --output build/dex build/classes.jar 2>/dev/null || \
  java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --lib "$AJ" --min-api 23 --output build/dex build/classes.jar

# ۵) بسته‌بندی
cp build/base.apk build/unsigned.apk
(cd build/dex && jar uf ../unsigned.apk classes.dex)
# ویندوز مسیر برخی assetها را با «\» می‌نویسد؛ برای اندروید باید «/» باشد
java "$ROOT/android/tools/FixZip.java" build/unsigned.apk build/unsigned-fixed.apk
"$BT/zipalign" -f 4 build/unsigned-fixed.apk build/aligned.apk

# ۶) امضا — کلید امضا بیرون از build/ نگه داشته می‌شود تا با هر ساخت عوض نشود
KEYSTORE="$APP/keystore/dentalset.keystore"
mkdir -p "$APP/keystore"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias dentalset -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Dental Set, O=Dental Set, L=Tehran, C=IR"
fi
SIGNER="$BT/apksigner"
[ -x "$SIGNER" ] || SIGNER="java -jar $BT/lib/apksigner.jar"
$SIGNER sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --v4-signing-enabled false \
  --min-sdk-version 23 --max-sdk-version 34 --out "$OUT" build/aligned.apk

$SIGNER verify "$OUT"
echo "OK -> $OUT"
ls -la "$OUT"
