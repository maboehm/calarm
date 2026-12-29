#!/bin/bash
# Locks down the GitHub repository behind the "origin" remote, stores the signing key, then pushes.
# Safe to run again. Needs gh, logged in with an account that administers the repository.
set -euo pipefail
cd "$(dirname "$0")/.."
[ -f keystore/calarm.jks ] && [ -f keystore/password.txt ] || { echo "keystore/ is missing" >&2; exit 1; }
read -r repo visibility < <(gh repo view "$(git remote get-url origin)" --json nameWithOwner,visibility \
  --jq '"\(.nameWithOwner) \(.visibility | ascii_downcase)"') || true
[ -n "${visibility:-}" ] || { echo "Can't find the repository of the origin remote" >&2; exit 1; }
[ "$visibility" = public ] || { echo "$repo is $visibility. Protecting the signing key needs a public repository or a paid plan" >&2; exit 1; }
echo "Setting up $repo"
put() { gh api --silent -X PUT "repos/$repo/$1" --input -; }

echo "Only GitHub's own actions, only pinned to a commit, read-only by default"
put actions/permissions <<< '{"enabled":true,"allowed_actions":"selected","sha_pinning_required":true}'
put actions/permissions/selected-actions <<< '{"github_owned_allowed":true,"verified_allowed":false,"patterns_allowed":[]}'
put actions/permissions/workflow <<< '{"default_workflow_permissions":"read","can_approve_pull_request_reviews":false}'

echo "Workflows of outside contributors wait for your approval"
put actions/permissions/fork-pr-contributor-approval <<< '{"approval_policy":"all_external_contributors"}'

echo "Signing key: only for v* tags, and only after you approve the release"
reviewers="[{\"type\":\"User\",\"id\":$(gh api user --jq .id)}]"
put environments/release <<< "{\"reviewers\":$reviewers,\"deployment_branch_policy\":{\"protected_branches\":false,\"custom_branch_policies\":true}}"
policies="repos/$repo/environments/release/deployment-branch-policies"
if ! gh api "$policies" --jq '.branch_policies[].name' | grep -qxF 'v*'; then
  gh api --silent "$policies" -f name='v*' -f type=tag
fi
base64 < keystore/calarm.jks | tr -d '\n' | gh secret set KEYSTORE_BASE64 --repo "$repo" --env release
printf %s "$(cat keystore/password.txt)" | gh secret set KEYSTORE_PASSWORD --repo "$repo" --env release

echo "Security alerts for dependencies"
put vulnerability-alerts <<< '{}'

git push -u origin main
echo "Done. Release with: git tag v0.3.3 && git push origin v0.3.3"
