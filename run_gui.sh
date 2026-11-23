#!/usr/bin/env bash
# ==============================================================================
# SDSim Scientific Simulation & Observability Studio Launcher
# Strictly Zero Emojis
# ==============================================================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

# Ensure bin directory exists
mkdir -p bin

# Compile all sources to bin/
echo "[INFO] Compiling SDSim Simulation Kernel, JDBC/DAO, and JavaFX Studio..."
javac -d bin \
      --module-path lib/javafx \
      --add-modules javafx.controls,javafx.fxml,javafx.graphics \
      -cp "bin:lib/*:lib/javafx/*" \
      submission/*.java submission/db/*.java submission/gui/*.java submission/examples/*.java

# Copy resources to bin
mkdir -p bin/submission/gui
cp -f submission/gui/scientific_theme.css bin/submission/gui/ 2>/dev/null || true

echo "[INFO] Launching SDSim Scientific Desktop Studio..."
exec java --module-path lib/javafx \
          --add-modules javafx.controls,javafx.fxml,javafx.graphics \
          --enable-native-access=ALL-UNNAMED,javafx.graphics \
          -cp "bin:lib/*:lib/javafx/*" \
          submission.gui.SdsimApplication "$@"
