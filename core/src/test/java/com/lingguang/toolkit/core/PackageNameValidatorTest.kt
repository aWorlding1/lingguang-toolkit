package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.jobs.PackageNameValidator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageNameValidatorTest {

    @Test fun `valid names pass`() {
        assertTrue(PackageNameValidator.validate("com.flashapp.meizhuangdian").ok)
        assertTrue(PackageNameValidator.validate("com.example.app2").ok)
        assertTrue(PackageNameValidator.validate("com.flashapp.my_app").ok)
        assertTrue(PackageNameValidator.validate("a.b").ok)
    }

    @Test fun `blank or too short fails`() {
        assertFalse(PackageNameValidator.validate(null).ok)
        assertFalse(PackageNameValidator.validate("").ok)
        assertFalse(PackageNameValidator.validate("   ").ok)
        assertFalse(PackageNameValidator.validate("single").ok)
    }

    @Test fun `uppercase digit-leading and punctuation segments fail`() {
        assertFalse(PackageNameValidator.validate("com.flashapp.MeiZhuang").ok)
        assertFalse(PackageNameValidator.validate("com.flashapp.2app").ok)
        assertFalse(PackageNameValidator.validate("com.flashapp.my-app").ok)
        assertFalse(PackageNameValidator.validate("com..flashapp").ok)
        assertFalse(PackageNameValidator.validate("com.flashapp.").ok)
        assertFalse(PackageNameValidator.validate(".com.flashapp").ok)
    }

    @Test fun `service app package and template package are rejected`() {
        assertFalse(PackageNameValidator.validate("com.lingguang.toolkit").ok)
        assertFalse(PackageNameValidator.validate("com.template.lingguang").ok)
        assertFalse(PackageNameValidator.validate("com.template.foo").ok)
    }

    @Test fun `overlong package fails`() {
        assertFalse(PackageNameValidator.validate("com." + "a".repeat(260)).ok)
    }

    @Test fun `error message names the problem`() {
        val r = PackageNameValidator.validate("com.flashapp.2app")
        assertFalse(r.ok)
        assertTrue(r.error!!.contains("2app"))
    }
}
