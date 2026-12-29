package org.ddosolitary.okcagent.ssh

import android.content.Intent
import android.util.Base64
import android.util.Log
import androidx.core.content.IntentCompat
import org.ddosolitary.okcagent.AgentService
import org.ddosolitary.okcagent.R
import org.ddosolitary.okcagent.showError
import org.openintents.ssh.authentication.SshAuthenticationApi.EXTRA_ERROR
import org.openintents.ssh.authentication.SshAuthenticationApiError
import org.openintents.ssh.authentication.request.SigningRequest
import org.openintents.ssh.authentication.request.SshPublicKeyRequest
import org.openintents.ssh.authentication.response.SigningResponse
import org.openintents.ssh.authentication.response.SshPublicKeyResponse
import java.net.Socket
import java.util.concurrent.Semaphore

class SshAgentService : AgentService() {
	companion object {
		private const val LOG_TAG = "SshAgentService"
	}

	override fun getErrorMessage(intent: Intent): String? {
		return IntentCompat.getParcelableExtra(intent, EXTRA_ERROR, SshAuthenticationApiError::class.java)?.message
	}

	override fun runAgent(port: Int, intent: Intent) {
		var socket: Socket? = null
		try {
			socket = Socket("127.0.0.1", port)
			val input = socket.getInputStream()
			val output = socket.getOutputStream()
			val keys = SshKeyInfo.load(this)
			val lock = Semaphore(0)
			var connRes = false
			SshApi(this) { res ->
				if (!res) showError(this@SshAgentService, R.string.error_connect)
				connRes = res
				lock.release()
			}.use { api ->
				api.connect()
				lock.acquire()
				check(connRes)
				val executeApi = { reqIntent: Intent -> api.executeApi(reqIntent) }
				val migratedKeys = SshKeyExpansion.expand(keys) { keyId ->
					SshAuthKeys.fetch({ reqIntent ->
						synchronized(AgentService.lockObj) { executeApi(reqIntent) }
					}, keyId)
				}
				if (migratedKeys != keys) {
					SshKeyInfo.save(migratedKeys, this)
				}
				val identities = mutableListOf<SshIdentity>()
				for (key in migratedKeys) {
					val resIntent = callApi(executeApi, SshPublicKeyRequest(key.id).toIntent(), port, null) ?: continue
					val pubKeyStr = SshPublicKeyResponse(resIntent).sshPublicKey ?: continue
					val spaceIndex = pubKeyStr.indexOf(' ')
					if (spaceIndex < 0) continue
					val publicKey = try {
						Base64.decode(pubKeyStr.substring(spaceIndex + 1), Base64.DEFAULT)
					} catch (e: IllegalArgumentException) {
						Log.w(LOG_TAG, "Invalid SSH public key for ${key.id}: ${e.message}")
						continue
					}
					val description = SshAgentPolicy.formatIdentityDescription(
						key.description,
						key.tokenSerial,
						key.nickname
					)
					identities.add(SshIdentity(key.id, publicKey, description, key.tokenSerial))
				}
				while (true) {
					val req = try {
						SshAgentMessage.readFromStream(input)
					} catch (e: SshAgentMessage.InvalidMessageException) {
						Log.w(LOG_TAG, e.message ?: "Invalid SSH agent message")
						SshAgentMessage(SshAgentMessage.SSH_AGENT_FAILURE, null).writeToStream(output)
						break
					} ?: break
					val resMsg = when (req.type) {
						SshAgentMessage.SSH_AGENTC_REQUEST_IDENTITIES -> {
							val sortedIdentities = SshAgentPolicy.sortIdentitiesByLastUsed(
								identities,
								SshSettings.getKeyLastUsed(this),
								SshSettings.isLruSortEnabled(this)
							)
							val publicKeys = sortedIdentities.map {
								SshPublicKeyInfo(it.publicKey, it.description.toByteArray(Charsets.UTF_8))
							}
							SshAgentMessage(
								SshAgentMessage.SSH_AGENT_IDENTITIES_ANSWER,
								SshIdentitiesResponse(publicKeys).toBytes()
							)
						}
						SshAgentMessage.SSH_AGENTC_SIGN_REQUEST -> {
							val signReq = try {
								SshSignRequest(req.contents ?: throw IllegalArgumentException("Missing sign request body"))
							} catch (e: IllegalArgumentException) {
								Log.w(LOG_TAG, "Malformed SSH_AGENTC_SIGN_REQUEST: ${e.message}")
								SshAgentMessage(SshAgentMessage.SSH_AGENT_FAILURE, null).writeToStream(output)
								return
							}
							val keyId = SshKeyExpansion.selectSigningKeyId(identities, signReq.keyBlob)
							if (keyId == null) {
								SshAgentMessage(SshAgentMessage.SSH_AGENT_FAILURE, null)
							} else {
								val keyInfo = migratedKeys.firstOrNull { it.id == keyId }
								val pendingDetail = buildString {
									val nickname = SshAgentPolicy.normalizeNickname(keyInfo?.nickname.orEmpty())
									val keyName = nickname.takeIf { it.isNotEmpty() }
										?: keyInfo?.description?.takeIf { it.isNotBlank() }
										?: keyId
									append(keyName)
									val serial = keyInfo?.tokenSerial.orEmpty().trim()
									if (serial.isNotEmpty()) {
										append('\n')
										append(getString(R.string.text_yubikey_serial, serial))
									}
								}
								val resIntent = callApi(
									executeApi,
									SigningRequest(signReq.data, keyId, signReq.flags).toIntent(),
									port,
									null,
									PendingRequestNotification(pendingDetail, true)
								)
								if (resIntent != null) {
									val signingResponse = SigningResponse(resIntent)
									val signature = signingResponse.signature
									if (signature == null) {
										Log.w(LOG_TAG, "Missing signature in signing response for $keyId")
										SshAgentMessage(SshAgentMessage.SSH_AGENT_FAILURE, null)
									} else {
										signingResponse.tokenSerial?.let {
											SshSettings.setLastTokenSerial(this, it)
										}
										val usedKeyId = signingResponse.signingKeyId
											?.trim()?.takeIf { it.isNotEmpty() } ?: keyId
										SshSettings.recordKeyUsed(this, usedKeyId)
										SshAgentMessage(
											SshAgentMessage.SSH_AGENT_SIGN_RESPONSE,
											SshSignResponse(signature).toBytes()
										)
									}
								} else null
							}
						}
						else -> null
					}
					(resMsg ?: SshAgentMessage(SshAgentMessage.SSH_AGENT_FAILURE, null)).writeToStream(output)
				}
			}
		} catch (e: Exception) {
			Log.e(LOG_TAG, Log.getStackTraceString(e))
			try {
				socket?.setSoLinger(true, 0)
			} catch (e2: Exception) {
				Log.w(LOG_TAG, "Failed to set linger option on exception: %s".format(e2))
				showError(this, e.toString())
			}
		} finally {
			try {
				socket?.close()
			} catch (e: Exception) {
				Log.w(LOG_TAG, "Failed to close the socket on exit: %s".format(e))
			}
			checkThreadExit(port)
		}
	}

	override fun onCreate() {
		super.onCreate()
		startForeground(
			R.string.notification_ssh_title,
			R.string.notification_ssh_content,
			R.integer.notification_id_ssh
		)
	}
}
