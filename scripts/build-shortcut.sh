#!/usr/bin/env bash
set -euo pipefail

if [[ $# -lt 2 || $# -gt 3 ]]; then
    echo '用法: build-shortcut.sh 签名.pk8 证书.pem [输出.apk]' >&2
    exit 2
fi

repo=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
signing_key=$1
certificate=$2
output=${3:-"$repo/dist/arcfox-t1-amap-shortcut.apk"}
java_bin=${FOX_JAVA:-java}
ecj=${FOX_ECJ_JAR:-"$repo/tools/ecj.jar"}
apksig=${FOX_APKSIG_JAR:-"$repo/tools/apksig.jar"}
d8=${FOX_D8_JAR:-"$repo/tools/r8.jar"}
android_jar=${FOX_ANDROID_JAR:-"$repo/tools/android.jar"}
aapt2=${FOX_AAPT2:-"$repo/tools/aapt2"}
source="$repo/src/shortcut"

if [[ -e "$output" ]]; then
    echo '输出文件已存在，请指定另一个路径。' >&2
    exit 1
fi

scratch=$(mktemp -d "${TMPDIR:-/tmp}/arcfox-t1-shortcut.XXXXXX")
trap 'rm -rf -- "$scratch"' EXIT
mkdir -p "$scratch/host" "$scratch/android" "$scratch/dex" "$(dirname -- "$output")"

"$java_bin" -jar "$ecj" -8 -proc:none -classpath "$android_jar" -d "$scratch/android" "$source/"*.java
(cd "$scratch/android" && zip -q -r "$scratch/classes.jar" .)
"$java_bin" -cp "$d8" com.android.tools.r8.D8 --release --min-api 29 --lib "$android_jar" \
    --output "$scratch/dex" "$scratch/classes.jar"
"$aapt2" link -I "$android_jar" --manifest "$source/AndroidManifest.xml" -o "$scratch/unsigned.apk"
zip -q -j "$scratch/unsigned.apk" "$scratch/dex/classes.dex"

"$java_bin" -jar "$ecj" -17 -proc:none -classpath "$apksig" -d "$scratch/host" "$repo/src/map/SignMapApk.java"
expected_cert=$(openssl x509 -in "$certificate" -noout -fingerprint -sha256 | cut -d= -f2 | tr -d : | tr '[:upper:]' '[:lower:]')
"$java_bin" -cp "$scratch/host:$apksig" SignMapApk "$signing_key" "$certificate" "$scratch/unsigned.apk" "$scratch/signed.apk" "$expected_cert"
mv -- "$scratch/signed.apk" "$output"
printf '已生成 %s\n' "$output"
