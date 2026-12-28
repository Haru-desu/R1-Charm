#!/usr/bin/env bash
# Optional, reversible display and SystemUI tuning for the Rabbit R1 (480x640, Android 14).
# Usage: bash scripts/tune.sh apply | revert
set -euo pipefail
export MSYS_NO_PATHCONV=1
ADB="${ADB:-adb}"
sh() { "$ADB" shell "$@"; }

case "${1:-}" in
  apply)
    status=$(adb devices | tr -d '\r' | awk 'NR > 1 && NF >= 2 { n++; state=$2 } END { if(n==1) print state; else print "count=" (n+0) }')
    [[ "$status" == device ]] || { echo "Need exactly one authorized Android device ($status)."; exit 1; }
    read -r -p 'Apply display & SystemUI tuning (160 dpi, 1.0 font scale, portrait lock, 0.5x animations, clean Quick Settings tiles)? Type YES: ' answer
    [[ "$answer" = YES ]] || exit 1
    sh wm density 160
    sh settings put system font_scale 1.0
    sh settings put system accelerometer_rotation 0
    sh settings put system user_rotation 0
    sh settings put global window_animation_scale 0.5
    sh settings put global transition_animation_scale 0.5
    sh settings put global animator_duration_scale 0.5
    sh settings put system sound_effects_enabled 0
    sh settings put global auto_time 1
    sh settings put global automatic_power_save_mode 0
    sh settings put global low_power_trigger_level 15
    sh cmd statusbar remove-tile com.charm.launcher/.VolumeTileService >/dev/null 2>&1 || true
    sh cmd statusbar set-tiles internet,bt,dnd,alarm,battery,airplane,rotation
    echo "Applied. Run 'bash scripts/tune.sh revert' to restore Android defaults."
    ;;
  revert)
    status=$(adb devices | tr -d '\r' | awk 'NR > 1 && NF >= 2 { n++; state=$2 } END { if(n==1) print state; else print "count=" (n+0) }')
    [[ "$status" == device ]] || { echo "Need exactly one authorized Android device ($status)."; exit 1; }
    sh wm density reset
    sh settings put system font_scale 1.0
    sh settings put global window_animation_scale 1.0
    sh settings put global transition_animation_scale 1.0
    sh settings put global animator_duration_scale 1.0
    sh settings put system accelerometer_rotation 1
    sh settings put system sound_effects_enabled 1
    sh settings delete global automatic_power_save_mode >/dev/null
    sh settings delete global low_power_trigger_level >/dev/null
    echo "Reverted to Android defaults."
    ;;
  *)
    echo "Usage: bash scripts/tune.sh apply | revert"
    exit 2
    ;;
esac
