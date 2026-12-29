#!/usr/bin/env bash
# Record or verify bitweather's Roborazzi widget and settings screenshots.
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"

usage() {
    cat <<'EOF'
Usage: scripts/screenshots.sh record|verify [gradle arguments]

record  Render the Roborazzi screenshot tests into screenshots/roborazzi and
        refresh the full-resolution Maestro UI screenshot crops and regions
        manifest from out/maestro/screens + out/maestro/bounds.
verify  Render and compare all Roborazzi screenshots against the committed
        goldens; mismatch images are written to out/screenshots. When
        out/maestro/screens has Maestro screenshots, compare the cropped
        Maestro goldens in screenshots/maestro as well. Run scripts/check.sh
        or ./gradlew once first.
EOF
}

case ${1:-} in
    -h | --help)
        usage
        exit 0
        ;;
esac

mode=${1:-}
if [[ -z $mode ]]; then
    usage >&2
    exit 1
fi
shift
case $mode in
    record | verify) ;;
    *)
        usage >&2
        echo "FAIL: expected record or verify, got: $mode" >&2
        exit 1
        ;;
esac

if ! source "$ROOT_DIR/scripts/env.sh"; then
    echo "FAIL" >&2
    exit 1
fi

goldens="$ROOT_DIR/screenshots/roborazzi"
maestro_goldens="$ROOT_DIR/screenshots/maestro"
maestro_source="$ROOT_DIR/out/maestro/screens"
maestro_bounds="$ROOT_DIR/out/maestro/bounds"
maestro_list="$ROOT_DIR/scripts/maestro-goldens.txt"
maestro_regions="$maestro_goldens/regions.json"
out_dir="$ROOT_DIR/out/screenshots"
metadata_dir="$out_dir/readability-metadata"
negative_dir="$ROOT_DIR/out/readability-negative"

rm -rf -- "$out_dir"
mkdir -p "$out_dir" "$metadata_dir"
if [[ $mode == record ]]; then
    mkdir -p "$goldens" "$maestro_goldens"
fi

MAESTRO_GOLDENS=()
while IFS= read -r line; do
    line=${line%%#*}
    line=${line//[[:space:]]/}
    [[ -n $line ]] && MAESTRO_GOLDENS+=("$line")
done <"$maestro_list"

props=(
    "-PbitweatherScreenshotMode=$mode"
    "-PbitweatherScreenshotGoldens=$goldens"
    "-PbitweatherScreenshotOut=$out_dir"
    "-Proborazzi.compare.output.dir=$out_dir"
    "-PbitweatherReadabilityMetadataDir=$metadata_dir"
    "-PbitweatherReadabilityNegativeDir=$negative_dir"
)

echo "==> Roborazzi screenshots ($mode)"
cd "$ROOT_DIR"
./gradlew --no-daemon --max-workers=2 --console=plain \
    testDebugUnitTest \
    --tests 'org.upbox.weatherwidget.screenshot.*' \
    "${props[@]}" "$@"

if [[ $mode == record ]]; then
    python3 "$ROOT_DIR/scripts/assemble_readability_manifest.py" \
        "$metadata_dir" "$goldens/readability_manifest.json"
    echo "==> Maestro UI screenshot goldens (record)"
    python3 "$ROOT_DIR/scripts/screenshots_diff.py" record \
        --goldens "$maestro_goldens" \
        --source "$maestro_source" \
        --bounds "$maestro_bounds" \
        --regions "$maestro_regions" \
        "${MAESTRO_GOLDENS[@]}"
    echo "PASS: recorded Roborazzi and Maestro screenshots"
else
    echo "==> Readability metadata and edge mask manifest (verify)"
    python3 "$ROOT_DIR/scripts/assemble_readability_manifest.py" \
        "$metadata_dir" "$out_dir/readability_manifest.json"
    if [[ ! -f $goldens/readability_manifest.json ]]; then
        echo "FAIL: committed readability manifest missing: $goldens/readability_manifest.json" >&2
        exit 1
    fi
    if ! cmp -s "$goldens/readability_manifest.json" "$out_dir/readability_manifest.json"; then
        echo "FAIL: readability manifest differs from the committed manifest; re-record with scripts/screenshots.sh record" >&2
        diff -u "$goldens/readability_manifest.json" "$out_dir/readability_manifest.json" | head -n 20 >&2 || true
        exit 1
    fi
    if [[ -d $maestro_source ]]; then
        echo "==> Maestro UI screenshot golden comparison (verify)"
        python3 "$ROOT_DIR/scripts/screenshots_diff.py" verify \
            --goldens "$maestro_goldens" \
            --source "$maestro_source" \
            --bounds "$maestro_bounds" \
            --out "$out_dir" \
            "${MAESTRO_GOLDENS[@]}"
    else
        echo "SKIP: Maestro UI screenshot golden comparison (out/maestro/screens is absent)"
    fi
    echo "PASS: screenshot verification"
fi
