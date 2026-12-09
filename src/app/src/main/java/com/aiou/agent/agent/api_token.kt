package com.aiou.agent.agent

import java.security.SecureRandom
import java.util.Base64

/** 开放 API Bearer Token：32 字节系统安全随机数，Base64 URL 无填充编码。 */
internal object ApiTokenGenerator {
    private const val TOKEN_BYTES = 32

    fun generate(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(TOKEN_BYTES)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
