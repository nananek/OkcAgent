package org.ddosolitary.okcagent.ssh

import android.content.Intent
import org.openintents.ssh.authentication.SshAuthenticationApi
import org.openintents.ssh.authentication.request.AuthKeysRequest
import org.openintents.ssh.authentication.response.AuthKeysResponse

object SshAuthKeys {
	fun fetch(executeApi: (Intent) -> Intent?, keyId: String): List<SshKeyInfo>? {
		val resIntent = executeApi(AuthKeysRequest(keyId).toIntent()) ?: return null
		return parseResponse(resIntent)
	}

	fun parseResponse(intent: Intent): List<SshKeyInfo>? {
		val response = AuthKeysResponse(intent)
		if (response.resultCode != SshAuthenticationApi.RESULT_CODE_SUCCESS) return null
		return SshKeyExpansion.fromAuthKeys(
			response.keyIds?.toList(),
			response.keyDescriptions?.toList(),
			response.keyTokenSerials?.toList()
		)
	}
}
