#!/data/data/com.termux/files/usr/bin/bash
# Run in Termux: uploads this project to a private GitHub repo and starts the build.
set -e
cd "$(dirname "$0")"
pkg install -y git gh openssl-tool
gh auth status >/dev/null 2>&1 || gh auth login -h github.com -p https -w -s workflow
gh auth setup-git
ME=$(gh api user -q .login)
ID=$(gh api user -q .id)
REPO="$ME/free-watcher"
[ -d .git ] || git init -b main
git config user.name "$ME"
git config user.email "$ID+$ME@users.noreply.github.com"
git add -A
git commit -m "Free Watcher" || true
gh repo view "$REPO" >/dev/null 2>&1 || gh repo create "$REPO" --private
git remote get-url origin >/dev/null 2>&1 || git remote add origin "https://github.com/$REPO.git"
# Create your own signing key once, stored only as GitHub secrets, so updates install over old versions.
if ! gh secret list -R "$REPO" | grep -q KEY_STORE; then
  D=$(mktemp -d)
  PASS=$(openssl rand -hex 16)
  openssl req -x509 -newkey rsa:2048 -nodes -days 10000 -subj "/CN=FreeWatcher" -keyout "$D/key.pem" -out "$D/cert.pem"
  openssl pkcs12 -export -inkey "$D/key.pem" -in "$D/cert.pem" -name freewatcher -passout "pass:$PASS" -out "$D/key.p12"
  printf %s "$PASS" | gh secret set KEY_PASS -R "$REPO"
  base64 "$D/key.p12" | gh secret set KEY_STORE -R "$REPO"
  rm -rf "$D"
fi
git push -u origin main
echo "Building. In a few minutes, download the APK from https://github.com/$REPO/releases"
