#!/usr/bin/env bash
set -euo pipefail

if (( $# == 0 )); then
    echo "Usage: $0 TOOL_DIRECTORY [REPOSITORY_NAME ...]" >&2
    exit 2
fi

tool_directory=$1
shift
manifest="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)/repositories.tsv"
declare -A requested=()
for name in "$@"; do
    requested["$name"]=1
done

if (( $# > 0 )); then
    for name in "$@"; do
        if ! awk -F '\t' -v name="$name" '$1 == name {found=1} END {exit !found}' "$manifest"; then
            printf 'Unknown repository in manifest: %s\n' "$name" >&2
            exit 2
        fi
    done
fi

mkdir -p -- "$tool_directory"
tool_directory="$(cd -- "$tool_directory" && pwd)"
while IFS=$'\t' read -r name url revision role; do
    [[ $name == \#* || -z $name ]] && continue
    if (( $# > 0 )) && [[ ! ${requested[$name]+selected} ]]; then
        continue
    fi
    target="$tool_directory/$name"
    if [[ -e $target || -L $target ]]; then
        existing=$(git -C "$target" rev-parse HEAD 2>/dev/null || true)
        existing_url=$(git -C "$target" remote get-url origin 2>/dev/null || true)
        if [[ $existing != "$revision" || ${existing_url%.git} != "${url%.git}" || ! -d $target/.git ]]; then
            printf 'Existing path left in place: %s\n' "$target" >&2
            exit 1
        fi
        printf '%s already at %s\n' "$name" "$revision"
        continue
    fi
    printf 'Restoring %s (%s) at %s\n' "$name" "$role" "$revision"
    staging=$(mktemp -d "$tool_directory/.$name.XXXXXX")
    if ! (git -C "$staging" init -q &&
          git -C "$staging" remote add origin "$url" &&
          git -C "$staging" fetch --quiet --depth=1 origin "$revision" &&
          git -C "$staging" checkout --quiet --detach FETCH_HEAD); then
        printf 'Could not restore %s. Partial checkout: %s\n' "$name" "$staging" >&2
        exit 1
    fi
    if [[ $(git -C "$staging" rev-parse HEAD) != "$revision" ]]; then
        printf 'Unexpected checkout revision in %s\n' "$staging" >&2
        exit 1
    fi
    mv -T -- "$staging" "$target"
done < "$manifest"
