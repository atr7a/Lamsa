#!/usr/bin/env bash
# Stage 9 gate: no hard-coded user-visible strings, and every string key has an Arabic entry.
# 1) Compose Text("…") and Notification set*Text("…") literals must not contain letters once
#    interpolations are stripped (numbers, symbols and units stay inline; real text lives in
#    values/strings.xml + values-ar/strings.xml or goes through tr(...) / stringResource / getString).
# 2) Every key in values/strings.xml must exist in values-ar/strings.xml.
set -uo pipefail
cd "$(dirname "$0")/.."

fail=0

# Letter check on string literals of UI/notification calls. ${...} and $ident are stripped first;
# a literal that still holds a letter (Latin or Arabic) after that is a hard-coded message.
pattern='\\b(Text\(|setContentTitle\(|setContentText\(|setSubText\(|setSummaryText\()"'
while IFS= read -r line; do
  file=${line%%:*}
  rest=${line#*:}
  # Extract the first string literal after the call, handling simple escapes.
  lit=$(printf '%s' "$rest" | perl -ne 'if (/"((?:[^"\\]|\\.)*)"/) { print $1; exit }')
  # Strip interpolations: ${...} blocks and $identifier references.
  stripped=$(printf '%s' "$lit" | perl -pe 's/\$\{[^}]*\}//g; s/\$[A-Za-z_][A-Za-z0-9_]*//g')
  if printf '%s' "$stripped" | grep -qP '[A-Za-z\x{0600}-\x{06FF}]'; then
    echo "HARD-CODED TEXT: $file:$rest"
    fail=1
  fi
done < <(grep -rnE "$pattern" app/src/main --include='*.kt')

# Missing Arabic keys.
missing=$(comm -23 \
  <(grep -o 'name="[^"]*"' app/src/main/res/values/strings.xml | sed 's/name="//;s/"//' | sort) \
  <(grep -o 'name="[^"]*"' app/src/main/res/values-ar/strings.xml | sed 's/name="//;s/"//' | sort))
if [ -n "$missing" ]; then
  echo "MISSING IN values-ar:"
  echo "$missing"
  fail=1
fi

if [ "$fail" -ne 0 ]; then
  echo "check_strings failed"
  exit 1
fi
echo "check_strings ok"
