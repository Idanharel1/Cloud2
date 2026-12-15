# Loads .env literally (values like RUNS=a;b are not split by the shell). Skips blank lines, comments and
# lines without a valid NAME=value; trims spaces around names and values. Used by entrypoint.sh and tools/.
load_env() {
  [ -f "${1:-.env}" ] || return 0
  local line key val
  while IFS= read -r line || [ -n "$line" ]; do
    line="${line%$'\r'}"
    case "$line" in *=*) ;; *) continue ;; esac
    key="$(printf '%s' "${line%%=*}" | tr -d ' \t')"
    case "$key" in ''|'#'*|[0-9]*|*[!A-Za-z0-9_]*) continue ;; esac
    val="$(printf '%s' "${line#*=}" | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//')"
    val="${val%\"}"; val="${val#\"}"
    export "$key=$val"
  done < "${1:-.env}"
}
