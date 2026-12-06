#!/usr/bin/env bash
set -euo pipefail

docs="${1:-docs}"
apk_root=https://github.com/oddship/move-alarm-android/releases/download
assets=$(jq -ser --arg root "$apk_root" '
    [ .[][] | select(.draft == false) | .tag_name as $tag
      | select($tag | test("^v[0-9]+\\.[0-9]+(\\.[0-9]+)?$"))
      | .assets[]
      | select(.state == "uploaded" and .size > 0)
      | .name as $name
      | select(.browser_download_url == "\($root)/\($tag)/\($name)")
      | (if $name == "Move-Alarm-\($tag).apk" then "universal"
         elif $name == "Move-Alarm-\($tag)-debug.apk" then "debug"
         elif $name == "Move-Alarm-\($tag)-arm64-v8a.apk" then "arm64"
         else empty end) as $kind
      | {url: .browser_download_url, tag: $tag, kind: $kind,
         version: ($tag | ltrimstr("v") | split(".") | map(tonumber) | . + [0] | .[:3])}
    ] as $assets
    | ($assets | map(select(.kind != "arm64")) | sort_by(.version, .kind == "universal") | last) as $base
    | if $base == null then error("No universal APK found") else
        $base.url,
        (if $base.kind == "universal" then
           ($assets | map(select(.kind == "arm64" and .tag == $base.tag)) | first | .url // "")
         else "" end)
      end
')
url=$(sed -n '1p' <<< "$assets")
arm64=$(sed -n '2p' <<< "$assets")

for file in "$docs/config.toml" "$docs/index.md"; do
    sed -i -E "s#https://github[.]com/oddship/move-alarm-android/releases/download/v[0-9.]+/Move-Alarm-v[0-9.]+(-debug)?[.]apk#$url#g" "$file"
    grep -Fq -- "$url" "$file"
done
sed -i -E '/data-apk-options/ s/data-apk-options( hidden)?/data-apk-options hidden/' "$docs/index.md"
if [[ -n "$arm64" ]]; then
    sed -i -E "/data-apk-arm64 /s#https://github[.]com/oddship/move-alarm-android/releases/download/v[0-9.]+/Move-Alarm-v[0-9.]+-arm64-v8a[.]apk#$arm64#; /data-apk-options/ s/ hidden//" "$docs/index.md"
    grep -Fq -- "$arm64" "$docs/index.md"
fi
printf 'Docs APK link: %s\n' "$url"
