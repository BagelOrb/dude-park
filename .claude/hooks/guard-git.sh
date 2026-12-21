#!/bin/bash
# PreToolUse hook: block git commands that bypass the PR workflow or destroy work.
# Adapted from Matt Pocock's git-guardrails skill (MIT).
COMMAND=$(jq -r '.tool_input.command // ""')
block() { echo "BLOCKED by .claude/hooks/guard-git.sh: $1. See docs/development/workflow.md." >&2; exit 2; }

echo "$COMMAND" | grep -qE 'git( -C [^ ]+)?( -c [^ ]+)* push.*(--force|-f\b|--force-with-lease)' && block "no force pushes"
echo "$COMMAND" | grep -qE 'git( -C [^ ]+)?( -c [^ ]+)* push( [^ ]+)* \+' && block "no force pushes"
echo "$COMMAND" | grep -qE 'git( -C [^ ]+)?( -c [^ ]+)* push( [^ ]+)* (origin )?([^ :]*:)?(refs/heads/)?main\b' && block "never push to main; open a PR"
if echo "$COMMAND" | grep -qE 'git( -C [^ ]+)?( -c [^ ]+)* push\s*($|[;&|])' && [ "$(git branch --show-current 2>/dev/null)" = "main" ]; then block "never push to main; open a PR"; fi
echo "$COMMAND" | grep -qE 'git( -C [^ ]+)?( -c [^ ]+)* (reset --hard|clean -[a-z]*f|checkout \.|restore \.)' && block "destructive git command"
echo "$COMMAND" | grep -qE 'gh pr merge' && ! echo "$COMMAND" | grep -q -- '--squash' && block "merge PRs with --squash"
echo "$COMMAND" | grep -qE 'pulls/[0-9]+/merge' && ! echo "$COMMAND" | grep -q 'merge_method=squash' && block "merge PRs with merge_method=squash"
exit 0
