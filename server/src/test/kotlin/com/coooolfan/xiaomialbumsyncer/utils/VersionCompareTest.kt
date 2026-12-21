package com.coooolfan.xiaomialbumsyncer.utils

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class VersionCompareTest {

    @Test
    fun newerPatchMinorMajor() {
        assertTrue(VersionCompare.isNewer("1.2.3", "1.2.2"))
        assertTrue(VersionCompare.isNewer("1.3.0", "1.2.9"))
        assertTrue(VersionCompare.isNewer("2.0.0", "1.9.9"))
    }

    @Test
    fun notNewerWhenEqualOrOlder() {
        assertFalse(VersionCompare.isNewer("1.2.3", "1.2.3"))
        assertFalse(VersionCompare.isNewer("1.2.2", "1.2.3"))
        assertFalse(VersionCompare.isNewer("1.2.0", "1.3.0"))
    }

    @Test
    fun ignoresLeadingV() {
        assertTrue(VersionCompare.isNewer("v1.2.3", "1.2.2"))
        assertFalse(VersionCompare.isNewer("v1.2.3", "v1.2.3"))
    }

    @Test
    fun numericNotLexical() {
        assertTrue(VersionCompare.isNewer("1.10.0", "1.9.0"))
        assertFalse(VersionCompare.isNewer("1.9.0", "1.10.0"))
    }

    @Test
    fun missingSegmentsTreatedAsZero() {
        assertFalse(VersionCompare.isNewer("1.2", "1.2.0"))
        assertTrue(VersionCompare.isNewer("1.2.1", "1.2"))
    }

    @Test
    fun prereleaseLowerThanRelease() {
        // 正式版高于同主体预发布版
        assertTrue(VersionCompare.isNewer("1.2.0", "1.2.0-rc.1"))
        assertFalse(VersionCompare.isNewer("1.2.0-rc.1", "1.2.0"))
    }

    @Test
    fun unparseableNeverNewer() {
        assertFalse(VersionCompare.isNewer("1.2.3", "dev"))
        assertFalse(VersionCompare.isNewer("dev", "1.2.3"))
        assertFalse(VersionCompare.isNewer("", "1.2.3"))
    }
}
