#!/usr/bin/env bash
set -euo pipefail

docs="${1:-docs}"
mode="${2:-}"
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
      | {url: .browser_download_url, tag: $tag, kind: $kind, digest: (.digest // ""),
         version: ($tag | ltrimstr("v") | split(".") | map(tonumber) | . + [0] | .[:3])}
    ] as $assets
    | ($assets | map(select(.kind != "arm64")) | sort_by(.version, .kind == "universal") | last) as $base
    | if $base == null then error("No universal APK found") else
        ($base | [.url, .digest] | @tsv),
        (if $base.kind == "universal" then
           ($assets | map(select(.kind == "arm64" and .tag == $base.tag)) | first | [.url, .digest] | @tsv)
         else "" end)
      end
')
IFS=$'\t' read -r url digest <<< "$(sed -n '1p' <<< "$assets")"
IFS=$'\t' read -r arm64 arm64_digest <<< "$(sed -n '2p' <<< "$assets")"

mirror_apk() {
    local source="$1" hash="$2" file="${1##*/}" temp
    if [[ ! "$hash" =~ ^sha256:[a-f0-9]{64}$ ]]; then
        printf 'Missing release checksum for %s\n' "$file" >&2
        return 1
    fi
    mkdir -p "$docs/_static/downloads"
    temp=$(mktemp "$docs/_static/downloads/.apk-XXXXXX")
    if ! curl --fail --silent --show-error --location --retry 2 --max-time 90 \
            --proto '=https' --proto-redir '=https' "$source" -o "$temp" ||
        ! printf '%s  %s\n' "${hash#sha256:}" "$temp" | sha256sum --check --status; then
        rm -f "$temp"
        printf 'Cannot download or verify %s\n' "$file" >&2
        return 1
    fi
    chmod 644 "$temp"
    mv "$temp" "$docs/_static/downloads/$file"
}

primary="$url"
arm64_link="$arm64"
if [[ "$mode" == "--mirror" ]]; then
    mirror_apk "$url" "$digest"
    primary="_static/downloads/${url##*/}"
    if [[ -n "$arm64" ]]; then
        mirror_apk "$arm64" "$arm64_digest"
        arm64_link="_static/downloads/${arm64##*/}"
    fi
fi

prefix='(https://github[.]com/oddship/move-alarm-android/releases/download/v[0-9.]+/|_static/downloads/)'
base_pattern="${prefix}Move-Alarm-v[0-9.]+(-debug)?[.]apk"
arm64_pattern="${prefix}Move-Alarm-v[0-9.]+-arm64-v8a[.]apk"

sed -i -E "s#$base_pattern#$primary#g" "$docs/config.toml"
sed -i -E "/data-apk-(primary|universal)/s#$base_pattern#$primary#; /data-apk-github/s#$base_pattern#$url#;
    /data-apk-options/ s/data-apk-options( hidden)?/data-apk-options hidden/" "$docs/index.md"
if [[ -n "$arm64_link" ]]; then
    sed -i -E "/data-apk-arm64 /s#$arm64_pattern#$arm64_link#; /data-apk-options/ s/ hidden//" "$docs/index.md"
    grep -Fq -- "$arm64_link" "$docs/index.md"
fi
grep -Fq -- "$primary" "$docs/config.toml"
grep -Fq -- "$primary" "$docs/index.md"
printf 'Docs APK link: %s\n' "$primary"
