package com.ardemos.spotlight.logic

import org.junit.Test
import org.junit.Assert.*

class ConfiguratorTest {
    
    @Test
    fun `initial state has first product and variant`() {
        val state = ConfiguratorState(
            selectedProductId = "headphones",
            selectedVariantId = "midnight",
            selectedOptions = emptySet(),
            explodeT = 0f,
            sizeMode = SizeMode.TRUE_SIZE,
            selectedHotspotId = null
        )
        
        assertEquals("headphones", state.selectedProductId)
        assertEquals("midnight", state.selectedVariantId)
        assertEquals(0f, state.explodeT, 0.0001f)
        assertEquals(SizeMode.TRUE_SIZE, state.sizeMode)
        assertNull(state.selectedHotspotId)
    }
    
    @Test
    fun `select product resets variant and options`() {
        var state = ConfiguratorState(
            selectedProductId = "headphones",
            selectedVariantId = "silver",
            selectedOptions = setOf("anc"),
            explodeT = 0.5f,
            sizeMode = SizeMode.TRUE_SIZE,
            selectedHotspotId = "driver"
        )
        
        state = configuratorReducer(state, ConfiguratorAction.SelectProduct("smartwatch"))
        
        assertEquals("smartwatch", state.selectedProductId)
        assertEquals("black", state.selectedVariantId)
        assertTrue(state.selectedOptions.isEmpty())
        assertNull(state.selectedHotspotId)
        assertEquals(0.5f, state.explodeT, 0.0001f)
    }
    
    @Test
    fun `select variant updates state`() {
        var state = ConfiguratorState(
            selectedProductId = "headphones",
            selectedVariantId = "midnight",
            selectedOptions = emptySet(),
            explodeT = 0f,
            sizeMode = SizeMode.TRUE_SIZE,
            selectedHotspotId = null
        )
        
        state = configuratorReducer(state, ConfiguratorAction.SelectVariant("rose"))
        
        assertEquals("rose", state.selectedVariantId)
    }
    
    @Test
    fun `select invalid variant leaves state unchanged`() {
        var state = ConfiguratorState(
            selectedProductId = "headphones",
            selectedVariantId = "midnight",
            selectedOptions = emptySet(),
            explodeT = 0f,
            sizeMode = SizeMode.TRUE_SIZE,
            selectedHotspotId = null
        )
        
        state = configuratorReducer(state, ConfiguratorAction.SelectVariant("nonexistent"))
        
        assertEquals("midnight", state.selectedVariantId)
    }
    
    @Test
    fun `toggle option adds to set`() {
        var state = ConfiguratorState(
            selectedProductId = "headphones",
            selectedVariantId = "midnight",
            selectedOptions = emptySet(),
            explodeT = 0f,
            sizeMode = SizeMode.TRUE_SIZE,
            selectedHotspotId = null
        )
        
        state = configuratorReducer(state, ConfiguratorAction.ToggleOption("anc"))
        
        assertTrue("anc" in state.selectedOptions)
        
        state = configuratorReducer(state, ConfiguratorAction.ToggleOption("wireless"))
        
        assertTrue("anc" in state.selectedOptions)
        assertTrue("wireless" in state.selectedOptions)
    }
    
    @Test
    fun `toggle option removes from set`() {
        var state = ConfiguratorState(
            selectedProductId = "headphones",
            selectedVariantId = "midnight",
            selectedOptions = setOf("anc", "wireless"),
            explodeT = 0f,
            sizeMode = SizeMode.TRUE_SIZE,
            selectedHotspotId = null
        )
        
        state = configuratorReducer(state, ConfiguratorAction.ToggleOption("anc"))
        
        assertFalse("anc" in state.selectedOptions)
        assertTrue("wireless" in state.selectedOptions)
    }
    
    @Test
    fun `set explode clamps to range`() {
        var state = ConfiguratorState(
            selectedProductId = "headphones",
            selectedVariantId = "midnight",
            selectedOptions = emptySet(),
            explodeT = 0f,
            sizeMode = SizeMode.TRUE_SIZE,
            selectedHotspotId = null
        )
        
        state = configuratorReducer(state, ConfiguratorAction.SetExplode(-0.5f))
        assertEquals(0f, state.explodeT, 0.0001f)
        
        state = configuratorReducer(state, ConfiguratorAction.SetExplode(1.5f))
        assertEquals(1f, state.explodeT, 0.0001f)
    }
    
    @Test
    fun `set size mode updates state`() {
        var state = ConfiguratorState(
            selectedProductId = "headphones",
            selectedVariantId = "midnight",
            selectedOptions = emptySet(),
            explodeT = 0f,
            sizeMode = SizeMode.TRUE_SIZE,
            selectedHotspotId = null
        )
        
        state = configuratorReducer(state, ConfiguratorAction.SetSizeMode(SizeMode.INSPECT))
        
        assertEquals(SizeMode.INSPECT, state.sizeMode)
    }
    
    @Test
    fun `select hotspot updates state`() {
        var state = ConfiguratorState(
            selectedProductId = "headphones",
            selectedVariantId = "midnight",
            selectedOptions = emptySet(),
            explodeT = 0f,
            sizeMode = SizeMode.TRUE_SIZE,
            selectedHotspotId = null
        )
        
        state = configuratorReducer(state, ConfiguratorAction.SelectHotspot("driver"))
        
        assertEquals("driver", state.selectedHotspotId)
    }
    
    @Test
    fun `select invalid hotspot leaves state unchanged`() {
        var state = ConfiguratorState(
            selectedProductId = "headphones",
            selectedVariantId = "midnight",
            selectedOptions = emptySet(),
            explodeT = 0f,
            sizeMode = SizeMode.TRUE_SIZE,
            selectedHotspotId = null
        )
        
        state = configuratorReducer(state, ConfiguratorAction.SelectHotspot("nonexistent"))
        
        assertNull(state.selectedHotspotId)
    }
    
    @Test
    fun `select null hotspot clears selection`() {
        var state = ConfiguratorState(
            selectedProductId = "headphones",
            selectedVariantId = "midnight",
            selectedOptions = emptySet(),
            explodeT = 0f,
            sizeMode = SizeMode.TRUE_SIZE,
            selectedHotspotId = "driver"
        )
        
        state = configuratorReducer(state, ConfiguratorAction.SelectHotspot(null))
        
        assertNull(state.selectedHotspotId)
    }
}