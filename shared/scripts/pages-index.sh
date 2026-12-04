#!/usr/bin/env bash
# Writes the index page of the Maven repository on GitHub Pages: every library and its versions, newest first, with the
# Gradle and Maven snippets. Run on the checked-out gh-pages branch after a publish.
#
#   shared/scripts/pages-index.sh <site-dir>      <site-dir>/maven is the repository, <site-dir>/index.html is written
set -euo pipefail

site=${1:?usage: pages-index.sh <site-dir>}
repo="$site/maven"
group_dir="$repo/com/javanix/portal"
[[ -d "$group_dir" ]] || { echo "error: no repository in $repo" >&2; exit 1; }
url=${PAGES_URL:-https://davydov-vyacheslav.github.io/javanix-infrastructure/maven}

{
  cat <<HTML
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Javanix shared Java libraries</title>
<style>body{font:16px/1.5 system-ui,sans-serif;max-width:46rem;margin:2rem auto;padding:0 1rem}code,pre{background:#f2f2f4;padding:.1rem .3rem;border-radius:4px}pre{padding:.6rem;overflow:auto}</style>
</head>
<body>
<h1>Javanix shared Java libraries</h1>
<p>A static Maven repository, published from <a href="https://github.com/davydov-vyacheslav/javanix-infrastructure/tree/main/shared">shared/</a>
of the infrastructure repository. No credentials are needed to read it.</p>
<pre>repositories {
    maven { url = uri("$url") }
}</pre>
<table>
<tr><th align="left">Artifact</th><th align="left">Versions (newest first)</th></tr>
HTML
  for lib in $(ls "$group_dir" | sort); do
    [[ -d "$group_dir/$lib" ]] || continue
    versions=$(ls "$group_dir/$lib" | grep -E '^[0-9]+\.[0-9]+\.[0-9]+' | sort -t. -k1,1nr -k2,2nr -k3,3nr | paste -sd' ' -)
    echo "<tr><td><code>com.javanix.portal:$lib</code></td><td>$versions</td></tr>"
  done
  echo "</table>"
  echo "</body></html>"
} > "$site/index.html"
touch "$site/.nojekyll"
echo "wrote $site/index.html"
