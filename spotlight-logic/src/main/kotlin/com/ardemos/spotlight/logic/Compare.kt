package com.ardemos.spotlight.logic

data class SpecRow(
    val key: String,
    val value1: String?,
    val value2: String?
)

fun compareProducts(product1: Product, product2: Product): List<SpecRow> {
    val allKeys = mutableSetOf<String>()
    allKeys.addAll(product1.specs.map { it.first })
    allKeys.addAll(product2.specs.map { it.first })
    
    val rows = mutableListOf<SpecRow>()
    
    for (key in allKeys.sorted()) {
        val value1 = product1.specs.find { it.first == key }?.second
        val value2 = product2.specs.find { it.first == key }?.second
        
        rows.add(SpecRow(key, value1 ?: "—", value2 ?: "—"))
    }
    
    return rows
}