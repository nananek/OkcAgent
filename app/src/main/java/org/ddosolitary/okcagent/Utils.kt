package org.ddosolitary.okcagent

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

private val NOTIFICATION_ID_COUNTER = AtomicInteger(100000)

fun showError(context: Context, msg: String) {
	if (context is Activity) {
		context.startActivity(Intent(context, ErrorDialogActivity::class.java).apply {
			flags = Intent.FLAG_ACTIVITY_NEW_TASK
			putExtra(ErrorDialogActivity.EXTRA_ERROR_MESSAGE, msg)
		})
	} else {
		val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			mgr.createNotificationChannel(
				NotificationChannel(
					context.getString(R.string.channel_id_error),
					context.getString(R.string.channel_error),
					NotificationManager.IMPORTANCE_HIGH
				)
			)
		}
		val notification = NotificationCompat.Builder(context, context.getString(R.string.channel_id_error))
			.setPriority(NotificationCompat.PRIORITY_HIGH)
			.setSmallIcon(R.drawable.ic_error)
			.setContentTitle(context.getString(R.string.text_error))
			.setContentText(msg)
			.setStyle(NotificationCompat.BigTextStyle().bigText(msg))
			.build()
		mgr.notify(NOTIFICATION_ID_COUNTER.getAndIncrement(), notification)
	}
}

fun showError(context: Context, resId: Int) = showError(context, context.getString(resId))

/**
 * On Android 14+, getSentFromUid()/getSentFromPackage() are populated only when the sender opts
 * into shareIdentity in BroadcastOptions. `am broadcast` (used by okc-ssh-agent/okc-gpg) does not
 * set shareIdentity, so those broadcasts arrive with INVALID_UID/null and must be allowed for
 * compatibility. This check therefore only rejects senders that explicitly share identity and are
 * not Termux; it is not a complete authentication boundary on API < 34 or for non-sharing senders.
 */
fun isTrustedTermuxSender(context: Context, receiver: BroadcastReceiver): Boolean {
	if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
	val sentFromUid = receiver.sentFromUid
	val sentFromPackage = receiver.sentFromPackage
	if (sentFromUid == Process.INVALID_UID) {
		Log.i("OkcAgent", "Allowing broadcast without shared sender identity (e.g. am broadcast)")
		return true
	}
	val termuxUid = try {
		context.packageManager.getPackageUid(TermuxSetup.PACKAGE, 0)
	} catch (_: PackageManager.NameNotFoundException) {
		Log.w("OkcAgent", "Rejecting broadcast because ${TermuxSetup.PACKAGE} is not installed")
		return false
	}
	if (sentFromUid != termuxUid || sentFromPackage != TermuxSetup.PACKAGE) {
		Log.w(
			"OkcAgent",
			"Rejecting broadcast from package=$sentFromPackage uid=$sentFromUid " +
				"(expected ${TermuxSetup.PACKAGE} uid=$termuxUid)"
		)
		return false
	}
	return true
}

/**
 * Starts an agent service in the foreground. Since Android 12 this may be refused when the app
 * is in the background and is not exempt (e.g. battery optimization is still enabled for it).
 */
fun startAgentService(context: Context, intent: Intent) {
	try {
		ContextCompat.startForegroundService(context, intent)
	} catch (e: IllegalStateException) {
		Log.e("OkcAgent", "Failed to start agent service", e)
		showError(context, R.string.error_fgs_not_allowed)
	}
}

fun writeString(output: OutputStream, str: String) {
	val strBuf = str.toByteArray(Charsets.UTF_8)
	val len = minOf(strBuf.size, UShort.MAX_VALUE.toInt()).toUShort()
	val lenBuf = ByteBuffer.allocate(Short.SIZE_BYTES).apply {
		order(ByteOrder.BIG_ENDIAN)
		putShort(len.toShort())
	}.array()
	output.write(lenBuf)
	output.write(strBuf)
	output.flush()
}

fun readExact(stream: InputStream, size: Int): ByteArray? {
	val buf = ByteArray(size)
	var off = 0
	while (off < size) {
		val cnt = stream.read(buf, off, size - off)
		if (cnt == -1) {
			if (off == 0) return null
			else throw EOFException()
		}
		off += cnt
	}
	return buf
}
