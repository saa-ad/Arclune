#!/usr/bin/env fish
# Arclune — Local Wi-Fi Debug APK Distribution
# Usage:
#   fish tools/share-debug.fish
#   fish tools/share-debug.fish --skip-build
#   fish tools/share-debug.fish --no-build
#   fish tools/share-debug.fish --port 8765
#   fish tools/share-debug.fish --help

function _arclune_share_usage
    echo "Usage: fish tools/share-debug.fish [OPTIONS]"
    echo ""
    echo "Build (by default) and serve the latest Arclune debug APK over local Wi-Fi"
    echo "with a QR code and ephemeral per-session token."
    echo ""
    echo "Options:"
    echo "  -s, --skip-build    Share the existing debug APK without rebuilding"
    echo "  -n, --no-build      Alias for --skip-build"
    echo "  -p, --port <PORT>   Listen on an explicit TCP port (1..65535; default: auto)"
    echo "      --no-open       Do not automatically open the generated QR PNG image"
    echo "  -h, --help          Show this help message and exit"
end

argparse -n "share-debug.fish" 'h/help' 'n/no-build' 's/skip-build' 'p/port=' 'no-open' -- $argv
or begin
    _arclune_share_usage >&2
    exit 2
end

if set -q _flag_help
    _arclune_share_usage
    exit 0
end

if test (count $argv) -gt 0
    echo "Error: Unexpected arguments: $argv" >&2
    _arclune_share_usage >&2
    exit 2
end

if not command -q python3
    echo "Error: python3 is required to run the local APK server and QR generator, but was not found in PATH." >&2
    exit 1
end

set -l port 0
if set -q _flag_port
    if not string match -rq '^[0-9]+$' -- "$_flag_port"
        echo "Error: Invalid port '$_flag_port'. Expected an integer between 1 and 65535." >&2
        exit 2
    end
    if test $_flag_port -lt 1 -o $_flag_port -gt 65535
        echo "Error: Port '$_flag_port' out of range. Expected 1..65535." >&2
        exit 2
    end
    set port $_flag_port
end

set -l script_dir (cd (dirname (status filename)); pwd)
set -l repo_root (cd "$script_dir/.."; pwd)
set -l apk_path "$repo_root/app/build/outputs/apk/debug/app-debug.apk"
set -l server_script "$script_dir/share_debug_server.py"

if not test -f "$server_script"
    echo "Error: Missing helper script: $server_script" >&2
    exit 1
end

if not set -q _flag_no_build; and not set -q _flag_skip_build
    set -l gradlew "$repo_root/gradlew"
    if not test -x "$gradlew"
        echo "Error: Gradle wrapper not found or not executable at $gradlew" >&2
        exit 1
    end

    echo "Building Arclune debug APK (:app:assembleDebug)..."
    pushd "$repo_root" >/dev/null
    "$gradlew" :app:assembleDebug
    set -l build_status $status
    popd >/dev/null

    if test $build_status -ne 0
        echo "Error: Gradle build failed with exit code $build_status. Aborting without starting server." >&2
        exit $build_status
    end
end

set -l extra_args
if set -q _flag_no_open
    set -a extra_args --no-open
end

python3 "$server_script" --apk "$apk_path" --port "$port" $extra_args
exit $status
