#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
swiftc -warnings-as-errors Sources/IrisCore/{Protector,WordDiff,Prompts,EditFix,LlamaChatTemplate,IrisSHA256,FixGuard,Rewriter,GenerationRequest,FixNotes,ProblemNote,ModelFailure}.swift parity-fixtures/main.swift -o "$work/oracle"
"$work/oracle"
python3 parity-fixtures/catalog.py
