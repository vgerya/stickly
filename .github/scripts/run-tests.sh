#!/usr/bin/env bash
# Все тесты. Robolectric сам качает образ Android из Maven Central, а тот порой отказывает общим адресам GitHub.
# Повторяем только такой сбой; упавшая проверка остаётся упавшей.
set -uo pipefail
log=$(mktemp)
for pause in 30 90 0; do
  ./gradlew :shared:verifySqlDelightMigration :shared:testDebugUnitTest :androidApp:testDebugUnitTest 2>&1 | tee "$log" && exit 0
  if ! grep -q 'MavenArtifactFetcher' "$log" || [ "$pause" = 0 ]; then exit 1; fi
  echo "::warning::Не скачался образ Android для тестов, повтор через $pause с"
  sleep "$pause"
done
