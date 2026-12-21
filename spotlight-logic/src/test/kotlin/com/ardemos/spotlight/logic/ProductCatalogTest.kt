package com.ardemos.spotlight.logic

import org.junit.Test
import org.junit.Assert.*
import com.ardemos.core.logic.*
import kotlin.math.abs

class ProductCatalogTest {
    
    @Test
    fun `catalog has 4 products`() {
        val products = ProductCatalog.allProducts()
        assertEquals(4, products.size)
    }
    
    @Test
    fun `all product ids are unique`() {
        val products = ProductCatalog.allProducts()
        val ids = products.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
    }
    
    @Test
    fun `all part ids are unique within each product`() {
        for (product in ProductCatalog.allProducts()) {
            val partIds = product.model.parts.map { it.id }
            assertEquals(
                "Duplicate part ids in ${product.id}",
                partIds.size,
                partIds.distinct().size
            )
        }
    }
    
    @Test
    fun `all variant ids are unique within each product`() {
        for (product in ProductCatalog.allProducts()) {
            val variantIds = product.variants.map { it.id }
            assertEquals(
                "Duplicate variant ids in ${product.id}",
                variantIds.size,
                variantIds.distinct().size
            )
        }
    }
    
    @Test
    fun `all hotspot ids are unique within each product`() {
        for (product in ProductCatalog.allProducts()) {
            val hotspotIds = product.hotspots.map { it.id }
            assertEquals(
                "Duplicate hotspot ids in ${product.id}",
                hotspotIds.size,
                hotspotIds.distinct().size
            )
        }
    }
    
    @Test
    fun `every hotspot references an existing part`() {
        for (product in ProductCatalog.allProducts()) {
            val partIds = product.model.parts.map { it.id }.toSet()
            for (hotspot in product.hotspots) {
                assertTrue(
                    "Hotspot ${hotspot.id} references non-existent part ${hotspot.partId} in ${product.id}",
                    hotspot.partId in partIds
                )
            }
        }
    }
    
    @Test
    fun `every part has an explode vector`() {
        for (product in ProductCatalog.allProducts()) {
            val partIds = product.model.parts.map { it.id }.toSet()
            val vectorIds = product.explodeVectors.keys
            
            for (partId in partIds) {
                assertTrue(
                    "Part $partId in ${product.id} has no explode vector",
                    partId in vectorIds
                )
            }
        }
    }
    
    @Test
    fun `all prices are positive`() {
        for (product in ProductCatalog.allProducts()) {
            assertTrue(
                "Base price not positive for ${product.id}",
                product.basePrice > 0
            )
            
            for (variant in product.variants) {
                assertTrue(
                    "Variant surcharge negative for ${variant.id} in ${product.id}",
                    variant.surcharge >= 0
                )
            }
            
            for (option in product.options) {
                assertTrue(
                    "Option price not positive for ${option.id} in ${product.id}",
                    option.price > 0
                )
            }
        }
    }
    
    @Test
    fun `each product has 3 color variants`() {
        for (product in ProductCatalog.allProducts()) {
            assertEquals(
                "Expected 3 variants for ${product.id}",
                3,
                product.variants.size
            )
        }
    }
    
    @Test
    fun `each product has 1-2 priced options`() {
        for (product in ProductCatalog.allProducts()) {
            assertTrue(
                "Expected 1-2 options for ${product.id}",
                product.options.size in 1..2
            )
        }
    }
    
    @Test
    fun `each product has 3-5 hotspots`() {
        for (product in ProductCatalog.allProducts()) {
            assertTrue(
                "Expected 3-5 hotspots for ${product.id}",
                product.hotspots.size in 3..5
            )
        }
    }
    
    @Test
    fun `headphones has correct parts`() {
        val headphones = ProductCatalog.headphones()
        val partIds = headphones.model.parts.map { it.id }.toSet()
        
        assertTrue("band" in partIds)
        assertTrue("cup_left" in partIds)
        assertTrue("cup_right" in partIds)
        assertTrue("cushion_left" in partIds)
        assertTrue("cushion_right" in partIds)
    }
    
    @Test
    fun `smartwatch has correct parts`() {
        val watch = ProductCatalog.smartwatch()
        val partIds = watch.model.parts.map { it.id }.toSet()
        
        assertTrue("case" in partIds)
        assertTrue("screen" in partIds)
        assertTrue("crown" in partIds)
        assertTrue("strap_top" in partIds)
        assertTrue("strap_bottom" in partIds)
    }
    
    @Test
    fun `speaker has correct parts`() {
        val speaker = ProductCatalog.speaker()
        val partIds = speaker.model.parts.map { it.id }.toSet()
        
        assertTrue("body" in partIds)
        assertTrue("grille" in partIds)
        assertTrue("base" in partIds)
        assertTrue("light_ring" in partIds)
    }
    
    @Test
    fun `drone has correct parts`() {
        val drone = ProductCatalog.drone()
        val partIds = drone.model.parts.map { it.id }.toSet()
        
        assertTrue("body" in partIds)
        assertTrue("arm1" in partIds)
        assertTrue("arm2" in partIds)
        assertTrue("arm3" in partIds)
        assertTrue("arm4" in partIds)
        assertTrue("rotor1" in partIds)
        assertTrue("rotor2" in partIds)
        assertTrue("rotor3" in partIds)
        assertTrue("rotor4" in partIds)
        assertTrue("camera_pod" in partIds)
    }
}