#!/bin/sh
# Baut die Signal-Engine als WebAssembly und legt sie in die Web-Ressourcen des shared-Moduls.
# Voraussetzungen: rustup (Ziel wasm32-unknown-unknown), wasm-pack, protoc (brew install rustup wasm-pack protobuf)
set -e
cd "$(dirname "$0")"
export PATH="/opt/homebrew/opt/rustup/bin:$HOME/.cargo/bin:$PATH"
wasm-pack build --target web --release --out-dir pkg --out-name smh_signal
dest=../shared/src/wasmJsMain/resources/signal
mkdir -p "$dest"
cp pkg/smh_signal.js pkg/smh_signal_bg.wasm "$dest/"
echo "Signal-Engine nach $dest kopiert"
