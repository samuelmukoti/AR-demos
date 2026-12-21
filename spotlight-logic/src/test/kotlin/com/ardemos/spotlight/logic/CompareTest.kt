package com.ardemos.spotlight.logic

import org.junit.Test
import org.junit.Assert.*

class CompareTest {
    
    @Test
    fun `compare table includes all keys from both products`() {
        val headphones = ProductCatalog.headphones()
        val watch = ProductCatalog.smartwatch()
        
        val rows = compareProducts(headphones, watch)
        
        val allKeys = mutableSetOf<String>()
        allKeys.addAll(headphones.specs.map { it.first })
        allKeys.addAll(watch.specs.map { it.first })
        
        assertEquals(allKeys.size, rows.size)
        
        val rowKeys = rows.map { it.key }.toSet()
        assertEquals(allKeys, rowKeys)
    }
    
    @Test
    fun `missing values show as dash`() {
        val headphones = ProductCatalog.headphones()
        val watch = ProductCatalog.smartwatch()
        
        val rows = compareProducts(headphones, watch)
        
        val headphoneKeys = headphones.specs.map { it.first }.toSet()
        val watchKeys = watch.specs.map { it.first }.toSet()
        
        for (row in rows) {
            if (row.key in headphoneKeys && row.key !in watchKeys) {
                assertEquals("—", row.value2)
            }
            if (row.key !in headphoneKeys && row.key in watchKeys) {
                assertEquals("—", row.value1)
            }
        }
    }
    
    @Test
    fun `common keys have values from both products`() {
        val speaker = ProductCatalog.speaker()
        val drone = ProductCatalog.drone()
        
        val rows = compareProducts(speaker, drone)
        
        val speakerKeys = speaker.specs.map { it.first }.toSet()
        val droneKeys = drone.specs.map { it.first }.toSet()
        val commonKeys = speakerKeys.intersect(droneKeys)
        
        for (row in rows) {
            if (row.key in commonKeys) {
                assertNotEquals("—", row.value1)
                assertNotEquals("—", row.value2)
                
                val speakerValue = speaker.specs.find { it.first == row.key }?.second
                val droneValue = drone.specs.find { it.first == row.key }?.second
                
                assertEquals(speakerValue, row.value1)
                assertEquals(droneValue, row.value2)
            }
        }
    }
    
    @Test
    fun `rows are sorted by key`() {
        val headphones = ProductCatalog.headphones()
        val watch = ProductCatalog.smartwatch()
        
        val rows = compareProducts(headphones, watch)
        
        val keys = rows.map { it.key }
        val sortedKeys = keys.sorted()
        
        assertEquals(sortedKeys, keys)
    }
    
    @Test
    fun `compare identical products`() {
        val headphones = ProductCatalog.headphones()
        
        val rows = compareProducts(headphones, headphones)
        
        assertEquals(headphones.specs.size, rows.size)
        
        for (row in rows) {
            val originalValue = headphones.specs.find { it.first == row.key }?.second
            assertEquals(originalValue, row.value1)
            assertEquals(originalValue, row.value2)
        }
    }
}