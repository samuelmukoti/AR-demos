package com.ardemos.spotlight.logic

data class ConfiguratorState(
    val selectedProductId: String,
    val selectedVariantId: String,
    val selectedOptions: Set<String>,
    val explodeT: Float,
    val sizeMode: SizeMode,
    val selectedHotspotId: String?
)

sealed class ConfiguratorAction {
    data class SelectProduct(val productId: String) : ConfiguratorAction()
    data class SelectVariant(val variantId: String) : ConfiguratorAction()
    data class ToggleOption(val optionId: String) : ConfiguratorAction()
    data class SetExplode(val t: Float) : ConfiguratorAction()
    data class SetSizeMode(val mode: SizeMode) : ConfiguratorAction()
    data class SelectHotspot(val hotspotId: String?) : ConfiguratorAction()
}

fun configuratorReducer(
    state: ConfiguratorState,
    action: ConfiguratorAction
): ConfiguratorState {
    return when (action) {
        is ConfiguratorAction.SelectProduct -> {
            val product = ProductCatalog.allProducts().find { it.id == action.productId }
            if (product != null) {
                state.copy(
                    selectedProductId = action.productId,
                    selectedVariantId = product.variants.first().id,
                    selectedOptions = emptySet(),
                    selectedHotspotId = null
                )
            } else {
                state
            }
        }
        
        is ConfiguratorAction.SelectVariant -> {
            val product = ProductCatalog.allProducts().find { it.id == state.selectedProductId }
            val variantExists = product?.variants?.any { it.id == action.variantId } == true
            if (variantExists) {
                state.copy(selectedVariantId = action.variantId)
            } else {
                state
            }
        }
        
        is ConfiguratorAction.ToggleOption -> {
            val product = ProductCatalog.allProducts().find { it.id == state.selectedProductId }
            val optionExists = product?.options?.any { it.id == action.optionId } == true
            if (optionExists) {
                val newOptions = if (action.optionId in state.selectedOptions) {
                    state.selectedOptions - action.optionId
                } else {
                    state.selectedOptions + action.optionId
                }
                state.copy(selectedOptions = newOptions)
            } else {
                state
            }
        }
        
        is ConfiguratorAction.SetExplode -> {
            state.copy(explodeT = action.t.coerceIn(0f, 1f))
        }
        
        is ConfiguratorAction.SetSizeMode -> {
            state.copy(sizeMode = action.mode)
        }
        
        is ConfiguratorAction.SelectHotspot -> {
            if (action.hotspotId == null) {
                state.copy(selectedHotspotId = null)
            } else {
                val product = ProductCatalog.allProducts().find { it.id == state.selectedProductId }
                val hotspotExists = product?.hotspots?.any { it.id == action.hotspotId } == true
                if (hotspotExists) {
                    state.copy(selectedHotspotId = action.hotspotId)
                } else {
                    state
                }
            }
        }
    }
}