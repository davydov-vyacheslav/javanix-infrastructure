# Release a product

One script releases any product of the portal: it works out the next version and pushes the one thing that starts the
release, in the right repository. Nobody types a version number or a tag by hand.

```sh
scripts/release.sh <product> <major|minor|patch> [-n] [-y]
scripts/release.sh idp patch -n     # dry run: print the plan, change nothing
scripts/release.sh idp minor             # asks "Proceed? [y/N]"
```

`patch` is also accepted as `subminor`. `-y` skips the question, `-n` is the dry run. The repositories are siblings in
one workspace directory (the parent of this repository); `WORKSPACE=/path scripts/release.sh ...` overrides it.

## Products

| Product | Repository | What the script does | What it starts |
|---|---|---|---|
| `idp` | `service-idp` | pushes the annotated tag `vX.Y.Z` | `ci.yml`: image `ghcr.io/<owner>/auth-server:X.Y.Z` and `X.Y`, and the OCI chart `ghcr.io/<owner>/charts/auth-server:X.Y.Z` (the image keeps the name `auth-server`; the product is called after the repository) |
| `rwx` | `service-rwx` | pushes the annotated tag `vX.Y.Z` | `ci.yml` (a caller of `app-ci.yml`): image `ghcr.io/<owner>/rwx:X.Y.Z` and `X.Y` |
| `pinmap` | `service-pinmap` | pushes the annotated tag `vX.Y.Z` | `ci.yml` (a caller of `app-ci.yml`): images `ghcr.io/<owner>/pinmap:X.Y.Z` and `pinmap-tools:X.Y.Z`, and the OCI chart `ghcr.io/<owner>/charts/pinmap:X.Y.Z` |
| `skills` | `service-skills` | pushes the annotated tag `vX.Y.Z` | `ci.yml` (a caller of `app-ci.yml`): image `ghcr.io/<owner>/skills:X.Y.Z` and `X.Y`, and the OCI chart `ghcr.io/<owner>/charts/skills:X.Y.Z` |
| `ui-widgets` | `ui-widgets` | pushes the annotated tag `vX.Y.Z` | `publish.yml`: npm package `@javanix-portal/widgets@X.Y.Z` on GitHub Packages (the repository is `javanix-portal/ui-widgets`; versions up to 0.3.1 are `@davydov-vyacheslav/widgets`) |
| `lib-identity`, `lib-web`, `lib-testkit` | `shared-java-libs` | pushes the annotated tag `identity-vX.Y.Z`, `web-vX.Y.Z` or `testkit-vX.Y.Z` | `publish.yml` of that repository: the Maven artifact `com.javanix.portal:<name>:X.Y.Z` on its GitHub Pages repository (`docs/publishing.md` there) |
| `portal-lib` | `shared-helm-charts` | sets `version` in `charts/portal-lib/Chart.yaml`, commits `release(portal-lib): X.Y.Z`, pushes `main` (add the CHANGELOG entry first) | `publish.yml` of that repository: OCI chart `ghcr.io/<owner>/charts/portal-lib:X.Y.Z` (`docs/publishing.md` there) |

To add a product, add one `case` branch to `product_config` in `scripts/release.sh` (repository, tag prefix or chart
file, a line for the plan) and one row here.

## How the next version is computed

- Current version: the highest plain `X.Y.Z` tag with the product's prefix (`portal-lib`: the number in its
  `Chart.yaml`). Tags of other products and prereleases such as `v0.2.0-rc.1` are ignored, so the prefix is what keeps
  the tags of the products that share a repository (`identity-v*`, `web-v*`, `testkit-v*`) apart. A product with no tag yet starts from `0.0.0`
  (first `minor` gives `0.1.0`).
- `major` gives `X+1.0.0`, `minor` gives `X.Y+1.0`, `patch` gives `X.Y.Z+1`. Before 1.0, use `minor` for a breaking change.
- A prerelease (`-rc.1`) is made by hand: `git tag -a v0.2.0-rc.1 -m ...` and push it. CI publishes it without the `X.Y` tag.

## What the script refuses

The repository must be on `main`, clean, and equal to `origin/main` (the release publishes what is on origin), and the
tag must not exist locally or on origin. Fix the cause and run it again; nothing is half done, because the only
changing step comes last.

## Order for a change that crosses products

1. The shared Java libraries and `portal-lib` first (they are independent of each other; an app that moves to a new library version and to the matching `portal-lib` does both in one step), wait for their workflows (Actions tab, package page, the Pages URL).
2. Bump the dependency `version` in `service-idp/deploy/chart/Chart.yaml` and in `service-rwx/deploy/chart/Chart.yaml` (and the other apps), run `helm dependency update`, commit.
3. Then `idp` and `rwx`. `rwx` needs `@javanix-portal/widgets` at the version in `frontend/package.json`, so release `ui-widgets` before bumping it there.

## After the first release of a package

GitHub, your profile or the organization `javanix-portal`, Packages, the package, Package settings: set **visibility to Public**
(a new package is private, and the cluster then fails with `ImagePullBackOff`; the organization must first allow public packages
under Settings, Packages, Package creation). This holds for the npm package `@javanix-portal/widgets` too: GitHub Packages needs a
token even to read a public npm package, but any token works (the job token of any repository, a `read:packages` PAT locally),
and a private package of the organization could not be granted to repositories of another owner. The version a deployment runs is set in the environment's values
(`image.tag: X.Y.Z`); `sha-<7>` and `edge` tags exist for debugging and are never deployed.
