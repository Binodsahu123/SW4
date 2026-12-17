package com.swift.browser.extensionengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TabGroupIdMapperTest {
    @Test
    fun publicGroupIdsRoundTripAndDoNotUseHashCodes() {
        val groupA = "group-alpha"
        val groupB = "group-beta"
        val idA = TabGroupIdMapper.getIntId(groupA)
        val idB = TabGroupIdMapper.getIntId(groupB)

        assertTrue(idA > 0)
        assertTrue(idB > 0)
        assertNotEquals(idA, idB)
        assertEquals(groupA, TabGroupIdMapper.getUuid(idA))
        assertEquals(groupB, TabGroupIdMapper.resolve(idB))
        assertEquals(idA, TabGroupIdMapper.getIntId(groupA))
    }

    @Test
    fun unknownNumericAndUngroupedIdsDoNotResolveToInternalIds() {
        assertEquals(-1, TabGroupIdMapper.getIntId(null))
        assertNull(TabGroupIdMapper.resolve(-1))
        assertNull(TabGroupIdMapper.resolve(Int.MAX_VALUE))
    }
}
