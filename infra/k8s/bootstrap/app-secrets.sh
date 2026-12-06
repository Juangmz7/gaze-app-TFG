#!/usr/bin/env bash
# Creates or updates the dev application Secrets that never live in git, from
# git-ignored files on this machine. Run by bootstrap.sh and start.sh; safe to
# run again at any time (an unchanged file changes nothing).
#
#   notification-service-dev/notification-service-fcm (key service-account.json)
#     The Firebase service-account key of push notifications. Read from
#     infra/local/app/secrets/fcm/service-account.json, the same file the local
#     compose stack mounts (FCM_KEY_FILE to use another path). Created or
#     changed while the service runs: its Deployment is restarted, because the
#     key is only read at startup.
#
# Every file is required: a missing file, or a Firebase key whose project_id
# differs from FCM_PROJECT_ID in values-dev.yaml, is a failure (exit 1), never a
# warning, so the cluster never runs with push silently broken.
#
# Run inside the Ubuntu WSL2 distro, from the repository root:
#   ./infra/k8s/bootstrap/app-secrets.sh --check   validate the files only (no
#                                                  kubectl): run before k3s starts
#   ./infra/k8s/bootstrap/app-secrets.sh           validate, then sync the Secrets
#                                                  (kubectl pointing at the cluster)

set -euo pipefail

check_only=false
case "${1:-}" in
  --check) check_only=true ;;
  "") ;;
  *) printf 'unknown option: %s (use --check or nothing)\n' "$1" >&2; exit 1 ;;
esac

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../../.." && pwd)"

ok()   { printf '\033[0;32m[OK]\033[0m    %s\n' "$1"; }
fail() { printf '\033[0;31m[FAIL]\033[0m  %s\n' "$1"; exit 1; }

# --- Validation (no cluster needed) ------------------------------------------
fcm_key="${FCM_KEY_FILE:-${REPO_ROOT}/infra/local/app/secrets/fcm/service-account.json}"
fcm_ns="notification-service-dev"
fcm_values="${REPO_ROOT}/infra/k8s/services/notification-service/values-dev.yaml"

[ -f "$fcm_key" ] || fail "no Firebase service-account key at ${fcm_key}: download it (Firebase console > Project settings > Service accounts > Generate new private key) and copy it there, see docs/notification-service.md \"Push provider\""
[ -r "$fcm_key" ] || fail "the Firebase key ${fcm_key} is not readable"
expected="$(sed -n 's/^[[:space:]]*FCM_PROJECT_ID:[[:space:]]*"\{0,1\}\([^"#[:space:]]*\).*/\1/p' "$fcm_values")"
actual="$(sed -n 's/.*"project_id"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' "$fcm_key" | head -n 1)"
grep -q '"type"[[:space:]]*:[[:space:]]*"service_account"' "$fcm_key" \
  || fail "${fcm_key} is not a service-account key (no \"type\": \"service_account\"): download it from Project settings > Service accounts, not google-services.json"
[ -n "$expected" ] || fail "FCM_PROJECT_ID is not set in ${fcm_values}"
[ "$actual" = "$expected" ] \
  || fail "the Firebase key belongs to project '${actual}' but ${fcm_values} has FCM_PROJECT_ID '${expected}'"
ok "Firebase key present (project ${actual})"

[ "$check_only" = true ] && exit 0

# --- Sync ----------------------------------------------------------------------
command -v kubectl >/dev/null 2>&1 || fail "kubectl is not installed"
command -v sha256sum >/dev/null 2>&1 || fail "sha256sum is not installed"
export KUBECONFIG="${KUBECONFIG:-${HOME}/.kube/config}"

# Argo CD creates <service>-<env> namespaces with these labels
# (argocd/applicationsets/microservices.yaml, managedNamespaceMetadata). On a new
# cluster the Secret may come first, so the namespace is created the same way.
ensure_app_namespace() {  # service env
  local ns="$1-$2"
  kubectl get namespace "$ns" >/dev/null 2>&1 && return
  kubectl create namespace "$ns" >/dev/null
  kubectl label namespace "$ns" >/dev/null \
    "gaze.app/env=$2" gaze.app/tier=app "gaze.app/service=$1" \
    pod-security.kubernetes.io/enforce=restricted pod-security.kubernetes.io/warn=restricted
}

# Applies a one-key Secret from a file. The file's sha256 is kept in an
# annotation so an unchanged file is a no-op, and no last-applied copy of the
# key is stored (create/replace, not apply). Prints created, updated or unchanged.
sync_file_secret() {  # namespace secret key file
  local ns="$1" name="$2" key="$3" file="$4" sum current
  sum="$(sha256sum "$file" | awk '{print $1}')"
  current="$(kubectl -n "$ns" get secret "$name" \
    -o jsonpath='{.metadata.annotations.gaze\.app/source-sha256}' 2>/dev/null || true)"
  if [ "$current" = "$sum" ]; then
    echo unchanged
    return
  fi
  local manifest
  manifest="$(kubectl -n "$ns" create secret generic "$name" --from-file="${key}=${file}" \
    --dry-run=client -o yaml \
    | kubectl annotate --local -f - -o yaml "gaze.app/source-sha256=${sum}")"
  if kubectl -n "$ns" get secret "$name" >/dev/null 2>&1; then
    printf '%s\n' "$manifest" | kubectl replace -f - >/dev/null
    echo updated
  else
    printf '%s\n' "$manifest" | kubectl create -f - >/dev/null
    echo created
  fi
}

restart_if_running() {  # namespace deployment
  if kubectl -n "$1" get deployment "$2" >/dev/null 2>&1; then
    kubectl -n "$1" rollout restart deployment "$2" >/dev/null
    ok "restarted $1/$2 to read it"
  fi
}

# --- notification-service: Firebase service-account key ---------------------
ensure_app_namespace notification-service dev
result="$(sync_file_secret "$fcm_ns" notification-service-fcm service-account.json "$fcm_key")"
ok "Secret ${fcm_ns}/notification-service-fcm ${result}"
[ "$result" = unchanged ] || restart_if_running "$fcm_ns" notification-service
