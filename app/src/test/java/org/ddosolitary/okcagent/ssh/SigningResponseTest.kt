package org.ddosolitary.okcagent.ssh

import android.content.Intent
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.openintents.ssh.authentication.SshAuthenticationApi
import org.openintents.ssh.authentication.response.SigningResponse

class SigningResponseTest {
	@Test
	fun `signing response reads actual signing key id`() {
		val intent = mock(Intent::class.java)
		`when`(intent.getIntExtra(eq(SshAuthenticationApi.EXTRA_RESULT_CODE), anyInt()))
			.thenReturn(SshAuthenticationApi.RESULT_CODE_SUCCESS)
		`when`(intent.getByteArrayExtra(SshAuthenticationApi.EXTRA_SIGNATURE))
			.thenReturn(byteArrayOf(1, 2, 3))
		`when`(intent.getStringExtra(SshAuthenticationApi.EXTRA_SIGNING_KEY_ID))
			.thenReturn("3540123456")
		`when`(intent.getStringExtra(SshAuthenticationApi.EXTRA_TOKEN_SERIAL))
			.thenReturn("36870798")

		val response = SigningResponse(intent)
		assertArrayEquals(byteArrayOf(1, 2, 3), response.signature)
		assertEquals("3540123456", response.signingKeyId)
		assertEquals("36870798", response.tokenSerial)
	}

	@Test
	fun `signing response returns null optional extras when provider does not return them`() {
		val intent = mock(Intent::class.java)
		`when`(intent.getIntExtra(eq(SshAuthenticationApi.EXTRA_RESULT_CODE), anyInt()))
			.thenReturn(SshAuthenticationApi.RESULT_CODE_SUCCESS)
		`when`(intent.getByteArrayExtra(SshAuthenticationApi.EXTRA_SIGNATURE))
			.thenReturn(byteArrayOf(4, 5))
		`when`(intent.getStringExtra(SshAuthenticationApi.EXTRA_SIGNING_KEY_ID))
			.thenReturn(null)
		`when`(intent.getStringExtra(SshAuthenticationApi.EXTRA_TOKEN_SERIAL))
			.thenReturn(null)

		val response = SigningResponse(intent)
		assertNull(response.signingKeyId)
		assertNull(response.tokenSerial)
	}
}
