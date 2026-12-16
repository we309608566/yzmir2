package com.example.mir2tester

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Mir2LocalMockServerTest {
    private fun freshStore() = Mir2MemoryAccountStorage()

    @Test fun registersAccountAndAuthenticatesIt() {
        Mir2LocalMockServer.configure(freshStore())
        val account = "test_user_42"
        assertEquals(Mir2LocalMockServer.AccountResult.SUCCESS, Mir2LocalMockServer.register(account, "secret7"))
        assertEquals(Mir2LocalMockServer.AuthResult.SUCCESS, Mir2LocalMockServer.authenticate(account, "secret7"))
        assertEquals(Mir2LocalMockServer.AccountResult.ALREADY_EXISTS, Mir2LocalMockServer.register(account, "secret7"))
    }

    @Test fun accountSurvivesServerRecreationWithSamePersistentStore() {
        val persistent = freshStore()
        Mir2LocalMockServer.configure(persistent)
        assertEquals(Mir2LocalMockServer.AccountResult.SUCCESS, Mir2LocalMockServer.register("persist_user", "secret7"))
        Mir2LocalMockServer.configure(persistent)
        assertEquals(Mir2LocalMockServer.AuthResult.SUCCESS, Mir2LocalMockServer.authenticate("persist_user", "secret7"))
    }

    @Test fun storedCredentialIsSaltedHashNotPlaintext() {
        val persistent = freshStore()
        Mir2LocalMockServer.configure(persistent)
        Mir2LocalMockServer.register("hash_user", "secret7")
        val stored = persistent.get("account.v1.hash_user")
        assertNotNull(stored)
        assertFalse(stored!!.contains("secret7"))
        assertTrue(stored.contains(":"))
    }

    @Test fun changesPasswordOnlyAfterOldPasswordValidation() {
        Mir2LocalMockServer.configure(freshStore())
        val account = "change_user_42"
        assertEquals(Mir2LocalMockServer.AccountResult.SUCCESS, Mir2LocalMockServer.register(account, "oldpass"))
        assertEquals(Mir2LocalMockServer.AccountResult.WRONG_OLD_PASSWORD,
            Mir2LocalMockServer.changePassword(account, "incorrect", "newpass"))
        assertEquals(Mir2LocalMockServer.AccountResult.SUCCESS,
            Mir2LocalMockServer.changePassword(account, "oldpass", "newpass"))
        assertEquals(Mir2LocalMockServer.AuthResult.SUCCESS, Mir2LocalMockServer.authenticate(account, "newpass"))
    }

    @Test fun acceptsSeededDemoAccount() {
        Mir2LocalMockServer.configure(freshStore())
        assertEquals(Mir2LocalMockServer.AuthResult.SUCCESS, Mir2LocalMockServer.authenticate("player", "123456"))
    }

    @Test fun rejectsUnknownAccountAndWrongPassword() {
        Mir2LocalMockServer.configure(freshStore())
        assertEquals(Mir2LocalMockServer.AuthResult.INVALID_CREDENTIALS, Mir2LocalMockServer.authenticate("nobody", "123456"))
        assertEquals(Mir2LocalMockServer.AuthResult.INVALID_CREDENTIALS, Mir2LocalMockServer.authenticate("player", "wrong"))
    }

    @Test fun reportsMissingCredentialsSeparately() {
        Mir2LocalMockServer.configure(freshStore())
        assertEquals(Mir2LocalMockServer.AuthResult.EMPTY_FIELDS, Mir2LocalMockServer.authenticate("", "123456"))
        assertEquals(Mir2LocalMockServer.AuthResult.EMPTY_FIELDS, Mir2LocalMockServer.authenticate("player", ""))
    }

    @Test fun exposesSelectableLocalZoneMetadata() {
        Mir2LocalMockServer.configure(freshStore())
        assertNotNull(Mir2LocalMockServer.findServer("local-biqi-1"))
        assertTrue(Mir2LocalMockServer.isServerSelectable("local-biqi-1"))
        assertFalse(Mir2LocalMockServer.isServerSelectable("missing-zone"))
        val zone = Mir2LocalMockServer.findServer("local-biqi-1")
            ?: throw AssertionError("local Bichon zone fixture missing")
        assertEquals("0", zone.mapName)
        assertEquals(140, zone.spawnX)
        assertEquals(240, zone.spawnY)
        assertTrue(Mir2LocalMockServer.servers().isNotEmpty())
    }
}
