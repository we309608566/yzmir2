package com.example.mir2tester

import java.security.MessageDigest
import java.security.SecureRandom

/** Local account/zone stand-in; Android supplies persistent app-private storage. */
interface Mir2AccountStorage {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

class Mir2MemoryAccountStorage : Mir2AccountStorage {
    private val values = mutableMapOf<String, String>()
    @Synchronized override fun get(key: String): String? = values[key]
    @Synchronized override fun put(key: String, value: String) { values[key] = value }
}

object Mir2LocalMockServer {
    enum class AuthResult { SUCCESS, EMPTY_FIELDS, INVALID_CREDENTIALS }
    enum class AccountResult { SUCCESS, INVALID_ACCOUNT, WEAK_PASSWORD, ALREADY_EXISTS, WRONG_OLD_PASSWORD, ACCOUNT_NOT_FOUND }

    data class Zone(
        val id: String, val name: String, val host: String, val port: Int,
        val population: Int, val capacity: Int, val available: Boolean, val notice: String,
        val mapName: String, val spawnX: Int, val spawnY: Int, val direction: Int
    )

    @Volatile private var storage: Mir2AccountStorage = Mir2MemoryAccountStorage()
    private val random = SecureRandom()
    private val zoneCatalog = listOf(
        // Local test fixture: 0.map is the classic Bichon Province map.
        // Spawn 140,240 is fixture data only; the real server remains authoritative.
        Zone("local-biqi-1", "比奇模拟一区", "127.0.0.1", 7000, 1, 500, true,
            "本地模拟区服：使用本机 0.map（比奇省）和测试出生点 140,240。",
            "0", 140, 240, 4)
    )

    @Synchronized fun configure(accountStorage: Mir2AccountStorage) {
        storage = accountStorage
        seedIfMissing("player", "123456")
        seedIfMissing("guest", "guest123")
    }

    private fun accountKey(name: String) = "account.v1.$name"

    @Synchronized private fun seedIfMissing(name: String, password: String) {
        if (storage.get(accountKey(name)) == null) storage.put(accountKey(name), encodePassword(password))
    }

    private fun encodePassword(password: String): String {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val digest = MessageDigest.getInstance("SHA-256").digest(salt + password.toByteArray(Charsets.UTF_8))
        return salt.joinToString("") { "%02x".format(it) } + ":" +
            digest.joinToString("") { "%02x".format(it) }
    }

    private fun verifyPassword(password: String, encoded: String): Boolean {
        val parts = encoded.split(":", limit = 2)
        if (parts.size != 2 || parts[0].length != 32 || parts[1].length != 64) return false
        return try {
            val salt = ByteArray(16) { i -> parts[0].substring(i * 2, i * 2 + 2).toInt(16).toByte() }
            val expected = ByteArray(32) { i -> parts[1].substring(i * 2, i * 2 + 2).toInt(16).toByte() }
            val actual = MessageDigest.getInstance("SHA-256").digest(salt + password.toByteArray(Charsets.UTF_8))
            MessageDigest.isEqual(expected, actual)
        } catch (_: Exception) { false }
    }

    @Synchronized fun authenticate(account: String, password: String): AuthResult {
        if (account.isBlank() || password.isBlank()) return AuthResult.EMPTY_FIELDS
        val encoded = storage.get(accountKey(account.trim())) ?: return AuthResult.INVALID_CREDENTIALS
        return if (verifyPassword(password, encoded)) AuthResult.SUCCESS else AuthResult.INVALID_CREDENTIALS
    }

    @Synchronized fun register(account: String, password: String): AccountResult {
        val name = account.trim()
        if (!name.matches(Regex("[A-Za-z0-9_]{3,16}"))) return AccountResult.INVALID_ACCOUNT
        if (password.length < 6) return AccountResult.WEAK_PASSWORD
        if (storage.get(accountKey(name)) != null) return AccountResult.ALREADY_EXISTS
        storage.put(accountKey(name), encodePassword(password))
        return AccountResult.SUCCESS
    }

    @Synchronized fun changePassword(account: String, oldPassword: String, newPassword: String): AccountResult {
        val name = account.trim()
        val key = accountKey(name)
        val current = storage.get(key) ?: return AccountResult.ACCOUNT_NOT_FOUND
        if (!verifyPassword(oldPassword, current)) return AccountResult.WRONG_OLD_PASSWORD
        if (newPassword.length < 6) return AccountResult.WEAK_PASSWORD
        storage.put(key, encodePassword(newPassword))
        return AccountResult.SUCCESS
    }

    fun servers(): List<Zone> = zoneCatalog.toList()
    fun findServer(serverId: String): Zone? = zoneCatalog.firstOrNull { it.id == serverId }
    fun isServerSelectable(serverId: String): Boolean = findServer(serverId)?.available == true
}
