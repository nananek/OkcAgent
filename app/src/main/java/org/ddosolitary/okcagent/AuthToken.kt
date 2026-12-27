package org.ddosolitary.okcagent

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

object AuthToken {
	const val EXTRA_TOKEN = "org.ddosolitary.okcagent.extra.TOKEN"
	private const val PREF_NAME = "okcagent_auth"
	private const val KEY_TOKEN = "token"

	@Synchronized
	fun getOrCreate(context: Context): String {
		val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
		prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotEmpty() }?.let { return it }
		val bytes = ByteArray(32)
		SecureRandom().nextBytes(bytes)
		val token = Base64.encodeToString(
			bytes,
			Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
		)
		prefs.edit().putString(KEY_TOKEN, token).commit()
		return token
	}

	/** Constant-time comparison of the token sent in a broadcast against the stored token. */
	@Synchronized
	fun verify(context: Context, given: String?): Boolean {
		if (given == null) return false
		val expected = getOrCreate(context)
		return MessageDigest.isEqual(
			given.toByteArray(Charsets.UTF_8),
			expected.toByteArray(Charsets.UTF_8)
		)
	}
}
