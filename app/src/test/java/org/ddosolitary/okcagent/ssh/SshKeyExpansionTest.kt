package org.ddosolitary.okcagent.ssh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SshKeyExpansionTest {
	private val master = SshKeyInfo("1234567890", "Master Key")
	private val auth1 = SshKeyInfo("1111111111", "Master Key (AAAA1111)")
	private val auth2 = SshKeyInfo("2222222222", "Master Key (BBBB2222)")

	@Test
	fun `master entry expands into all auth subkeys`() {
		val expanded = SshKeyExpansion.expand(listOf(master)) { id ->
			if (id == master.id) listOf(auth1, auth2) else null
		}
		assertEquals(listOf(auth1, auth2), expanded)
	}

	@Test
	fun `master nickname is inherited by expanded auth subkeys`() {
		val namedMaster = master.copy(nickname = "YubiKey #1 123")
		val expanded = SshKeyExpansion.expand(listOf(namedMaster)) { id ->
			if (id == master.id) listOf(auth1, auth2) else null
		}
		assertEquals(
			listOf(
				auth1.copy(nickname = "YubiKey #1 123"),
				auth2.copy(nickname = "YubiKey #1 123")
			),
			expanded
		)
	}

	@Test
	fun `existing auth subkey entries are not duplicated`() {
		val expanded = SshKeyExpansion.expand(listOf(master, auth1)) { _ ->
			listOf(auth1, auth2)
		}
		assertEquals(listOf(auth1, auth2), expanded)
	}

	@Test
	fun `deleted auth subkey is not re-expanded when only another subkey is saved`() {
		val expanded = SshKeyExpansion.expand(listOf(auth1)) { id ->
			if (id == auth1.id) listOf(auth1, auth2) else null
		}
		assertEquals(listOf(auth1), expanded)
		assertTrue(expanded.none { it.id == auth2.id })
	}

	@Test
	fun `existing auth subkey picks up token serial without restoring deleted sibling`() {
		val fetchedAuth1 = auth1.copy(tokenSerial = "36870338")
		val expanded = SshKeyExpansion.expand(listOf(auth1)) { id ->
			if (id == auth1.id) listOf(fetchedAuth1, auth2) else null
		}
		assertEquals(listOf(fetchedAuth1), expanded)
	}

	@Test
	fun `unknown action keeps existing entry and falls back to selected key`() {
		val original = listOf(master)
		val expanded = SshKeyExpansion.expand(original) { null }
		assertEquals(original, expanded)

		val added = SshKeyExpansion.resolveAddedKeys(master, null)
		assertEquals(listOf(master), added)
	}

	@Test
	fun `signing uses subkey id matching requested public key blob`() {
		val identities = listOf(
			SshIdentity(auth1.id, byteArrayOf(1, 2, 3)),
			SshIdentity(auth2.id, byteArrayOf(4, 5, 6))
		)
		assertEquals(auth2.id, SshKeyExpansion.selectSigningKeyId(identities, byteArrayOf(4, 5, 6)))
		assertEquals(auth1.id, SshKeyExpansion.selectSigningKeyId(identities, byteArrayOf(1, 2, 3)))
		assertNull(SshKeyExpansion.selectSigningKeyId(identities, byteArrayOf(7, 8, 9)))
	}

	@Test
	fun `legacy json with id and description is readable`() {
		val legacy = """[{"id":"1234567890","description":"Legacy Master Key"}]"""
		val keys = SshKeyInfo.decode(legacy)
		assertEquals(listOf(SshKeyInfo("1234567890", "Legacy Master Key")), keys)
		assertEquals(listOf(""), keys.map { it.tokenSerial })
		assertEquals(listOf(""), keys.map { it.nickname })
	}

	@Test
	fun `json roundtrip keeps token serial`() {
		val keys = listOf(SshKeyInfo("1111111111", "Key (AAAA1111)", "36870798"))
		assertEquals(keys, SshKeyInfo.decode(SshKeyInfo.encode(keys)))
	}

	@Test
	fun `json roundtrip keeps nickname`() {
		val keys = listOf(
			SshKeyInfo("1111111111", "Key (AAAA1111)", "36870798", "YubiKey #1 123")
		)
		assertEquals(keys, SshKeyInfo.decode(SshKeyInfo.encode(keys)))
	}

	@Test
	fun `auth key response keeps order and unique descriptions`() {
		val keys = SshKeyExpansion.fromAuthKeys(
			listOf(auth1.id, auth2.id, auth1.id, " "),
			listOf(auth1.description, auth2.description, "duplicate", "blank")
		)
		val decoded = requireNotNull(keys)
		assertEquals(listOf(auth1, auth2), decoded)
		assertTrue(SshKeyInfo.encode(decoded).contains(auth1.id))
	}

	@Test
	fun `auth key response imports token serials in the same order`() {
		val keys = SshKeyExpansion.fromAuthKeys(
			listOf(auth1.id, auth2.id),
			listOf(auth1.description, auth2.description),
			listOf("36870338", "")
		)
		val decoded = requireNotNull(keys)
		assertEquals(listOf("36870338", ""), decoded.map { it.tokenSerial })
	}
}
