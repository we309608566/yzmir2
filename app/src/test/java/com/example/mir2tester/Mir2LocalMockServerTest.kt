package com.example.mir2tester

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Mir2LocalMockServerTest {
    @Test fun registersAccountAndAuthenticatesIt() {
        val account = "test_user_42"
        assertEquals(Mir2LocalMockServer.AccountResult.SUCCESS, Mir2LocalMockServer.register(account, "secret7"))
        assertEquals(Mir2LocalMockServer.AuthResult.SUCCESS, Mir2LocalMockServer.authenticate(account, "secret7"))
        assertEquals(Mir2LocalMockServer.AccountResult.ALREADY_EXISTS, Mir2LocalMockServer.register(account, "secret7"))
    }

    @Test fun changesPasswordOnlyAfterOldPasswordValidation() {
        val account = "change_user_42"
        assertEquals(Mir2LocalMockServer.AccountResult.SUCCESS, Mir2LocalMockServer.register(account, "oldpass"))
        assertEquals(
            Mir2LocalMockServer.AccountResult.WRONG_OLD_PASSWORD,
            Mir2LocalMockServer.changePassword(account, "incorrect", "newpass")
        )
        assertEquals(
            Mir2LocalMockServer.AccountResult.SUCCESS,
            Mir2LocalMockServer.changePassword(account, "oldpass", "newpass")
        )
        assertEquals(Mir2LocalMockServer.AuthResult.SUCCESS, Mir2LocalMockServer.authenticate(account, "newpass"))
    }

    @Test fun acceptsSeededDemoAccount() {
        assertEquals(
            Mir2LocalMockServer.AuthResult.SUCCESS,
            Mir2LocalMockServer.authenticate("player", "123456")
        )
    }

    @Test fun rejectsUnknownAccountAndWrongPassword() {
        assertEquals(
            Mir2LocalMockServer.AuthResult.INVALID_CREDENTIALS,
            Mir2LocalMockServer.authenticate("nobody", "123456")
        )
        assertEquals(
            Mir2LocalMockServer.AuthResult.INVALID_CREDENTIALS,
            Mir2LocalMockServer.authenticate("player", "wrong")
        )
    }

    @Test fun reportsMissingCredentialsSeparately() {
        assertEquals(
            Mir2LocalMockServer.AuthResult.EMPTY_FIELDS,
            Mir2LocalMockServer.authenticate("", "123456")
        )
        assertEquals(
            Mir2LocalMockServer.AuthResult.EMPTY_FIELDS,
            Mir2LocalMockServer.authenticate("player", "")
        )
    }

    @Test fun exposesSelectableLocalZoneMetadata() {
        val zone = Mir2LocalMockServer.findServer("local-biqi-1")
        assertNotNull(zone)
        assertTrue(Mir2LocalMockServer.isServerSelectable("local-biqi-1"))
        assertFalse(Mir2LocalMockServer.isServerSelectable("missing-zone"))
        assertTrue(Mir2LocalMockServer.servers().isNotEmpty())
    }
}
