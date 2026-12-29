package org.ddosolitary.okcagent.ssh

import org.junit.Assert.assertEquals
import org.junit.Test

class SshAgentPolicyTest {
	private fun identity(id: String) = SshIdentity(id, byteArrayOf(1, 2, 3), id)

	@Test
	fun `identities sort used keys by newest first and keep unused order`() {
		val sorted = SshAgentPolicy.sortIdentitiesByLastUsed(
			listOf(identity("a"), identity("b"), identity("c"), identity("d")),
			mapOf("b" to 100L, "d" to 300L, "c" to 200L),
			true
		)
		assertEquals(listOf("d", "c", "b", "a"), sorted.map { it.keyId })
	}

	@Test
	fun `lru disabled keeps original identity order`() {
		val ids = listOf(identity("a"), identity("b"), identity("c"))
		val sorted = SshAgentPolicy.sortIdentitiesByLastUsed(ids, mapOf("c" to 300L), false)
		assertEquals(listOf("a", "b", "c"), sorted.map { it.keyId })
	}

	@Test
	fun `equal timestamps keep original order among used keys`() {
		val sorted = SshAgentPolicy.sortIdentitiesByLastUsed(
			listOf(identity("a"), identity("b"), identity("c")),
			mapOf("a" to 100L, "c" to 100L, "b" to 50L),
			true
		)
		assertEquals(listOf("a", "c", "b"), sorted.map { it.keyId })
	}

	@Test
	fun `updateLastUsed adds new key and overwrites existing timestamp`() {
		val initial = mapOf("a" to 100L, "b" to 200L)
		val added = SshAgentPolicy.updateLastUsed(initial, "c", 300L)
		assertEquals(mapOf("a" to 100L, "b" to 200L, "c" to 300L), added)

		val updated = SshAgentPolicy.updateLastUsed(added, "a", 400L)
		assertEquals(mapOf("a" to 400L, "b" to 200L, "c" to 300L), updated)
	}

	@Test
	fun `updateLastUsed ignores blank key id`() {
		val initial = mapOf("a" to 100L)
		assertEquals(initial, SshAgentPolicy.updateLastUsed(initial, "", 200L))
		assertEquals(initial, SshAgentPolicy.updateLastUsed(initial, "  ", 200L))
	}

	@Test
	fun `nickname normalization trims and replaces whitespace and control characters`() {
		assertEquals(
			"YubiKey #1 123",
			SshAgentPolicy.normalizeNickname("  YubiKey\n#1\t123  ")
		)
		assertEquals(
			"YubiKey #1 123",
			SshAgentPolicy.normalizeNickname("YubiKey \r\n\t\u0000 #1 123")
		)
		assertEquals("", SshAgentPolicy.normalizeNickname(" \n\t\u0007 "))
	}

	@Test
	fun `identity description uses nickname instead of description and keeps token serial`() {
		assertEquals(
			"YubiKey #1 123 (YubiKey 36870338)",
			SshAgentPolicy.formatIdentityDescription(
				"Master Key (AAAA1111)",
				"36870338",
				"YubiKey #1 123"
			)
		)
		assertEquals(
			"YubiKey #1 123",
			SshAgentPolicy.formatIdentityDescription(
				"Master Key (AAAA1111)",
				"",
				"YubiKey #1 123"
			)
		)
	}

	@Test
	fun `blank nickname keeps original identity description`() {
		assertEquals(
			"Master Key (AAAA1111) (YubiKey 36870338)",
			SshAgentPolicy.formatIdentityDescription(
				"Master Key (AAAA1111)",
				"36870338",
				"  "
			)
		)
		assertEquals(
			"Master Key (AAAA1111)",
			SshAgentPolicy.formatIdentityDescription("Master Key (AAAA1111)", "", " ")
		)
	}

	@Test
	fun `identity description includes token serial only when known`() {
		assertEquals(
			"Master Key (AAAA1111) (YubiKey 36870338)",
			SshAgentPolicy.formatIdentityDescription("Master Key (AAAA1111)", "36870338")
		)
		assertEquals(
			"Master Key (AAAA1111)",
			SshAgentPolicy.formatIdentityDescription("Master Key (AAAA1111)", "")
		)
		assertEquals(
			"Master Key (AAAA1111)",
			SshAgentPolicy.formatIdentityDescription("Master Key (AAAA1111)", "  ")
		)
	}
}
