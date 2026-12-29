#!/bin/bash
# One-time setup: creates the GitHub repository, locks it down, stores the signing key, then pushes.
# Usage: scripts/github-setup.sh <owner/name> <public|private>      Needs gh, logged in with your account.
set -euo pipefail
cd "$(dirname "$0")/.."
repo=${1:?owner/name missing}; visibility=${2:?public or private missing}
put() { gh api --silent -X PUT "repos/$repo/$1" --input -; }

gh repo create "$repo" "--$visibility" --source . --remote origin

echo "Only GitHub's own actions, only pinned to a commit, read-only by default"
put actions/permissions <<< '{"enabled":true,"allowed_actions":"selected","sha_pinning_required":true}'
put actions/permissions/selected-actions <<< '{"github_owned_allowed":true,"verified_allowed":false,"patterns_allowed":[]}'
put actions/permissions/workflow <<< '{"default_workflow_permissions":"read","can_approve_pull_request_reviews":false}'

if [ "$visibility" = public ]; then
  echo "Workflows of outside contributors wait for your approval"
  put actions/permissions/fork-pr-contributor-approval <<< '{"approval_policy":"all_external_contributors"}'
  reviewers="[{\"type\":\"User\",\"id\":$(gh api user --jq .id)}]"
else
  reviewers=null # approval rules for private repositories need a paid plan
fi

echo "Signing key: only for v* tags, and only after you approve the release"
put environments/release <<< "{\"reviewers\":$reviewers,\"deployment_branch_policy\":{\"protected_branches\":false,\"custom_branch_policies\":true}}"
gh api --silent "repos/$repo/environments/release/deployment-branch-policies" -f name='v*' -f type=tag
base64 < keystore/calarm.jks | tr -d '\n' | gh secret set KEYSTORE_BASE64 --repo "$repo" --env release
printf %s "$(cat keystore/password.txt)" | gh secret set KEYSTORE_PASSWORD --repo "$repo" --env release

echo "Security alerts for dependencies"
put vulnerability-alerts <<< '{}'

git push -u origin main
echo "Done. Release with: git tag v0.3.3 && git push origin v0.3.3"
