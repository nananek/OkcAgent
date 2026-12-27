package org.ddosolitary.okcagent

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * Installs the okc-agents command line tools in Termux and makes ~/.bashrc start okc-ssh-agent.
 * The script is idempotent so it can safely be run more than once.
 */
object TermuxSetup {
	const val PACKAGE = "com.termux"
	const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"

	private const val RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
	private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
	private const val EXTRA_PATH = "com.termux.RUN_COMMAND_PATH"
	private const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
	private const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
	private const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
	private const val SESSION_ACTION_SWITCH_AND_OPEN = "0"
	private const val BASH_PATH = "/data/data/com.termux/files/usr/bin/bash"
	private const val MARKER = "# >>> OkcAgent: start okc-ssh-agent >>>"

	fun script(context: Context): String {
		val token = AuthToken.getOrCreate(context)
		return """
			set -e
			pkg uninstall -y okc-agents 2>/dev/null || true
			umask 077
			mkdir -p "${'$'}HOME/.config/okcagent"
			printf '%s' '$token' > "${'$'}HOME/.config/okcagent/token"
			chmod 600 "${'$'}HOME/.config/okcagent/token"
			case "${'$'}(uname -m)" in
				aarch64|x86_64)
					arch="${'$'}(uname -m)"
					;;
				*)
					echo 'OkcAgent: unsupported architecture' >&2
					exit 1
					;;
			esac
			pkgfile="${'$'}PREFIX/tmp/okc-agents-0.2.0-${'$'}arch.tar.gz"
			curl -fsSL "https://nananek.github.io/OkcAgent/pkg/okc-agents-0.2.0-${'$'}arch.tar.gz" -o "${'$'}pkgfile"
			tar -xzf "${'$'}pkgfile" -C "${'$'}PREFIX/bin"
			chmod 755 "${'$'}PREFIX/bin/okc-ssh-agent" "${'$'}PREFIX/bin/okc-gpg"
			rm -f "${'$'}pkgfile"
			grep -qF '$MARKER' ~/.bashrc 2>/dev/null || cat >> ~/.bashrc <<'OKC_EOF'

			$MARKER
			if ! pgrep okc-ssh-agent > /dev/null; then
				okc-ssh-agent > "${'$'}PREFIX/tmp/okc-ssh-agent.env"
			fi
			source "${'$'}PREFIX/tmp/okc-ssh-agent.env"
			# <<< OkcAgent <<<
			OKC_EOF
			echo 'OkcAgent: setup done. Open a new Termux session to start okc-ssh-agent.'
		""".trimIndent()
	}

	fun isInstalled(context: Context): Boolean = try {
		context.packageManager.getPackageInfo(PACKAGE, 0)
		true
	} catch (_: PackageManager.NameNotFoundException) {
		false
	}

	/** Runs the setup in a new foreground Termux session. Requires [PERMISSION_RUN_COMMAND]. */
	fun run(context: Context) {
		val intent = Intent(ACTION_RUN_COMMAND).apply {
			setClassName(PACKAGE, RUN_COMMAND_SERVICE)
			putExtra(EXTRA_PATH, BASH_PATH)
			putExtra(EXTRA_ARGUMENTS, arrayOf("-c", script(context)))
			putExtra(EXTRA_BACKGROUND, false)
			putExtra(EXTRA_SESSION_ACTION, SESSION_ACTION_SWITCH_AND_OPEN)
		}
		context.startService(intent)
	}

	/** Copies the setup script to the clipboard and opens Termux so the user can paste it. */
	fun copyAndOpen(context: Context) {
		val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
		clipboard.setPrimaryClip(ClipData.newPlainText("okc-agents setup", script(context)))
		context.packageManager.getLaunchIntentForPackage(PACKAGE)?.let {
			context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
		}
	}
}
