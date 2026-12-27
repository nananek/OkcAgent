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

This project consists of two components: the OkcAgent app, and command line utilities to be used in the Termux shell. You need to install both of them to make it work.

### The OkcAgent app

- Stable releases
  - [GitHub Releases](https://github.com/DDoSolitary/OkcAgent/releases)
  - [Self-hosted F-Droid repository](https://nananek.github.io/OkcAgent/) (add this URL in the F-Droid client)
  - [F-Droid](https://f-droid.org/packages/org.ddosolitary.okcagent/)
  - <del>[Google Play Store](https://play.google.com/store/apps/details?id=org.ddosolitary.okcagent)</del>  
    The app has been removed from Play Store because Google requires a privacy policy and I don't know how to create one. Any help is welcome.
- [Dev releases](https://ddosolitary-builds.sourceforge.io/OkcAgent/)

### Command line utilities

- Stable releases
  - Termux package: `pkg install okc-agents`
  - [GitHub Releases](https://github.com/DDoSolitary/okc-agents/releases)
- [Dev releases](https://ddosolitary-builds.sourceforge.io/okc-agents/)

## How to use

1. Install OpenKeychain, Termux and the necessary components mentioned above.
2. Open the app and configure the keys to be used for crypto operations.
3. Use the command line utilities.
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

This app is available in Play Store at the price of $1. I didn't intend to make profit from this project and simply consider it as a way of donation. If you don't want to pay, you can always download the dev releases for free using the links mentioned above, or even build the app from its source code. However, please note that the APK files from these two sources are signed with different keys, which means that you have to uninstall the existing app first if you want to switch between them.

## Self-hosted F-Droid repository

The workflow runs when a GitHub Release is published (not on tag push). For example, create a Release with:

```bash
gh release create v0.3.1 --generate-notes
```

On `release` (`published`), the CI builds the signed release APK, attaches it to the existing GitHub Release, and generates a self-hosted F-Droid repository (signed index and APKs). The repository is deployed to GitHub Pages via GitHub Actions, with the F-Droid repository at the site root. The F-Droid client repository URL is:

<https://nananek.github.io/OkcAgent/>

GitHub Pages must be configured with the source set to "GitHub Actions" (not a branch). The workflow runs `actions/configure-pages` with enablement enabled, so Pages can also be enabled automatically if the token has permission to do so.

To enable publishing, configure the following repository secrets:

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

In the repository settings, set GitHub Pages source to "GitHub Actions". F-Droid metadata and signing configuration are stored in [`fdroid/`](fdroid/); the keystores and passwords are only restored from the secrets at CI time.
