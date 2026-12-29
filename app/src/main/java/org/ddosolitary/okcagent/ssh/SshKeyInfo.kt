package org.ddosolitary.okcagent.ssh

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.ddosolitary.okcagent.R

@Serializable
data class SshKeyInfo(
	val id: String,
	val description: String = "",
	val tokenSerial: String = "",
	val nickname: String = ""
) {
	companion object {
		private val json = Json { ignoreUnknownKeys = true }

		fun decode(jsonText: String): List<SshKeyInfo> =
			json.decodeFromString(ListSerializer(serializer()), jsonText)

		fun encode(list: List<SshKeyInfo>): String =
			json.encodeToString(ListSerializer(serializer()), list)

		fun load(context: Context): List<SshKeyInfo> {
			val pref = context.getSharedPreferences(context.getString(R.string.pref_main), Context.MODE_PRIVATE)
			val jsonText = pref.getString(context.getString(R.string.key_ssh_keys), null) ?: "[]"
			return decode(jsonText)
		}

		fun save(list: List<SshKeyInfo>, context: Context) {
			val pref = context.getSharedPreferences(context.getString(R.string.pref_main), Context.MODE_PRIVATE)
			val jsonText = encode(list)
			pref.edit().apply {
				putString(context.getString(R.string.key_ssh_keys), jsonText)
				apply()
			}
		}
	}
}
