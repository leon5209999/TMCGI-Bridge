#!/bin/sh
# Packs skills/tmcgi-translator into dist/tmcgi-translator-skill-<api>.zip, the file attached to a release.
# The zip holds one folder, tmcgi-translator/, with SKILL.md at its top (the layout AI skill loaders expect).
set -e
cd "$(dirname "$0")/.."
api=$(sed -n 's/^ *tmcgi-api: *//p' skills/tmcgi-translator/SKILL.md | head -n 1)
[ -n "$api" ] || { echo "no tmcgi-api in SKILL.md" >&2; exit 1; }
mkdir -p dist
out="dist/tmcgi-translator-skill-$api.zip"
rm -f "$out"
(cd skills && zip -X -q -r "../$out" tmcgi-translator -x '*.DS_Store')
echo "$out"
