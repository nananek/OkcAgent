package org.ddosolitary.okcagent.ssh

data class SshIdentity(
	val keyId: String,
	val publicKey: ByteArray,
	val description: String = "",
	val tokenSerial: String = ""
)

object SshKeyExpansion {
	/**
	 * Replaces each stored entry with the authentication subkeys returned by [fetchAuthKeys] for it,
	 * keeping the original entry when the provider does not support the query (or fails).
	 * Entries whose ids have already been added are skipped.
	 */
	fun expand(keys: List<SshKeyInfo>, fetchAuthKeys: (String) -> List<SshKeyInfo>?): List<SshKeyInfo> {
		val result = mutableListOf<SshKeyInfo>()
		val seen = mutableSetOf<String>()
		for (key in keys) {
			val fetched = fetchAuthKeys(key.id)
			val fetchedSelf = fetched?.firstOrNull { it.id == key.id }
			if (fetched.isNullOrEmpty() || fetchedSelf != null) {
				if (seen.add(key.id)) {
					result.add(
						if (fetchedSelf == null) key else key.copy(
							description = fetchedSelf.description.takeIf { it.isNotBlank() }
								?: key.description,
							tokenSerial = fetchedSelf.tokenSerial.takeIf { it.isNotBlank() }
								?: key.tokenSerial
						)
					)
				}
			} else {
				for (subkey in fetched) {
					if (subkey.id.isNotBlank() && seen.add(subkey.id)) {
						result.add(
							if (key.nickname.isNotBlank()) subkey.copy(nickname = key.nickname)
							else subkey
						)
					}
				}
			}
		}
		return result
	}

	fun resolveAddedKeys(selected: SshKeyInfo, authKeys: List<SshKeyInfo>?): List<SshKeyInfo> {
		val usable = authKeys
			?.filter { it.id.isNotBlank() }
			?.distinctBy { it.id }
			.orEmpty()
		return usable.ifEmpty { listOf(selected) }
	}

	fun fromAuthKeys(
		keyIds: List<String>?,
		descriptions: List<String>?,
		tokenSerials: List<String>? = null
	): List<SshKeyInfo>? {
		if (keyIds == null) return null
		val result = mutableListOf<SshKeyInfo>()
		val seen = mutableSetOf<String>()
		for (i in keyIds.indices) {
			val id = keyIds[i].takeIf { it.isNotBlank() } ?: continue
			if (!seen.add(id)) continue
			val description = descriptions?.getOrNull(i)?.takeIf { it.isNotBlank() } ?: id
			val tokenSerial = tokenSerials?.getOrNull(i)?.takeIf { it.isNotBlank() } ?: ""
			result.add(SshKeyInfo(id, description, tokenSerial))
		}
		return result.ifEmpty { null }
	}

	fun selectSigningKeyId(identities: List<SshIdentity>, keyBlob: ByteArray): String? =
		identities.firstOrNull { it.publicKey contentEquals keyBlob }?.keyId
}
