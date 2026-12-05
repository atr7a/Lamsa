package com.lamsa.agent.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HumanTakeoverControllerTest {
    @Test fun classifiesPasswordCaptchaAndVerificationWithoutRetainingReason() {
        val controller = HumanTakeoverController()
        val password = controller.begin("Enter your password")
        assertEquals(HumanTakeoverKind.PASSWORD, password.kind)
        assertTrue(controller.complete(password.id))

        val captcha = controller.begin("Please complete reCAPTCHA")
        assertEquals(HumanTakeoverKind.CAPTCHA, captcha.kind)
        assertTrue(controller.complete(captcha.id))

        val otp = controller.begin("Enter the one-time verification code")
        assertEquals(HumanTakeoverKind.ACCOUNT_VERIFICATION, otp.kind)
        assertTrue(controller.complete(otp.id))
        assertNull(controller.current())
    }

    @Test fun staleCompletionCannotClearNewerTakeover() {
        val controller = HumanTakeoverController()
        val first = controller.begin("Login")
        val second = controller.begin("CAPTCHA")
        assertFalse(controller.complete(first.id))
        assertEquals(second.id, controller.current()?.id)
        assertTrue(controller.complete(second.id))
    }

    @Test fun arabicCredentialPromptIsClassified() {
        val controller = HumanTakeoverController()
        val session = controller.begin("أدخل كلمة المرور")
        assertEquals(HumanTakeoverKind.PASSWORD, session.kind)
    }
}
