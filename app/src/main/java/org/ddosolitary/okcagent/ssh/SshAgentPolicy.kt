package org.ddosolitary.okcagent.ssh

object SshAgentPolicy {
	fun sortIdentitiesByLastUsed(
		identities: List<SshIdentity>,
		lastUsed: Map<String, Long>,
		lruEnabled: Boolean
	): List<SshIdentity> {
		if (!lruEnabled) return identities
		val indexed = identities.withIndex()
		val used = indexed
			.filter { lastUsed.containsKey(it.value.keyId) }
			.sortedWith(
				compareByDescending<IndexedValue<SshIdentity>> { lastUsed.getValue(it.value.keyId) }
					.thenBy { it.index }
			)
		val unused = indexed.filterNot { lastUsed.containsKey(it.value.keyId) }
		return (used + unused).map { it.value }
	}

	fun updateLastUsed(
		lastUsed: Map<String, Long>,
		keyId: String,
		timestamp: Long
	): Map<String, Long> {
		if (keyId.isBlank()) return lastUsed
		return lastUsed + (keyId to timestamp)
	}

	fun normalizeNickname(nickname: String): String = buildString {
		var pendingSpace = false
		for (ch in nickname) {
			if (ch.isWhitespace() || ch.isISOControl()) {
				if (isNotEmpty()) pendingSpace = true
			} else {
				if (pendingSpace) {
					append(' ')
					pendingSpace = false
				}
				append(ch)
			}
		}
	}

	fun formatIdentityDescription(
		description: String,
		tokenSerial: String,
		nickname: String = ""
	): String {
		val serial = tokenSerial.trim()
		val name = normalizeNickname(nickname).ifEmpty { description }
		return if (serial.isEmpty()) name else "$name (YubiKey $serial)"
	}
}
