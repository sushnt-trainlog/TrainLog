#!/usr/bin/env bash
# Quick check that a deployed TrainLog server works end to end.
#
#   ./scripts/smoke-test.sh                       # public checks only
#   TOKEN=<firebase id token> ./scripts/smoke-test.sh
#
# BASE_URL defaults to the Railway server. TOKEN is a Firebase ID token for a
# verified TEST account (not your main one). To get one for an email account:
#   curl -s -X POST -H "Content-Type: application/json" \
#     -d '{"email":"you+test@example.com","password":"...","returnSecureToken":true}' \
#     "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=<api_key from google-services.json>"
# and copy "idToken" from the answer (it lasts an hour). With a token it reads
# that account's data and creates, edits and deletes one test template;
# nothing else is changed.
set -u
BASE_URL="${BASE_URL:-https://service-production-3d95.up.railway.app}"
TOKEN="${TOKEN:-}"
pass=0; fail=0

check() { # name expected-status actual-status
  if [ "$2" = "$3" ]; then echo "PASS  $1 ($3)"; pass=$((pass+1)); else echo "FAIL  $1 (expected $2, got $3)"; fail=$((fail+1)); fi
}
status() { curl -s -o /dev/null -w "%{http_code}" "$@"; }

check "GET /health" 200 "$(status "$BASE_URL/health")"
check "GET /workouts without a token is refused" 401 "$(status "$BASE_URL/workouts")"
check "GET /workouts with a fake token is refused" 401 "$(status -H "Authorization: Bearer not-a-real-token" "$BASE_URL/workouts")"

if [ -n "$TOKEN" ]; then
  auth=(-H "Authorization: Bearer $TOKEN" -H "X-Time-Zone: UTC")
  for path in /profile /workouts /workouts/summary /exercises /workout-templates /progress /weight-entries /training-plan; do
    check "GET $path" 200 "$(status "${auth[@]}" "$BASE_URL$path")"
  done
  check "GET a workout that isn't yours is hidden" 404 "$(status "${auth[@]}" "$BASE_URL/workouts/2147483647")"

  exercise_id=$(curl -s "${auth[@]}" "$BASE_URL/exercises" | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)
  if [ -n "$exercise_id" ]; then
    body="{\"name\":\"Smoke test $(date +%s)\",\"exerciseIds\":[$exercise_id]}"
    created=$(curl -s -w "\n%{http_code}" "${auth[@]}" -H "Content-Type: application/json" -d "$body" "$BASE_URL/workout-templates")
    check "POST /workout-templates" 201 "$(echo "$created" | tail -1)"
    template_id=$(echo "$created" | head -1 | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)
    if [ -n "$template_id" ]; then
      check "PUT /workout-templates/$template_id" 200 "$(status -X PUT "${auth[@]}" -H "Content-Type: application/json" -d "{\"name\":\"Smoke test edited $(date +%s)\",\"exerciseIds\":[$exercise_id]}" "$BASE_URL/workout-templates/$template_id")"
      check "DELETE /workout-templates/$template_id" 204 "$(status -X DELETE "${auth[@]}" "$BASE_URL/workout-templates/$template_id")"
    fi
  fi
  check "Oversized body is refused" 413 "$(head -c 600000 /dev/zero | tr '\0' 'a' | curl -s -o /dev/null -w "%{http_code}" "${auth[@]}" -H "Content-Type: application/json" --data-binary @- "$BASE_URL/workouts")"
else
  echo "(set TOKEN to also test signed-in routes)"
fi

echo "$pass passed, $fail failed"
[ "$fail" = 0 ]
