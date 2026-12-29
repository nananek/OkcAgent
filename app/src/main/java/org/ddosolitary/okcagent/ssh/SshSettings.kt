package org.ddosolitary.okcagent.ssh

import android.content.Context
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.ddosolitary.okcagent.R

object SshSettings {
	private val json = Json { ignoreUnknownKeys = true }
	private val lastUsedSerializer = MapSerializer(String.serializer(), Long.serializer())

	private fun pref(context: Context) =
		context.getSharedPreferences(context.getString(R.string.pref_main), Context.MODE_PRIVATE)

	fun isLruSortEnabled(context: Context): Boolean =
		pref(context).getBoolean(context.getString(R.string.key_ssh_lru_sort), true)

	fun setLruSortEnabled(context: Context, enabled: Boolean) {
		pref(context).edit()
			.putBoolean(context.getString(R.string.key_ssh_lru_sort), enabled)
			.apply()
	}

	fun getKeyLastUsed(context: Context): Map<String, Long> {
		val text = pref(context).getString(context.getString(R.string.key_ssh_key_last_used), null)
			?: return emptyMap()
		return decodeLastUsed(text)
	}

	fun getLastTokenSerial(context: Context): String =
		pref(context).getString(context.getString(R.string.key_ssh_last_token_serial), "") ?: ""

	fun setLastTokenSerial(context: Context, serial: String) {
		val trimmed = serial.trim()
		if (trimmed.isEmpty()) return
		pref(context).edit()
			.putString(context.getString(R.string.key_ssh_last_token_serial), trimmed)
			.apply()
	}

	@Synchronized
	fun recordKeyUsed(context: Context, keyId: String, timestamp: Long = System.currentTimeMillis()) {
		val updated = SshAgentPolicy.updateLastUsed(getKeyLastUsed(context), keyId, timestamp)
		pref(context).edit()
			.putString(context.getString(R.string.key_ssh_key_last_used), encodeLastUsed(updated))
			.apply()
	}

	internal fun decodeLastUsed(text: String): Map<String, Long> = try {
		json.decodeFromString(lastUsedSerializer, text)
	} catch (_: Exception) {
		emptyMap()
	}

	internal fun encodeLastUsed(map: Map<String, Long>): String =
		json.encodeToString(lastUsedSerializer, map)
}
