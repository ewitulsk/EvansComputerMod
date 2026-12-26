#!/bin/bash
# Fetches the 1.21.1 optional-integration jars into libs/ (not on a Maven repo,
# and gitignored). build.gradle compiles against them; Test.ps1 copies the two
# top-level jars into the GameTest run's mods/ folder.
#
#   libs/sable-neoforge-1.21.1-<v>.jar   Sable (physics sub-levels / Create Aeronautics)
#   libs/create-1.21.1-<v>.jar           Create (Redstone Link module)
#   libs/cc/cc-tweaked-1.21.1-*-api-*.jar  CC:Tweaked's public API (compiled against)
#   libs/cc/cc-tweaked-1.21.1-forge-*.jar  CC:Tweaked itself, for the ecm_cc GameTests:
#                                        only with CC_TESTS=1 (Test.ps1 -Cc sets it)
#   libs/compile/*.jar                   jar-in-jar libraries of the two above,
#                                        extracted so javac can see them
#                                        (e.g. catnip's Couple lives in Ponder)
#
# Idempotent: skips any jar that is already present with the right SHA-1.
set -e

cd "$(dirname "$0")/.."

JARS=(
    "sable-neoforge-1.21.1-2.0.5.jar|https://cdn.modrinth.com/data/T9PomCSv/versions/U678xqle/sable-neoforge-1.21.1-2.0.5.jar|05f666e973d32baaaf405acb9bbed6615b909971"
    "create-1.21.1-6.0.10.jar|https://cdn.modrinth.com/data/LNytGWDc/versions/UjX6dr61/create-1.21.1-6.0.10.jar|0e97e49837bed766e6f28a4c95b04885d6acc353"
)

# CC:Tweaked: the API of its oldest release for 1.21.1, and the releases the
# tests run (oldest, most downloaded, newest).
CC_MAVEN="https://maven.squiddev.cc/cc/tweaked"
cc_jar() { # artifact version sha1
    JARS+=("cc/$1-$2.jar|$CC_MAVEN/$1/$2/$1-$2.jar|$3")
}
cc_jar cc-tweaked-1.21.1-forge-api  1.113.0 b98620fe5f60d3ecd16bdf5b19463d7c6aedee94
cc_jar cc-tweaked-1.21.1-common-api 1.113.0 42ccd197623bad763ad90c71ca61ad40ef844799
cc_jar cc-tweaked-1.21.1-core-api   1.113.0 4aee318af653cd593bc8438020df15729a942a59
if [ -n "$CC_TESTS" ]; then
    cc_jar cc-tweaked-1.21.1-forge 1.113.0 c36af95405b3239d30c5f22629e78de487e173b4
    cc_jar cc-tweaked-1.21.1-forge 1.120.0 d992be398f5d28df278aa790b71dbf29f60ca5b4
    cc_jar cc-tweaked-1.21.1-forge 1.123.0 235bd352346f457c96b623d0a114c15477794195
fi

sha1_of() {
    if command -v sha1sum >/dev/null 2>&1; then
        sha1sum "$1" | cut -d' ' -f1
    else
        shasum -a 1 "$1" | cut -d' ' -f1
    fi
}

download() {
    if command -v curl >/dev/null 2>&1; then
        curl -fSL --retry 3 -o "$2" "$1"
    elif command -v wget >/dev/null 2>&1; then
        wget -O "$2" "$1"
    else
        echo "Error: need curl or wget to download $1" >&2
        exit 1
    fi
}

mkdir -p libs/compile libs/cc
for entry in "${JARS[@]}"; do
    IFS='|' read -r name url sha <<< "$entry"
    path="libs/$name"
    if [ -f "$path" ] && [ "$(sha1_of "$path")" = "$sha" ]; then
        continue
    fi
    echo "Fetching $name"
    download "$url" "$path"
    if [ "$(sha1_of "$path")" != "$sha" ]; then
        echo "Error: SHA-1 mismatch for $path" >&2
        rm -f "$path"
        exit 1
    fi
done

# Extract nested jar-in-jar libraries for the compiler. unzip -j flattens
# META-INF/jarjar/ into libs/compile/.
for entry in "${JARS[@]}"; do
    IFS='|' read -r name _ _ <<< "$entry"
    case "$name" in cc/*) continue ;; esac # nothing of CC's own libraries is compiled against
    unzip -j -o -q "libs/$name" 'META-INF/jarjar/*.jar' -d libs/compile 2>/dev/null || true
done
