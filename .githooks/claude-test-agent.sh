#!/usr/bin/env bash
# Exécuté en arrière-plan par le hook post-commit.
# 1. Demande à l'agent unit-test-writer d'écrire les tests du commit donné.
# 2. Si de nouveaux tests existent et que `./mvnw test` passe, les commite
#    dans un commit séparé marqué [auto-tests].
#
# Variables :
#   CLAUDE_TESTS_AUTOCOMMIT=0  -> laisse les tests dans le working tree sans commiter
#   CLAUDE_TESTS_MODEL=opus    -> change le modèle (par défaut celui de l'agent)

set -u
SHA="$1"
ROOT="$(git rev-parse --show-toplevel)"
cd "$ROOT" || exit 1
GIT_DIR="$(git rev-parse --git-dir)"
LOCK="$GIT_DIR/claude-tests.lock"

echo
echo "===== $(date '+%F %T') : génération de tests pour ${SHA:0:7} ====="

# Une seule exécution à la fois
if ! mkdir "$LOCK" 2>/dev/null; then
  echo "Une autre génération est déjà en cours ($LOCK), abandon."
  exit 0
fi
trap 'rmdir "$LOCK" 2>/dev/null' EXIT

MODEL_ARGS=()
[ -n "${CLAUDE_TESTS_MODEL:-}" ] && MODEL_ARGS=(--model "$CLAUDE_TESTS_MODEL")

claude -p "Écris les tests unitaires du commit $SHA. Couvre tous les cas possibles et toutes les extrémités pour chaque classe de src/main/java modifiée ou ajoutée par ce commit." \
  --agent unit-test-writer \
  "${MODEL_ARGS[@]}" \
  --permission-mode acceptEdits \
  --allowedTools "Read" "Glob" "Grep" "Edit(src/test/**)" \
                 "Bash(./mvnw:*)" "Bash(git show:*)" "Bash(git diff:*)" "Bash(git log:*)" "Bash(git status:*)" \
  --disallowedTools "Edit(src/main/**)"
# Les règles Edit(...) couvrent tous les outils de modification de fichiers (Edit, Write…) :
# des règles Write(...) seraient ignorées.
STATUS=$?
echo "--- agent terminé (code $STATUS)"

if [ -z "$(git status --porcelain -- src/test)" ]; then
  echo "Aucun test ajouté ou modifié."
  exit 0
fi

if [ "${CLAUDE_TESTS_AUTOCOMMIT:-1}" != "1" ]; then
  echo "Tests générés dans le working tree (auto-commit désactivé)."
  exit 0
fi

echo "--- vérification : ./mvnw -q test"
if ! ./mvnw -q test; then
  echo "Les tests ne passent pas : rien n'est commité, vérifie src/test à la main."
  exit 1
fi

git add -- src/test
SKIP_CLAUDE_TESTS=1 git commit -q --only -m "test(auto): tests unitaires pour ${SHA:0:7} [auto-tests]" -- src/test \
  && echo "Tests commités : $(git rev-parse --short HEAD)"
