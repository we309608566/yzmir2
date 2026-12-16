package com.example.mir2tester

/**
 * Deterministic in-process stand-in for the account/zone service.
 * It deliberately exposes the same decisions the real login flow needs without
 * opening a socket or pretending that a remote server was contacted.
 */
object Mir2LocalMockServer {
    enum class AuthResult { SUCCESS, EMPTY_FIELDS, INVALID_CREDENTIALS }
    enum class AccountResult { SUCCESS, INVALID_ACCOUNT, WEAK_PASSWORD, ALREADY_EXISTS, WRONG_OLD_PASSWORD, ACCOUNT_NOT_FOUND }

    data class Zone(
        val id: String,
        val name: String,
        val host: String,
        val port: Int,
        val population: Int,
        val capacity: Int,
        val available: Boolean,
        val notice: String
    )

    private val demoAccounts = mutableMapOf(
        "player" to "123456",
        "guest" to "guest123"
    )

    private val zoneCatalog = listOf(
        Zone(
            id = "local-biqi-1",
            name = "东夷蛮荒一区",
            host = "127.0.0.1",
            port = 7000,
            population = 1,
            capacity = 500,
            available = true,
            notice = "本地模拟区服：角色与地图数据由客户端模拟服务提供。"
        )
    )

    fun authenticate(account: String, password: String): AuthResult {
        if (account.isBlank() || password.isBlank()) return AuthResult.EMPTY_FIELDS
        val expected = demoAccounts[account.trim()] ?: return AuthResult.INVALID_CREDENTIALS
        return if (password == expected) AuthResult.SUCCESS else AuthResult.INVALID_CREDENTIALS
    }

    @Synchronized
    fun register(account: String, password: String): AccountResult {
        val name = account.trim()
        if (!name.matches(Regex("[A-Za-z0-9_]{3,16}"))) return AccountResult.INVALID_ACCOUNT
        if (password.length < 6) return AccountResult.WEAK_PASSWORD
        if (demoAccounts.containsKey(name)) return AccountResult.ALREADY_EXISTS
        demoAccounts[name] = password
        return AccountResult.SUCCESS
    }

    @Synchronized
    fun changePassword(account: String, oldPassword: String, newPassword: String): AccountResult {
        val name = account.trim()
        val current = demoAccounts[name] ?: return AccountResult.ACCOUNT_NOT_FOUND
        if (current != oldPassword) return AccountResult.WRONG_OLD_PASSWORD
        if (newPassword.length < 6) return AccountResult.WEAK_PASSWORD
        demoAccounts[name] = newPassword
        return AccountResult.SUCCESS
    }

    fun servers(): List<Zone> = zoneCatalog.toList()

    fun findServer(serverId: String): Zone? = zoneCatalog.firstOrNull { it.id == serverId }

    fun isServerSelectable(serverId: String): Boolean = findServer(serverId)?.available == true
}
