#!/data/data/com.termux/files/usr/bin/bash
cd ~/GGPS4 || exit 1

echo "=== 1. GIT & SUBMODULE STATUS ==="
git status -s
git log -n 5 --oneline

echo ""
echo "=== 2. RUNTIME ENV VARS ==="
grep -nE 'env\["(DISPLAY|SDL_|BOX64_|VK_|MESA_)' android/BachataS4/app/src/main/java/com/ggtech/ggps4/RuntimeEngine.kt | head -n 25

if [ -n "$1" ]; then
    echo ""
    echo "=== 3. SEARCH FOR: $1 ==="
    grep -rn -C 2 "$1" \
        android/BachataS4/app/src/main/java/com/ggtech/ggps4/ \
        src/sdl_window.cpp \
        externals/bachata-xserver/java/ 2>/dev/null | head -n 40
fi

CRASH_FILE="/sdcard/Download/GGPS4_crash_report.txt"
if [ -f "$CRASH_FILE" ]; then
    echo ""
    echo "=== 4. LATEST CRASH REPORT (LAST 30 LINES) ==="
    tail -n 30 "$CRASH_FILE"
fi
