#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(git rev-parse --show-toplevel)"
HOOKS_DIR="$REPO_ROOT/.githooks"
REQUIRED_HOOKS=("pre-commit" "commit-msg")

if [[ ! -d "$HOOKS_DIR" ]]; then
  echo "ERROR: Missing hooks directory: $HOOKS_DIR" >&2
  exit 1
fi

for hook in "${REQUIRED_HOOKS[@]}"; do
  hook_path="$HOOKS_DIR/$hook"
  if [[ ! -f "$hook_path" ]]; then
    echo "ERROR: Missing required hook: $hook_path" >&2
    exit 1
  fi
  if [[ ! -x "$hook_path" ]]; then
    echo "ERROR: Hook is not executable (+x missing): $hook_path" >&2
    exit 1
  fi
done

git -C "$REPO_ROOT" config core.hooksPath .githooks
configured="$(git -C "$REPO_ROOT" config --get core.hooksPath)"
echo "Installed Vipi git hooks: core.hooksPath=$configured (${REQUIRED_HOOKS[*]})"
