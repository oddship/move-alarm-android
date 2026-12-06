#!/usr/bin/env bash
set -euo pipefail

docs="${1:-docs}"
apk_root=https://github.com/oddship/move-alarm-android/releases/download
url=$(jq -ser --arg root "$apk_root" '
    [ .[][] | select(.draft == false) | .tag_name as $tag
      | select($tag | test("^v[0-9]+\\.[0-9]+(\\.[0-9]+)?$"))
      | .assets[]
      | select(.state == "uploaded" and .size > 0)
      | .name as $name
      | select($name == "Move-Alarm-\($tag).apk" or $name == "Move-Alarm-\($tag)-debug.apk")
      | select(.browser_download_url == "\($root)/\($tag)/\($name)")
      | {url: .browser_download_url,
         version: ($tag | ltrimstr("v") | split(".") | map(tonumber) | . + [0] | .[:3]),
         signed: ($name | endswith("-debug.apk") | not)}
    ] | sort_by(.version, .signed) | last | .url
')

for file in "$docs/config.toml" "$docs/index.md"; do
    sed -i -E "s#https://github[.]com/oddship/move-alarm-android/releases/download/v[0-9.]+/Move-Alarm-v[0-9.]+(-debug)?[.]apk#$url#g" "$file"
    grep -Fq -- "$url" "$file"
done
printf 'Docs APK link: %s\n' "$url"
