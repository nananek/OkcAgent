# OkcAgent

![Build status](https://github.com/DDoSolitary/OkcAgent/workflows/.github/workflows/build.yml/badge.svg)

A utility that makes OpenKeychain available in your Termux shell.

## Features

This tool acts as a bridge/proxy between Termux and OpenKeychain, enabling you to perform crypto operations in Termux using your keys stored in OpenKeychain, like:

- authenticate SSH connections
- sign/verify/encrypt/decrypt messages

This tool implements the existing protocols in this field so you can seamlessly integrate it with other command line utilities like `ssh` and `git`.

## Demonstration

![](https://i.ibb.co/zG8Mq9Q/okc-ssh-agent.gif)
![](https://i.ibb.co/X2PFCDm/okc-gpg.gif)

## Install

This fork has two components: the OkcAgent app and the command line utilities for the Termux shell. Both are needed.

### 1. The OkcAgent app

The app is distributed through this fork's self-hosted F-Droid repository on GitHub Pages.

1. In F-Droid, open **Settings → Repositories → +** and add this URL:
   <https://nananek.github.io/OkcAgent/repo>
   (or scan the QR code below, which encodes the same URL)
2. Refresh the repository list and install **OkcAgent** (`org.ddosolitary.okcagent`).

<a href="https://nananek.github.io/OkcAgent/repo">
<img src="docs/fdroid-repo-qr.png" alt="QR code: self-hosted F-Droid repository https://nananek.github.io/OkcAgent/repo" width="180"/></a>

You can also download the signed APK directly from this fork's [GitHub Releases](https://github.com/nananek/OkcAgent/releases) (attached as `OkcAgent.apk` to each release).

The APK from this repository is signed with the fork's own key, different from the upstream F-Droid build. To switch from another build, uninstall it first (the package name is the same, `org.ddosolitary.okcagent`).

### 2. Command line utilities (Termux)

Tap **Set up Termux** in the app, then choose one of:

- **Run in Termux**: needs `allow-external-apps = true` in `~/.termux/termux.properties` and `termux-reload-settings` afterwards; grant the Termux permission prompt when asked.
- **Copy & open Termux**: copies the same setup script to the clipboard so you can paste it into Termux.

Either way the setup script is idempotent and does the following:

- removes the incompatible old Termux package `okc-agents` (`pkg uninstall okc-agents`),
- writes the shared authentication token to `~/.config/okcagent/token` (mode `0600`),
- downloads `okc-agents` 0.2.2 for `aarch64` or `x86_64` from <https://nananek.github.io/OkcAgent/pkg/> (`okc-agents-0.2.2-<arch>.tar.gz`) and extracts `okc-ssh-agent` and `okc-gpg` into `$PREFIX/bin`,
- appends a block to `~/.bashrc` that starts `okc-ssh-agent` when a shell opens.

To install the command line tools by hand instead, run in Termux:

```bash
arch=$(uname -m)  # aarch64 or x86_64
curl -fsSL "https://nananek.github.io/OkcAgent/pkg/okc-agents-0.2.2-${arch}.tar.gz" -o "$PREFIX/tmp/okc-agents.tar.gz"
tar -xzf "$PREFIX/tmp/okc-agents.tar.gz" -C "$PREFIX/bin"
chmod 755 "$PREFIX/bin/okc-ssh-agent" "$PREFIX/bin/okc-gpg"
```

and write the token (`~/.config/okcagent/token`, mode `0600`) from **Copy auth token** in the app, or set `OKC_AGENT_TOKEN` in the environment.

Notes:

- The old Termux package `okc-agents` v0.1.2 from `pkg install okc-agents` does not support the shared token and does not work with this app version.
- The source is vendored under [`okc-agents/`](okc-agents/) (MIT, modified from DDoSolitary/okc-agents for shared-token support).

## How to use

1. Install OpenKeychain, Termux and the necessary components mentioned above (the app requires Termux and OpenKeychain with the keys you want to use).
2. Open the app and configure the keys to be used for crypto operations.
3. Use **Set up Termux** in the app to write the token and install the updated `okc-agents` tools. To check the token manually, tap **Copy auth token** in the app to copy it to the clipboard.
4. Use the command line utilities.
    - `okc-ssh-agent` acts as an SSH agent. You can use `okc-ssh-agent` as `ssh-agent`, just `eval $(okc-ssh-agent)`, it will set `SSH_AUTH_SOCK` to that path to inform programs like `ssh` to connect to it.
    - `okc-gpg` supports a limited set of GPG options so you can use it to perform some crypto operations. Read [GpgArguments.kt](https://github.com/DDoSolitary/OkcAgent/blob/master/app/src/main/java/org/ddosolitary/okcagent/gpg/GpgArguments.kt) for a complete list of supported options.

### Starting okc-ssh-agent automatically

Like the normal `ssh-agent`, `okc-ssh-agent` needs to be started first to allow SSH clients to connect to it, and it will be handy to have it started automatically. You can put some startup script in `~/.bashrc` or `~/.profile` to start the agent when you open a new shell.

For v0.1.1 and earlier versions (of the command line tools, not the OkcAgent app), you need to spefify socket path as its first argument. Take a look at [this issue](https://github.com/DDoSolitary/okc-agents/issues/2) for details.

Starting from v0.1.2, `okc-ssh-agent` supports most command line options of `ssh-agent`, so you can use the same script for `ssh-agent` to start `okc-ssh-agent`. For example, the following script will start `okc-ssh-agent` if there isn't one already running and then setup environment variables.

```bash
if ! pgrep okc-ssh-agent > /dev/null; then
	okc-ssh-agent > "$PREFIX/tmp/okc-ssh-agent.env"
fi
source "$PREFIX/tmp/okc-ssh-agent.env"
```

Or you can just add the following line to start it:

```bash
eval $(okc-ssh-agent)
```

## Notes about the app

This fork is distributed through the self-hosted F-Droid repository and GitHub Releases listed above. The upstream app used to be sold on Play Store at the price of $1 and is no longer listed there; APKs from the upstream F-Droid and from this fork are signed with different keys, which means that you have to uninstall the existing app first if you want to switch between them.

## Security notes

- The app generates a 32-byte random token encoded as Base64 URL-safe without padding (43 characters) and stores it in its private SharedPreferences (`okcagent_auth`, key `token`). The Termux setup writes the same token to `~/.config/okcagent/token` with mode `0600`. `okc-agents` reads `OKC_AGENT_TOKEN` if set, otherwise `~/.config/okcagent/token`.
- The exported `SshProxyReceiver` and `GpgProxyReceiver` require the token in the explicit broadcast extra `org.ddosolitary.okcagent.extra.TOKEN`. Broadcasts without a token or with a mismatched token are rejected (logged with `Log.w`, no error dialog). The token is compared in constant time with `MessageDigest.isEqual`.
- Requests must also include the protocol version extra (`EXTRA_SSH_PROTO_VER` for SSH, `EXTRA_GPG_PROTO_VER` for GPG); requests without it are ignored.
- Android Auto Backup is disabled (`android:allowBackup="false"`), and temporary GPG input files are kept under the app's `noBackupFilesDir` and cleaned up on service startup and shutdown.

## Self-hosted F-Droid repository

The workflow runs when a GitHub Release is published (not on tag push). Release tags must start with `v` followed by a digit (matching `^v[0-9]`); other tags fail the release job. For example, create a Release with:

```bash
gh release create v0.3.2 --generate-notes
```

On `release` (`published`), the CI builds the signed release APK, attaches it to the existing GitHub Release as `OkcAgent.apk`, and generates a self-hosted F-Droid repository (signed index and APKs). The repository is deployed to GitHub Pages via GitHub Actions, with the F-Droid repository under `/repo/` on the site and the prebuilt `okc-agents` tarballs under `/pkg/`. The URLs are:

- F-Droid repository: <https://nananek.github.io/OkcAgent/repo>
- okc-agents packages: <https://nananek.github.io/OkcAgent/pkg/>

QR code for the F-Droid repository URL ([`docs/fdroid-repo-qr.png`](docs/fdroid-repo-qr.png)):

<a href="https://nananek.github.io/OkcAgent/repo">
<img src="docs/fdroid-repo-qr.png" alt="QR code: https://nananek.github.io/OkcAgent/repo" width="180"/></a>

The workflow does not enable or reconfigure GitHub Pages automatically. Set it up manually once:

1. Open **Settings → Pages** and set **Source** to **GitHub Actions** (not a branch).
2. Make sure a legacy `gh-pages` branch is not left behind serving an old index.

The workflow pins all GitHub Actions to commit SHAs and installs the fixed `fdroidserver==2.4.6` via pip (using `--break-system-packages` on `ubuntu-latest`) instead of the unversioned `apt` package.

All signing secrets must be stored as **environment secrets** for the `release` environment (not as repository secrets). `FDROID_KEY_ALIAS` is used as fdroidserver's `repo_keyalias` (the signing key alias in the F-Droid keystore). Configure the following secrets:

| Secret | Purpose |
| --- | --- |
| `OKC_KEYSTORE_BASE64` | Base64-encoded keystore used to sign the release APK |
| `OKC_KEYSTORE_PASSWORD` | Password for the release keystore |
| `OKC_KEY_ALIAS` | Key alias in the release keystore |
| `OKC_KEY_PASSWORD` | Key password for the release key |
| `FDROID_KEYSTORE_BASE64` | Base64-encoded keystore used to sign the F-Droid index |
| `FDROID_KEYSTORE_PASSWORD` | Password for the F-Droid keystore |
| `FDROID_KEY_ALIAS` | Key alias in the F-Droid keystore |
| `FDROID_KEY_PASSWORD` | Key password for the F-Droid key |

Then configure protection for both the `release` and `github-pages` environments:

- Enable **Required reviewers** (at least one reviewer).
- Under **Deployment branches and tags**, allow only the `master` branch and tags matching `v*`.

The release and F-Droid generation jobs use the `release` environment and its secrets; the Pages deploy job uses the `github-pages` environment and has no signing secrets. F-Droid metadata and signing configuration are stored in [`fdroid/`](fdroid/); keystores and passwords are only restored from the secrets at CI time, created with `umask 077` / `chmod 600`, and removed when the step exits.

## Upstream update monitoring

The [`upstream-check`](.github/workflows/upstream-check.yml) workflow runs weekly (Monday 09:00 JST) and on manual dispatch, using [nvchecker](https://github.com/nvchecker/nvchecker) with [`.github/nvchecker.toml`](.github/nvchecker.toml) to monitor the `master` tip of three upstreams: `DDoSolitary/okc-agents` (vendored CLI), `DDoSolitary/OkcAgent` (app upstream), and `cyrinux/OkcAgent` (app fork). [`.github/upstream-known.json`](.github/upstream-known.json) records the currently known commit for each entry; when any upstream commit differs, the workflow opens one issue per changed entry with current/latest commits, a compare URL, and update steps (skipping entries that already have an open issue with `<name> upstream update` in the title). GitHub Issues must be enabled for the repository (**Settings → Features → Issues**); the workflow fails with an explicit message if issues are disabled.
