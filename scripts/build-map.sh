#!/usr/bin/env bash
set -euo pipefail

if [[ $# -lt 3 || $# -gt 4 ]]; then
    echo '用法: build-map.sh 原始.apk 签名.pk8 证书.pem [输出.apk]' >&2
    exit 2
fi

repo=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
base=$1
signing_key=$2
certificate=$3
output=${4:-"$repo/dist/arcfox-t1-amap.apk"}
java_bin=${FOX_JAVA:-java}
ecj=${FOX_ECJ_JAR:-"$repo/tools/ecj.jar"}
apksig=${FOX_APKSIG_JAR:-"$repo/tools/apksig.jar"}
dexlib=${FOX_DEXLIB2_JAR:-"$repo/tools/dexlib2.jar"}
guava=${FOX_GUAVA_JAR:-"$repo/tools/guava.jar"}
d8=${FOX_D8_JAR:-"$repo/tools/r8.jar"}
android_jar=${FOX_ANDROID_JAR:-"$repo/tools/android.jar"}
source="$repo/src/map"

if [[ -e "$output" ]]; then
    echo '输出文件已存在，请指定另一个路径。' >&2
    exit 1
fi

python3 - "$base" <<'PY'
import hashlib
import sys

expected = 'a6303e70f94e2642fe66090257694debbf936047e50b88950600d051c1bb6d4b'
with open(sys.argv[1], 'rb') as source:
    actual = hashlib.file_digest(source, 'sha256').hexdigest()
if actual != expected:
    raise SystemExit(f'底包 SHA-256 不一致，停止构建。实际值：{actual}')
PY

scratch=$(mktemp -d "${TMPDIR:-/tmp}/arcfox-t1-map.XXXXXX")
trap 'rm -rf -- "$scratch"' EXIT
mkdir -p "$scratch/host" "$scratch/android" "$scratch/dex" "$(dirname -- "$output")"

"$java_bin" -jar "$ecj" -17 -proc:none -classpath "$apksig:$dexlib:$guava" -d "$scratch/host" \
    "$source/FindNavAudioOffsets.java" "$source/InstallGuidanceBridge.java" "$source/SignMapApk.java"
"$java_bin" -cp "$scratch/host:$dexlib:$guava" FindNavAudioOffsets "$base" 12 > "$scratch/audio-offsets.txt"
python3 "$repo/scripts/patch_audio.py" "$base" "$scratch/audio-offsets.txt" "$scratch/classes21.dex"

patch_args=(--navigation-dex "$scratch/classes21.dex")
if [[ "${FOX_DISABLE_CLUSTER:-0}" != 1 ]]; then
    "$java_bin" -jar "$ecj" -8 -proc:none -classpath "$android_jar" -d "$scratch/android" "$source/ArcfoxGuidanceBridge.java"
    "$java_bin" -cp "$d8" com.android.tools.r8.D8 --release --min-api 29 --lib "$android_jar" \
        --output "$scratch/dex" "$scratch/android/local/arcfoxt1/navigation/ArcfoxGuidanceBridge.class"
    "$java_bin" -Xmx3g -cp "$scratch/host:$dexlib:$guava" InstallGuidanceBridge "$base" "$scratch/dex/classes.dex" "$scratch/classes22.dex"
    patch_args+=(--instrument-dex "$scratch/classes22.dex")
fi

python3 "$source/patch_manifest.py" "$base" "$scratch/unsigned.apk" "${patch_args[@]}"
"$java_bin" -cp "$scratch/host:$apksig" SignMapApk "$signing_key" "$certificate" "$scratch/unsigned.apk" "$scratch/signed.apk"
mv -- "$scratch/signed.apk" "$output"
printf '已生成 %s\n' "$output"
