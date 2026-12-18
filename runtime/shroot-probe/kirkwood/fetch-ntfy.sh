#!/bin/sh
set -eu
dest=$1
mkdir -p "$dest"
archive="$dest/ntfy.tar.gz"
hash=1e381f852f231a08e6f989dc9a6c6450017bbc092bf53da4b915a4ee68a354a7
if ! echo "$hash  $archive" | shasum -c - >/dev/null 2>&1; then
    curl -fsSL --proto '=https' --proto-redir '=https' https://github.com/binwiederhier/ntfy/releases/download/v2.38.4/ntfy_2.38.4_linux_arm64.tar.gz -o "$archive"
fi
echo "$hash  $archive" | shasum -c -
tar -xOf "$archive" ntfy_2.38.4_linux_arm64/ntfy > "$dest/ntfy"
tar -xOf "$archive" ntfy_2.38.4_linux_arm64/LICENSE > "$dest/ntfy-LICENSE"
