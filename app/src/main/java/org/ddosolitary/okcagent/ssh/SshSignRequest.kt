package org.ddosolitary.okcagent.ssh

import java.nio.ByteBuffer
import java.nio.ByteOrder

@Suppress("UsePropertyAccessSyntax")
class SshSignRequest constructor(bytes: ByteArray) {
	@Suppress("MemberVisibilityCanBePrivate")
	val keyBlob: ByteArray
	val data: ByteArray
	val flags: Int

	init {
		val buf = ByteBuffer.wrap(bytes).apply { order(ByteOrder.BIG_ENDIAN) }
		require(buf.remaining() >= Int.SIZE_BYTES) { "Truncated SSH sign request" }
		val keyBlobLen = buf.getInt()
		require(keyBlobLen in 0..SshAgentMessage.MAX_MESSAGE_LENGTH && keyBlobLen <= buf.remaining()) {
			"Invalid SSH key blob length: $keyBlobLen"
		}
		keyBlob = ByteArray(keyBlobLen)
		buf.get(keyBlob)
		require(buf.remaining() >= Int.SIZE_BYTES) { "Truncated SSH sign request" }
		val dataLen = buf.getInt()
		require(dataLen in 0..SshAgentMessage.MAX_MESSAGE_LENGTH && dataLen <= buf.remaining()) {
			"Invalid SSH signature data length: $dataLen"
		}
		data = ByteArray(dataLen)
		buf.get(data)
		require(buf.remaining() >= Int.SIZE_BYTES) { "Truncated SSH sign request" }
		flags = buf.getInt()
	}
}
