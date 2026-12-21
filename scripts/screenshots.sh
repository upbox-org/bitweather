#!/usr/bin/env bash
# Record or verify bitweather's Roborazzi widget and settings screenshots.
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"

usage() {
    cat <<'EOF'
Usage: scripts/screenshots.sh record|verify [gradle arguments]

record  Render the Roborazzi screenshot tests into screenshots/roborazzi.
verify  Render and compare all Roborazzi screenshots against the committed
        goldens; mismatch images are written to out/screenshots. Run
        scripts/check.sh or ./gradlew once first.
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
out_dir="$ROOT_DIR/out/screenshots"

rm -rf -- "$out_dir"
mkdir -p "$out_dir"
if [[ $mode == record ]]; then
    mkdir -p "$goldens"
fi

props=(
    "-PbitweatherScreenshotMode=$mode"
    "-PbitweatherScreenshotGoldens=$goldens"
    "-PbitweatherScreenshotOut=$out_dir"
    "-Proborazzi.compare.output.dir=$out_dir"
)

echo "==> Roborazzi screenshots ($mode)"
cd "$ROOT_DIR"
./gradlew --max-workers=2 --console=plain \
    testDebugUnitTest \
    --tests 'org.upbox.weatherwidget.screenshot.*' \
    "${props[@]}" "$@"

if [[ $mode == record ]]; then
    echo "PASS: recorded Roborazzi screenshots"
else
    echo "PASS: screenshot verification"
fi
