package com.ardemos.spotlight.logic

import kotlin.math.abs
import kotlin.math.roundToInt

data class ConfiguredItem(
    val productId: String,
    val variantId: String,
    val selectedOptions: Set<String>,
    val quantity: Int
)

data class BagLine(
    val productId: String,
    val productName: String,
    val variantId: String,
    val selectedOptions: Set<String>,
    val unitPrice: Int,
    val quantity: Int
) {
    val lineTotal: Int get() = unitPrice * quantity
}

data class Bag(
    val lines: List<BagLine>
) {
    val total: Int get() = lines.sumOf { it.lineTotal }
    val itemCount: Int get() = lines.sumOf { it.quantity }
}

object Pricing {
    
    fun calculateUnitPrice(product: Product, variantId: String, selectedOptions: Set<String>): Int {
        var price = product.basePrice
        
        val variant = product.variants.find { it.id == variantId }
        if (variant != null) {
            price += variant.surcharge
        }
        
        for (optionId in selectedOptions) {
            val option = product.options.find { it.id == optionId }
            if (option != null) {
                price += option.price
            }
        }
        
        return price
    }
    
    fun formatPrice(cents: Int): String {
        val dollars = cents / 100
        val remainingCents = cents % 100
        return "$$dollars.${remainingCents.toString().padStart(2, '0')}"
    }
    
    fun addToBag(bag: Bag, configured: ConfiguredItem): Bag {
        val product = ProductCatalog.allProducts().find { it.id == configured.productId }
            ?: return bag
        
        val unitPrice = calculateUnitPrice(product, configured.variantId, configured.selectedOptions)
        
        // M18: Match on (productId, variantId, options), not just price
        val existingLine = bag.lines.find { 
            it.productId == configured.productId && 
            it.variantId == configured.variantId &&
            it.selectedOptions == configured.selectedOptions
        }
        
        return if (existingLine != null) {
            val updatedLines = bag.lines.map { line ->
                if (line == existingLine) {
                    line.copy(quantity = line.quantity + configured.quantity)
                } else {
                    line
                }
            }.filter { it.quantity > 0 }
            Bag(updatedLines)
        } else {
            val newLine = BagLine(
                productId = configured.productId,
                productName = product.name,
                variantId = configured.variantId,
                selectedOptions = configured.selectedOptions,
                unitPrice = unitPrice,
                quantity = configured.quantity
            )
            Bag(bag.lines + newLine)
        }
    }
    
    fun changeQuantity(bag: Bag, productId: String, variantId: String, selectedOptions: Set<String>, newQuantity: Int): Bag {
        val updatedLines = bag.lines.map { line ->
            if (line.productId == productId && 
                line.variantId == variantId &&
                line.selectedOptions == selectedOptions) {
                line.copy(quantity = newQuantity)
            } else {
                line
            }
        }.filter { it.quantity > 0 }
        return Bag(updatedLines)
    }
}