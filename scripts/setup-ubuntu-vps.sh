#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'EOF'
Usage:
  bash scripts/setup-ubuntu-vps.sh [options]

Options:
  --ssh-key-comment COMMENT   Comment for the generated GitHub SSH key.
                              Default: "github-<hostname>"
  --ssh-key-path PATH         Private key path. Default: ~/.ssh/id_ed25519_github
  --java-id ID                SDKMAN Java candidate id. Default: 25.0.2-tem
  --skip-ssh-key              Skip SSH key generation.
  -h, --help                  Show this help.

The script:
  - installs git, python3, curl, tmux and SSH client tools
  - installs Docker Engine with the Docker Compose plugin using Docker's official APT repository
  - installs k6 from the official APT repository
  - installs SDKMAN and Java 25 (Temurin by default)
  - generates an SSH key for GitHub and prints the public key

Run it as a regular user with sudo access on Ubuntu 22.04/24.04.
EOF
}

log() {
  printf '[setup] %s\n' "$*"
}

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Required command not found: $1" >&2
    exit 1
  fi
}

load_sdkman() {
  local restore_nounset="false"

  case "$-" in
    *u*)
      restore_nounset="true"
      set +u
      ;;
  esac

  # shellcheck disable=SC1090
  source "${HOME}/.sdkman/bin/sdkman-init.sh"

  if [[ "$restore_nounset" == "true" ]]; then
    set -u
  fi
}

sdkman() {
  local restore_nounset="false"

  case "$-" in
    *u*)
      restore_nounset="true"
      set +u
      ;;
  esac

  sdk "$@"
  local exit_code="$?"

  if [[ "$restore_nounset" == "true" ]]; then
    set -u
  fi

  return "$exit_code"
}

ensure_not_root() {
  if [[ "${EUID}" -eq 0 ]]; then
    echo "Run this script as a regular user with sudo access, not as root." >&2
    exit 1
  fi
}

ensure_ubuntu() {
  if [[ ! -f /etc/os-release ]]; then
    echo "Unsupported system: /etc/os-release not found." >&2
    exit 1
  fi

  # shellcheck disable=SC1091
  source /etc/os-release
  if [[ "${ID:-}" != "ubuntu" ]]; then
    echo "Unsupported system: expected Ubuntu, got '${ID:-unknown}'." >&2
    exit 1
  fi
}

ensure_sudo() {
  require_command sudo
  sudo -v
}

install_base_packages() {
  log "Installing base packages"
  sudo apt-get update
  sudo apt-get install -y \
    ca-certificates \
    curl \
    git \
    gnupg \
    openssh-client \
    python3 \
    tmux \
    unzip \
    zip
}

remove_conflicting_docker_packages() {
  log "Removing conflicting Docker packages if present"

  local packages=(
    docker.io
    docker-compose
    docker-compose-v2
    docker-doc
    podman-docker
    containerd
    runc
  )
  local installed_packages=()
  local pkg

  for pkg in "${packages[@]}"; do
    if dpkg -s "$pkg" >/dev/null 2>&1; then
      installed_packages+=("$pkg")
    fi
  done

  if [[ "${#installed_packages[@]}" -gt 0 ]]; then
    sudo apt-get remove -y "${installed_packages[@]}"
  fi
}

install_docker() {
  log "Installing Docker Engine and Docker Compose plugin"
  remove_conflicting_docker_packages

  sudo install -m 0755 -d /etc/apt/keyrings
  if [[ ! -f /etc/apt/keyrings/docker.asc ]]; then
    sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
  fi
  sudo chmod a+r /etc/apt/keyrings/docker.asc

  # shellcheck disable=SC1091
  source /etc/os-release
  sudo tee /etc/apt/sources.list.d/docker.sources >/dev/null <<EOF
Types: deb
URIs: https://download.docker.com/linux/ubuntu
Suites: ${UBUNTU_CODENAME:-$VERSION_CODENAME}
Components: stable
Architectures: $(dpkg --print-architecture)
Signed-By: /etc/apt/keyrings/docker.asc
EOF

  sudo apt-get update
  sudo apt-get install -y \
    containerd.io \
    docker-buildx-plugin \
    docker-ce \
    docker-ce-cli \
    docker-compose-plugin

  sudo systemctl enable --now docker
  sudo usermod -aG docker "$USER"

  log "Verifying Docker installation with hello-world"
  sudo docker run --pull always hello-world >/dev/null
}

install_k6() {
  log "Installing k6"

  sudo apt-get update
  sudo apt-get install -y ca-certificates gnupg curl

  sudo rm -f /usr/share/keyrings/k6-archive-keyring.gpg
  curl -fsSL https://dl.k6.io/key.gpg | gpg --dearmor | sudo tee /usr/share/keyrings/k6-archive-keyring.gpg >/dev/null

  echo "deb [signed-by=/usr/share/keyrings/k6-archive-keyring.gpg] https://dl.k6.io/deb stable main" \
    | sudo tee /etc/apt/sources.list.d/k6.list >/dev/null

  sudo apt-get update
  sudo apt-get install -y k6
}

install_sdkman() {
  if [[ -s "${HOME}/.sdkman/bin/sdkman-init.sh" ]]; then
    log "SDKMAN already installed"
    return
  fi

  log "Installing SDKMAN"
  curl -s "https://get.sdkman.io?ci=true&rcupdate=true" | bash
}

install_java() {
  local java_id="$1"

  log "Installing Java via SDKMAN ($java_id)"
  load_sdkman

  if sdkman current java 2>/dev/null | grep -Fq "$java_id"; then
    log "Java $java_id already set as current"
    return
  fi

  if sdkman install java "$java_id" <<<'y'; then
    return
  fi

  echo "Java candidate '$java_id' could not be installed by SDKMAN." >&2
  echo "Run 'set +u; source \"\$HOME/.sdkman/bin/sdkman-init.sh\"; sdk list java | grep tem' and choose a valid id." >&2
  exit 1
}

generate_ssh_key() {
  local ssh_key_path="$1"
  local ssh_key_comment="$2"

  mkdir -p "$(dirname "$ssh_key_path")"
  chmod 700 "$(dirname "$ssh_key_path")"

  if [[ -f "$ssh_key_path" ]]; then
    log "SSH key already exists at $ssh_key_path"
  else
    log "Generating GitHub SSH key at $ssh_key_path"
    ssh-keygen -t ed25519 -C "$ssh_key_comment" -f "$ssh_key_path" -N ""
  fi

  printf '\nGitHub SSH public key (%s.pub):\n' "$ssh_key_path"
  cat "${ssh_key_path}.pub"
  printf '\n\nPaste the public key above into:\n'
  printf 'GitHub -> Settings -> SSH and GPG keys -> New SSH key\n'
}

print_versions() {
  log "Installed tool versions"
  git --version
  python3 --version
  curl --version | head -n 1
  docker --version
  docker compose version
  k6 version

  load_sdkman
  java -version
}

print_next_steps() {
  cat <<'EOF'

Next steps:
1. Log out and back in, or start a new shell, so docker group membership is applied.
2. Add the SSH public key above to GitHub.
3. Test GitHub SSH access:
   ssh -T git@github.com
4. Clone the repo or pull the latest changes.
5. Log in to GHCR on the VPS if you want to pull private images:
   echo "$CR_PAT" | docker login ghcr.io -u <github-login> --password-stdin
EOF
}

ssh_key_comment="github-$(hostname -s 2>/dev/null || hostname)"
ssh_key_path="${HOME}/.ssh/id_ed25519_github"
java_id="25.0.2-tem"
skip_ssh_key="false"

while (($# > 0)); do
  case "$1" in
    --ssh-key-comment)
      ssh_key_comment="$2"
      shift 2
      ;;
    --ssh-key-path)
      ssh_key_path="$2"
      shift 2
      ;;
    --java-id)
      java_id="$2"
      shift 2
      ;;
    --skip-ssh-key)
      skip_ssh_key="true"
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Unknown argument: $1" >&2
      usage
      exit 1
      ;;
  esac
done

ensure_not_root
ensure_ubuntu
ensure_sudo
install_base_packages
install_docker
install_k6
install_sdkman
install_java "$java_id"

if [[ "$skip_ssh_key" != "true" ]]; then
  generate_ssh_key "$ssh_key_path" "$ssh_key_comment"
fi

print_versions
print_next_steps
