PYTHON ?= python3
NPM ?= npm
UVX ?= uvx
RUFF ?= $(UVX) --from ruff==0.15.13 ruff
CLANG_FORMAT ?= $(UVX) --from clang-format==23.1.5 clang-format
JNI_SOURCES = android/app/src/main/cpp/*.cpp
PYTHON_SOURCES = ios/*.py ios/VipiBergamot/build_xcframework.py scripts/*.py scripts/i18n qa/backup qa/e2e ops/pronunciation_ingest

.PHONY: check check-source check-architecture check-python check-website check-js check-shell check-jni-format check-android-format check-swift-format
.PHONY: format-python format-website format-js format-jni format-android format-swift test-core

check: check-source check-architecture check-python check-website check-js check-shell check-jni-format

check-source:
	git diff --check
	git diff --cached --check
	$(PYTHON) scripts/check-client-reading-data.py
	$(PYTHON) scripts/check-neural-voices.py
	$(PYTHON) scripts/test-client-source-selection.py
	$(PYTHON) scripts/check-i18n-parity.py

check-architecture:
	$(PYTHON) scripts/check-ios-structure.py --skip-swift-format
	$(PYTHON) scripts/check-android-architecture.py
	$(PYTHON) scripts/check-python-architecture.py
	$(PYTHON) scripts/test-quality-gates.py

check-python:
	$(RUFF) format --check $(PYTHON_SOURCES)
	$(RUFF) check --select E9,F63,F7,F82 $(PYTHON_SOURCES)

check-website:
	$(NPM) run check:website
	$(PYTHON) scripts/check-homepage-assets.py

check-js:
	$(NPM) run check:tools
	@set -eu; for script in scripts/*.mjs; do node --check "$$script"; done

check-shell:
	@set -eu; for script in scripts/*.sh; do \
		case "$$(head -n 1 "$$script")" in \
			*'env bash') bash -n "$$script" ;; \
			'#!/bin/zsh') zsh -n "$$script" ;; \
			*) printf 'Unknown shell for %s\n' "$$script" >&2; exit 1 ;; \
		esac; \
	done

check-jni-format:
	$(CLANG_FORMAT) --dry-run --Werror $(JNI_SOURCES)

check-android-format:
	scripts/build-android.sh checkKotlinFormat

check-swift-format:
	git ls-files -z -- 'ios/*.swift' | xargs -0 xcrun swift-format lint --strict --configuration ios/.swift-format

format-python:
	$(RUFF) format $(PYTHON_SOURCES)

format-website:
	$(NPM) run format:website
	$(PYTHON) scripts/check-homepage-assets.py --write

format-js:
	$(NPM) run format:tools

format-jni:
	$(CLANG_FORMAT) -i $(JNI_SOURCES)

format-android:
	scripts/build-android.sh formatKotlin

format-swift:
	git ls-files -z -- 'ios/*.swift' | xargs -0 xcrun swift-format format --in-place --configuration ios/.swift-format

test-core:
	swift test --package-path ios/VipiCore --jobs 2
	scripts/build-android.sh :core:test :app:testDebugUnitTest
