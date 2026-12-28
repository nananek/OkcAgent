package org.ddosolitary.okcagent.ssh

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.openintents.ssh.authentication.SshAuthenticationApi
import org.openintents.ssh.authentication.SshAuthenticationApiError
import org.openintents.ssh.authentication.response.AuthKeysResponse

class SshAuthKeysTest {
	private fun errorIntent(errorCode: Int): Intent {
		val intent = mock(Intent::class.java)
		`when`(intent.getIntExtra(eq(SshAuthenticationApi.EXTRA_RESULT_CODE), anyInt()))
			.thenReturn(SshAuthenticationApi.RESULT_CODE_ERROR)
		`when`(intent.getParcelableExtra<SshAuthenticationApiError>(SshAuthenticationApi.EXTRA_ERROR))
			.thenReturn(SshAuthenticationApiError(errorCode, "error"))
		return intent
	}

	@Test
	fun `parseResponse returns null for UNKNOWN_ACTION error intent`() {
		val intent = errorIntent(SshAuthenticationApiError.UNKNOWN_ACTION)
		val response = AuthKeysResponse(intent)
		assertEquals(SshAuthenticationApi.RESULT_CODE_ERROR, response.resultCode)
		assertEquals(SshAuthenticationApiError.UNKNOWN_ACTION, response.error?.error)
		assertNull(SshAuthKeys.parseResponse(intent))
	}

	@Test
	fun `parseResponse returns null for NO_AUTH_KEY error intent`() {
		val intent = errorIntent(SshAuthenticationApiError.NO_AUTH_KEY)
		assertEquals(SshAuthenticationApiError.NO_AUTH_KEY, AuthKeysResponse(intent).error?.error)
		assertNull(SshAuthKeys.parseResponse(intent))
	}

	@Test
	fun `parseResponse returns auth keys for success intent`() {
		val intent = mock(Intent::class.java)
		`when`(intent.getIntExtra(eq(SshAuthenticationApi.EXTRA_RESULT_CODE), anyInt()))
			.thenReturn(SshAuthenticationApi.RESULT_CODE_SUCCESS)
		`when`(intent.getStringArrayExtra(SshAuthenticationApi.EXTRA_KEY_IDS))
			.thenReturn(arrayOf("1111111111", "2222222222"))
		`when`(intent.getStringArrayExtra(SshAuthenticationApi.EXTRA_KEY_DESCRIPTIONS))
			.thenReturn(arrayOf("Key (AAAA1111)", "Key (BBBB2222)"))
		`when`(intent.getStringArrayExtra(SshAuthenticationApi.EXTRA_KEY_TOKEN_SERIALS))
			.thenReturn(arrayOf("36870338", ""))

		val keys = requireNotNull(SshAuthKeys.parseResponse(intent))
		assertEquals(listOf("1111111111", "2222222222"), keys.map { it.id })
		assertEquals(listOf("Key (AAAA1111)", "Key (BBBB2222)"), keys.map { it.description })
		assertEquals(listOf("36870338", ""), keys.map { it.tokenSerial })
	}

	@Test
	fun `parseResponse defaults token serials when provider does not return them`() {
		val intent = mock(Intent::class.java)
		`when`(intent.getIntExtra(eq(SshAuthenticationApi.EXTRA_RESULT_CODE), anyInt()))
			.thenReturn(SshAuthenticationApi.RESULT_CODE_SUCCESS)
		`when`(intent.getStringArrayExtra(SshAuthenticationApi.EXTRA_KEY_IDS))
			.thenReturn(arrayOf("1111111111"))
		`when`(intent.getStringArrayExtra(SshAuthenticationApi.EXTRA_KEY_DESCRIPTIONS))
			.thenReturn(arrayOf("Key (AAAA1111)"))

		val keys = requireNotNull(SshAuthKeys.parseResponse(intent))
		assertEquals(listOf(""), keys.map { it.tokenSerial })
	}
}
