package com.ardemos.spotlight.logic

import org.junit.Test
import org.junit.Assert.*

class PricingTest {
    
    @Test
    fun `calculate price with no options`() {
        val product = ProductCatalog.headphones()
        val price = Pricing.calculateUnitPrice(product, "midnight", emptySet())
        assertEquals(34900, price)
    }
    
    @Test
    fun `calculate price with variant surcharge`() {
        val product = ProductCatalog.headphones()
        val price = Pricing.calculateUnitPrice(product, "silver", emptySet())
        assertEquals(37900, price)
    }
    
    @Test
    fun `calculate price with option`() {
        val product = ProductCatalog.headphones()
        val price = Pricing.calculateUnitPrice(product, "midnight", setOf("anc"))
        assertEquals(42900, price)
    }
    
    @Test
    fun `calculate price with variant and options`() {
        val product = ProductCatalog.headphones()
        val price = Pricing.calculateUnitPrice(product, "rose", setOf("anc", "wireless"))
        assertEquals(52400, price)
    }
    
    @Test
    fun `format price correctly`() {
        assertEquals("$349.00", Pricing.formatPrice(34900))
        assertEquals("$379.50", Pricing.formatPrice(37950))
        assertEquals("$1299.00", Pricing.formatPrice(129900))
        assertEquals("$0.99", Pricing.formatPrice(99))
        assertEquals("$10.00", Pricing.formatPrice(1000))
    }
    
    @Test
    fun `add item to bag`() {
        val product = ProductCatalog.headphones()
        val configured = ConfiguredItem("headphones", "midnight", emptySet(), 1)
        val unitPrice = Pricing.calculateUnitPrice(product, "midnight", emptySet())
        
        val bag = Pricing.addToBag(Bag(emptyList()), configured)
        assertEquals(1, bag.lines.size)
        assertEquals(unitPrice, bag.lines[0].unitPrice)
        assertEquals(1, bag.lines[0].quantity)
        assertEquals(unitPrice, bag.total)
    }
    
    @Test
    fun `add same item twice increases quantity`() {
        val product = ProductCatalog.headphones()
        val configured = ConfiguredItem("headphones", "midnight", emptySet(), 1)
        
        var bag = Pricing.addToBag(Bag(emptyList()), configured)
        bag = Pricing.addToBag(bag, configured)
        
        assertEquals(1, bag.lines.size)
        assertEquals(2, bag.lines[0].quantity)
        assertEquals(bag.lines[0].unitPrice * 2, bag.total)
    }
    
    @Test
    fun `change quantity to zero removes line`() {
        val product = ProductCatalog.headphones()
        val configured = ConfiguredItem("headphones", "midnight", emptySet(), 1)
        val unitPrice = Pricing.calculateUnitPrice(product, "midnight", emptySet())
        
        var bag = Pricing.addToBag(Bag(emptyList()), configured)
        bag = Pricing.changeQuantity(bag, "headphones", unitPrice, 0)
        
        assertEquals(0, bag.lines.size)
        assertEquals(0, bag.total)
    }
    
    @Test
    fun `bag total is sum of line totals`() {
        val headphones = ProductCatalog.headphones()
        val watch = ProductCatalog.smartwatch()
        
        val config1 = ConfiguredItem("headphones", "midnight", emptySet(), 2)
        val config2 = ConfiguredItem("smartwatch", "black", emptySet(), 1)
        
        val price1 = Pricing.calculateUnitPrice(headphones, "midnight", emptySet())
        val price2 = Pricing.calculateUnitPrice(watch, "black", emptySet())
        
        var bag = Pricing.addToBag(Bag(emptyList()), config1)
        bag = Pricing.addToBag(bag, config2)
        
        val expectedTotal = price1 * 2 + price2 * 1
        assertEquals(expectedTotal, bag.total)
    }
    
    @Test
    fun `bag item count is sum of quantities`() {
        val config1 = ConfiguredItem("headphones", "midnight", emptySet(), 3)
        val config2 = ConfiguredItem("smartwatch", "black", emptySet(), 2)
        
        var bag = Pricing.addToBag(Bag(emptyList()), config1)
        bag = Pricing.addToBag(bag, config2)
        
        assertEquals(5, bag.itemCount)
    }
}